package com.sbhatla.fourkw.domain

import java.time.LocalDate
import java.time.ZoneId

enum class BlockSource { MANUAL, SLEEP, LOCATION, PHONE }

data class Block(
    val interval: Interval,
    val category: Category,
    val source: BlockSource,
    val label: String,
    val activityId: Long? = null,
)

data class GapInfo(val id: Long, val interval: Interval)

object PrimaryLayer {
    /**
     * Mutually exclusive accounting: layers are in priority order, and each block only claims
     * time no earlier block has claimed. Whatever stays unclaimed is unknown.
     */
    fun resolve(window: Interval, layers: List<List<Block>>): List<Block> {
        val claimed = ArrayList<Interval>()
        val out = ArrayList<Block>()
        for (layer in layers) {
            for (block in layer) {
                val clipped = block.interval.intersect(window) ?: continue
                for (piece in clipped.minus(claimed)) {
                    out += block.copy(interval = piece)
                    claimed += piece
                }
            }
        }
        return out.sortedBy { it.interval.start }
    }
}

data class DayView(
    val date: LocalDate,
    val window: Interval,
    /** End of the observable part of the day: now for today, the window end for past days. */
    val observedUntil: Long,
    val life: List<Block>,
    val phoneSessions: List<Interval>,
    val pendingGaps: List<GapInfo>,
    val totals: List<Pair<Category, Long>>,
    val unknownMs: Long,
) {
    val isToday: Boolean get() = observedUntil in window.start until window.end
}

object DayTimeline {
    fun build(
        date: LocalDate,
        zone: ZoneId,
        config: Config,
        now: Long,
        signals: List<PhoneSignal>,
        fixes: List<Fix>,
        places: List<KnownPlace>,
        manual: List<Block>,
        pendingGaps: List<GapInfo>,
    ): DayView {
        val window = ReportingDay.bounds(date, zone, config.dayStartHour)
        val observedUntil = now.coerceIn(window.start, window.end)
        val visible = Interval(window.start, observedUntil)

        val phone = PhoneActivity.derive(signals, now)
        val sleep = phone.idles.filter { SleepRule.isSleep(it, config, zone) }
            .map { Block(it, Category.SLEEP, BlockSource.SLEEP, "Sleep") }
        val slots = LocationSlots.derive(fixes, places, config.farAwayKm, config.placeMinDwellMinutes, now)
        val placeBlocks = slots.filter { it.kind == SlotKind.PLACE }
            .map { Block(it.interval, it.category, BlockSource.LOCATION, it.label) }
        val roamingBlocks = slots.filter { it.kind != SlotKind.PLACE }
            .map { Block(it.interval, it.category, BlockSource.LOCATION, it.label) }
        val phoneBlocks = phone.sessions.map { Block(it, Category.PHONE, BlockSource.PHONE, "Phone") }

        val life = PrimaryLayer.resolve(visible, listOf(manual, sleep, placeBlocks, roamingBlocks, phoneBlocks))
        val totals = life.groupBy { it.category }
            .mapValues { (_, blocks) -> blocks.sumOf { it.interval.durationMs } }
            .toList()
            .sortedByDescending { it.second }

        return DayView(
            date = date,
            window = window,
            observedUntil = observedUntil,
            life = life,
            phoneSessions = phone.sessions.mapNotNull { it.intersect(visible) },
            pendingGaps = pendingGaps.filter { it.interval.overlaps(window) },
            totals = totals,
            unknownMs = visible.durationMs - life.sumOf { it.interval.durationMs },
        )
    }
}
