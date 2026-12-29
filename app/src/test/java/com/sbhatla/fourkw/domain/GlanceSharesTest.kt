package com.sbhatla.fourkw.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.random.Random

class GlanceSharesTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val config = Config()
    private val today = LocalDate.of(2026, 12, 21)
    private val period = GlancePeriod(GlanceScale.DAY, today, today)

    private fun at(day: Int, hour: Int, minute: Int = 0): Long =
        LocalDateTime.of(2026, 12, day, hour, minute).atZone(zone).toInstant().toEpochMilli()

    /** A view with only what shares read: the categories' totals in list order, and unknown. */
    private fun view(vararg rows: Pair<Category, Long>, unknownMs: Long = 0, daysObserved: Int = 1): GlanceView {
        val stats = GlanceStats(1, 1, daysObserved, 1 - daysObserved, 1, true, 0, null)
        val categories = rows.map { (c, ms) -> GlanceCategory(GlanceKey.CategoryKey(c.id), c, ms, null, emptyList()) }
        return GlanceView(period, today, today, stats, rows.sumOf { it.second } + unknownMs, null, categories, GlanceUnknown(unknownMs, null, emptyList()))
    }

    private fun key(c: Category) = GlanceKey.CategoryKey(c.id)

    @Test
    fun `percentages always add up to 100`() {
        val equal = Glance.shares(view(Cat.WORK to HOUR, Cat.SOCIAL to HOUR, Cat.HEALTH to HOUR), GlanceExclusions())
        assertEquals(listOf(34, 33, 33), equal.slices.map { it.percent })
        assertEquals(1.0, equal.slices.sumOf { it.fraction }, 1e-9)

        assertEquals(100, Glance.percents(List(7) { 1L }).sum())
        val random = Random(7)
        repeat(200) {
            val values = List(random.nextInt(1, 12)) { random.nextLong(0, 20 * HOUR) }
            if (values.sum() > 0) assertEquals(values.toString(), 100, Glance.percents(values).sum())
        }
        assertEquals(listOf(0, 0), Glance.percents(listOf(0L, 0L)))
    }

    @Test
    fun `excluding a row recomputes the rest and moves nothing`() {
        val v = view(Cat.WORK to 5 * HOUR, Cat.SOCIAL to 2 * HOUR, Cat.HEALTH to HOUR, unknownMs = HOUR)
        val shares = Glance.shares(v, GlanceExclusions().toggle(key(Cat.WORK)))
        assertEquals(listOf(key(Cat.SOCIAL), key(Cat.HEALTH), GlanceKey.UnknownKey), shares.slices.map { it.key })
        assertEquals(100, shares.slices.sumOf { it.percent })
        assertEquals(4 * HOUR, shares.totalMs)
        assertNull(shares.of(key(Cat.WORK)))
        assertEquals(50, shares.of(key(Cat.SOCIAL))!!.percent)
        // Toggling twice puts it back.
        assertEquals(Glance.shares(v, GlanceExclusions()), Glance.shares(v, GlanceExclusions().toggle(key(Cat.WORK)).toggle(key(Cat.WORK))))
    }

    @Test
    fun `excluding unknown leaves known time only`() {
        val v = view(Cat.WORK to 3 * HOUR, Cat.SOCIAL to HOUR, unknownMs = 4 * HOUR)
        val shares = Glance.shares(v, GlanceExclusions().toggle(GlanceKey.UnknownKey))
        assertEquals(4 * HOUR, shares.totalMs)
        assertTrue(shares.slices.none { it.key == GlanceKey.UnknownKey })
        assertEquals(listOf(75, 25), shares.slices.map { it.percent })
    }

    @Test
    fun `a sliver under one percent keeps its time and is marked`() {
        val shares = Glance.shares(view(Cat.WORK to 16 * HOUR - 30_000, Cat.SOCIAL to 30_000), GlanceExclusions())
        val sliver = shares.of(key(Cat.SOCIAL))!!
        assertEquals(0, sliver.percent)
        assertTrue(sliver.belowOnePercent)
        assertEquals(30_000L, sliver.ms)
        assertEquals(100, shares.slices.sumOf { it.percent })
    }

    @Test
    fun `with only unknown left the pie is all unknown`() {
        val v = view(Cat.WORK to 3 * HOUR, Cat.SOCIAL to HOUR, unknownMs = HOUR)
        val shares = Glance.shares(v, GlanceExclusions(setOf(Cat.WORK.id, Cat.SOCIAL.id)))
        assertEquals(listOf(GlanceKey.UnknownKey), shares.slices.map { it.key })
        assertEquals(100, shares.slices.single().percent)
        assertNull(shares.empty)
    }

    @Test
    fun `excluding everything, observing nothing and collecting nothing are different empties`() {
        val all = Glance.shares(view(Cat.WORK to HOUR, unknownMs = HOUR), GlanceExclusions(setOf(Cat.WORK.id), unknown = true))
        assertEquals(GlanceEmpty.ALL_EXCLUDED, all.empty)
        assertTrue(all.slices.isEmpty())

        // Today at 04:05, still asleep since 23:00: observed, but no waking time yet.
        val asleep = StoredTimeline(listOf(Block(Interval(at(20, 23), at(21, 8)), Cat.SLEEP, BlockSource.SLEEP, "Sleep")), emptyList(), emptyList())
        val early = Glance.build(period, today, zone, config, at(21, 4, 5), at(19, 20), asleep, emptyMap())
        assertEquals(1, early.stats.daysObserved)
        val nothing = Glance.shares(early, GlanceExclusions())
        assertEquals(GlanceEmpty.NOTHING_RECORDED, nothing.empty)
        assertTrue(nothing.slices.isEmpty())

        val never = Glance.build(period, today, zone, config, at(21, 12), null, asleep, emptyMap())
        assertNull(never.coverageStart)
        val none = Glance.shares(never, GlanceExclusions())
        assertEquals(GlanceEmpty.NOT_COLLECTED, none.empty)
        assertTrue(none.slices.isEmpty())
        assertEquals(0L, none.totalMs)
    }

    @Test
    fun `ties round the same way every time`() {
        // 37.5 % and 12.5 % × 5: every remainder is .5 and three points are left.
        // The larger row rounds up first, then the earliest in list order.
        val tied = listOf(HOUR, HOUR, 3 * HOUR, HOUR, HOUR, HOUR)
        val first = Glance.percents(tied)
        assertEquals(listOf(13, 13, 38, 12, 12, 12), first)
        repeat(5) { assertEquals(first, Glance.percents(tied)) }
        // The largest remainder still comes before size: 16.67 % rounds up before 33.33 %.
        assertEquals(listOf(17, 33, 17, 33), Glance.percents(listOf(HOUR, 2 * HOUR, HOUR, 2 * HOUR)))
    }
}
