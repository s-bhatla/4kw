package com.sbhatla.fourkw.domain

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

enum class PlaceKind(val label: String, val defaultSubcategoryId: String?) {
    HOME("Home", null),
    GYM("Gym", Builtin.GYM),
    FRIENDS("Friends' place", Builtin.FRIENDS),
    OTHER("Other", null),
}

data class KnownPlace(
    val id: Long,
    val name: String,
    val lat: Double,
    val lon: Double,
    val radiusM: Int,
    val kind: PlaceKind,
    val category: Category,
    val subcategory: Subcategory? = null,
)

data class Fix(val at: Long, val lat: Double, val lon: Double, val accuracyM: Float)

enum class SlotKind { PLACE, OUT, FAR }

/** A stretch of time spent somewhere other than home; these never prompt. */
data class LocationSlot(val interval: Interval, val kind: SlotKind, val place: KnownPlace?) {
    fun category(catalog: Catalog): Category = when (kind) {
        SlotKind.PLACE -> place!!.category
        SlotKind.OUT -> catalog.category(Builtin.SOCIAL)
        SlotKind.FAR -> catalog.category(Builtin.VACATION)
    }

    fun subcategory(catalog: Catalog): Subcategory? = when (kind) {
        SlotKind.PLACE -> place!!.subcategory
        SlotKind.OUT -> catalog.subcategory(Builtin.GOING_OUT)
        SlotKind.FAR -> null
    }

    val label: String
        get() = when (kind) {
            SlotKind.PLACE -> place!!.name
            SlotKind.OUT -> "Out"
            SlotKind.FAR -> "Away from home"
        }
}

object LocationSlots {
    /** A fix vouches for at most this much time after it. */
    const val MAX_SAMPLE_GAP_MS: Long = 30 * MINUTE
    const val MAX_ACCURACY_M: Float = 500f

    private data class Situation(val kind: SlotKind?, val place: KnownPlace?)

    fun derive(
        fixes: List<Fix>,
        places: List<KnownPlace>,
        farAwayKm: Int,
        minDwellMinutes: Int,
        now: Long,
    ): List<LocationSlot> {
        val (homes, others) = places.partition { it.kind == PlaceKind.HOME }

        fun situation(fix: Fix): Situation {
            others.map { it to distanceM(fix.lat, fix.lon, it.lat, it.lon) }
                .filter { (place, d) -> d <= place.radiusM }
                .minByOrNull { it.second }
                ?.let { return Situation(SlotKind.PLACE, it.first) }
            if (homes.isEmpty()) return Situation(null, null)
            // Every place saved as Home is home; out and far are measured from the nearest one.
            val fromHomes = homes.map { it to distanceM(fix.lat, fix.lon, it.lat, it.lon) }
            fromHomes.firstOrNull { (home, d) -> d <= home.radiusM }?.let { return Situation(null, it.first) }
            return if (fromHomes.all { it.second > farAwayKm * 1000.0 }) Situation(SlotKind.FAR, null) else Situation(SlotKind.OUT, null)
        }

        val runs = ArrayList<MutableList<Pair<Fix, Situation>>>()
        for (fix in fixes.filter { it.accuracyM <= MAX_ACCURACY_M }.sortedBy { it.at }) {
            val s = situation(fix)
            val current = runs.lastOrNull()
            if (current != null && current.last().second == s) current += fix to s else runs += mutableListOf(fix to s)
        }

        return runs.mapIndexedNotNull { i, run ->
            val (firstFix, s) = run.first()
            val kind = s.kind ?: return@mapIndexedNotNull null
            val lastAt = run.last().first.at
            if (lastAt - firstFix.at < minDwellMinutes * MINUTE) return@mapIndexedNotNull null
            val nextStart = runs.getOrNull(i + 1)?.first()?.first?.at ?: Long.MAX_VALUE
            val end = minOf(lastAt + MAX_SAMPLE_GAP_MS, nextStart, maxOf(now, lastAt))
            LocationSlot(Interval(firstFix.at, end), kind, s.place)
        }
    }

    fun distanceM(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6_371_000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2) + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
        return 2 * r * asin(sqrt(a))
    }
}
