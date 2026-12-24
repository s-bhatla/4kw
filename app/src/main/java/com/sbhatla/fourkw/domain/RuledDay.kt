package com.sbhatla.fourkw.domain

enum class SliceKind { LIFE, UNKNOWN, PENDING }

/**
 * One ruled line of the day: a fixed slice of time, coloured by whatever held most of it.
 * Consecutive slices with the same meaning form a run; the run's first slice carries its label.
 */
data class Slice(
    val index: Int,
    val interval: Interval,
    val kind: SliceKind,
    val category: Category?,
    /** The block that dominates this slice, when [kind] is LIFE. */
    val block: Block?,
    /** The pending question covering this slice, when [kind] is PENDING. */
    val gap: GapInfo?,
    /** Phone use inside this slice. */
    val phoneMs: Long,
    val runId: Int,
    val runStart: Boolean,
    val runEnd: Boolean,
    /** Precise extent of the run (block or gap boundaries, not slice-rounded). */
    val run: Interval,
    /** The run reaches the present moment and is still going. */
    val ongoing: Boolean,
)

object RuledDay {
    const val SLICE_MS: Long = 15 * MINUTE

    /** Waking hours, or everything observed when [wholeDay]. */
    fun shown(day: DayView, wholeDay: Boolean): Interval =
        if (wholeDay) Interval(day.observedFrom, day.observedUntil) else day.waking

    /** Slices covering [shown] (within the observed part of the day); the first and last may be partial. */
    fun slices(day: DayView, shown: Interval): List<Slice> {
        if (shown.end <= shown.start) return emptyList()
        val origin = day.window.start
        val first = ((shown.start - origin) / SLICE_MS).toInt()
        val last = ((shown.end - 1 - origin) / SLICE_MS).toInt()

        data class Raw(val interval: Interval, val kind: SliceKind, val block: Block?, val gap: GapInfo?, val phoneMs: Long)

        val raws = (first..last).map { i ->
            // The first line starts when the shown part does, not at its quarter-hour boundary.
            val slice = Interval(maxOf(origin + i * SLICE_MS, shown.start), minOf(origin + (i + 1) * SLICE_MS, shown.end))
            val block = day.life.maxByOrNull { it.interval.intersect(slice)?.durationMs ?: 0 }
                ?.takeIf { (it.interval.intersect(slice)?.durationMs ?: 0) * 2 >= slice.durationMs }
            // What the owner entered inside a question's time answers that part; the rest still asks.
            val gap = day.pendingGaps.maxByOrNull { it.interval.intersect(slice)?.durationMs ?: 0 }
                ?.takeIf { (it.interval.intersect(slice)?.durationMs ?: 0) * 2 >= slice.durationMs && block?.source != BlockSource.MANUAL }
            val kind = when {
                gap != null -> SliceKind.PENDING
                block != null -> SliceKind.LIFE
                else -> SliceKind.UNKNOWN
            }
            val phoneMs = day.phoneSessions.sumOf { it.intersect(slice)?.durationMs ?: 0 }
            Raw(slice, kind, block.takeIf { gap == null }, gap, phoneMs)
        }

        fun sameRun(a: Raw, b: Raw) = a.kind == b.kind && when (a.kind) {
            SliceKind.LIFE -> a.block!!.category == b.block!!.category && a.block.subcategory == b.block.subcategory &&
                a.block.label == b.block.label && a.block.source == b.block.source
            SliceKind.PENDING -> a.gap == b.gap
            SliceKind.UNKNOWN -> true
        }

        val runIds = IntArray(raws.size)
        for (i in 1 until raws.size) runIds[i] = if (sameRun(raws[i - 1], raws[i])) runIds[i - 1] else runIds[i - 1] + 1

        val runExtent = raws.indices.groupBy { runIds[it] }.mapValues { (_, members) ->
            val head = raws[members.first()]
            val tail = raws[members.last()]
            when (head.kind) {
                SliceKind.LIFE -> Interval(maxOf(head.block!!.interval.start, shown.start), minOf(tail.block!!.interval.end, shown.end))
                SliceKind.PENDING -> {
                    val lines = Interval(head.interval.start, tail.interval.end)
                    val entered = day.life.filter { it.source == BlockSource.MANUAL }.map { it.interval }
                    head.gap!!.interval.minus(entered).firstOrNull { it.overlaps(lines) } ?: head.gap.interval
                }
                SliceKind.UNKNOWN -> Interval(head.interval.start, tail.interval.end)
            }
        }

        return raws.mapIndexed { i, raw ->
            val run = runExtent.getValue(runIds[i])
            Slice(
                index = first + i,
                interval = raw.interval,
                kind = raw.kind,
                category = raw.block?.category,
                block = raw.block,
                gap = raw.gap,
                phoneMs = raw.phoneMs,
                runId = runIds[i],
                runStart = i == 0 || runIds[i - 1] != runIds[i],
                runEnd = i == raws.lastIndex || runIds[i + 1] != runIds[i],
                run = run,
                ongoing = day.isToday && run.end >= day.observedUntil,
            )
        }
    }
}
