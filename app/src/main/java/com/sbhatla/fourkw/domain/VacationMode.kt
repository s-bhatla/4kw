package com.sbhatla.fourkw.domain

/** Vacation mode is on [since]; [backHomeAt] is when the owner came home while it was, if he has. */
data class VacationStatus(val since: Long, val backHomeAt: Long?)

/**
 * Vacation mode: while it is on, time away from Home is Vacation and nothing is asked about it.
 * Home is every place saved as Home: being at any of them is being home.
 * Away runs from a fix outside Home until the next fix at Home, so sparse fixes on the road still
 * cover the whole stretch.
 */
object VacationMode {
    /** Stretches away from Home (any of the Home [places]) inside [periods], each at least [minDwellMinutes] long. */
    fun away(fixes: List<Fix>, places: List<KnownPlace>, periods: List<Interval>, minDwellMinutes: Int, now: Long): List<Interval> {
        val homes = homesOf(places)
        if (homes.isEmpty() || periods.isEmpty()) return emptyList()
        val stretches = ArrayList<Interval>()
        var awaySince: Long? = null
        for (fix in usable(fixes)) {
            val atHome = isHome(fix, homes)
            if (!atHome && awaySince == null) {
                awaySince = fix.at
            } else if (atHome && awaySince != null) {
                stretches += Interval(awaySince, fix.at)
                awaySince = null
            }
        }
        awaySince?.let { if (now > it) stretches += Interval(it, now) }
        val minMs = minDwellMinutes * MINUTE
        return stretches.filter { it.durationMs >= minMs }.flatMap { s -> periods.mapNotNull { it.intersect(s) } }
    }

    /**
     * When the owner came back home during vacation mode that began at [since]: the arrival of the current
     * stay at Home, once it follows a real stretch away and has lasted [minDwellMinutes]. Null otherwise.
     */
    fun backHomeSince(fixes: List<Fix>, places: List<KnownPlace>, since: Long, minDwellMinutes: Int): Long? {
        val homes = homesOf(places)
        if (homes.isEmpty()) return null
        val list = usable(fixes)
        val last = list.lastOrNull() ?: return null
        if (!isHome(last, homes)) return null
        val arrivalIndex = list.indexOfLast { !isHome(it, homes) } + 1
        if (arrivalIndex == 0) return null
        val arrived = list[arrivalIndex].at
        var awayIndex = arrivalIndex - 1
        while (awayIndex > 0 && !isHome(list[awayIndex - 1], homes)) awayIndex--
        val minMs = minDwellMinutes * MINUTE
        return arrived.takeIf { it >= since && it - list[awayIndex].at >= minMs && last.at - it >= minMs }
    }

    private fun usable(fixes: List<Fix>) = fixes.filter { it.accuracyM <= LocationSlots.MAX_ACCURACY_M }.sortedBy { it.at }

    private fun homesOf(places: List<KnownPlace>) = places.filter { it.kind == PlaceKind.HOME }

    private fun isHome(fix: Fix, homes: List<KnownPlace>) =
        homes.any { LocationSlots.distanceM(fix.lat, fix.lon, it.lat, it.lon) <= it.radiusM }
}
