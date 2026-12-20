package com.sbhatla.fourkw.domain

const val MINUTE: Long = 60_000L
const val HOUR: Long = 60 * MINUTE
const val DAY: Long = 24 * HOUR

/** Half-open time range [start, end) in epoch milliseconds. */
data class Interval(val start: Long, val end: Long) {
    init {
        require(end >= start) { "Interval end $end is before start $start" }
    }

    val durationMs: Long get() = end - start

    fun overlaps(other: Interval): Boolean = start < other.end && other.start < end

    fun intersect(other: Interval): Interval? {
        val s = maxOf(start, other.start)
        val e = minOf(end, other.end)
        return if (s < e) Interval(s, e) else null
    }

    /** Parts of this interval not covered by any of [covers], in chronological order. */
    fun minus(covers: List<Interval>): List<Interval> {
        val result = ArrayList<Interval>()
        var cursor = start
        for (c in covers.sortedBy { it.start }) {
            if (c.end <= cursor) continue
            if (c.start >= end) break
            if (c.start > cursor) result += Interval(cursor, c.start)
            cursor = c.end
            if (cursor >= end) break
        }
        if (cursor < end) result += Interval(cursor, end)
        return result
    }
}
