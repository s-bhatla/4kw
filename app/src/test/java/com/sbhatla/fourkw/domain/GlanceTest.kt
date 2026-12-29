package com.sbhatla.fourkw.domain

import com.sbhatla.fourkw.ui.GlanceMetric
import com.sbhatla.fourkw.ui.GlanceUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import kotlin.random.Random

class GlanceTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val config = Config()
    private val vacation = Catalog.DEFAULT.category(Builtin.VACATION)

    private fun at(day: Int, hour: Int, minute: Int = 0): Long =
        LocalDateTime.of(2026, 12, day, hour, minute).atZone(zone).toInstant().toEpochMilli()

    private fun date(day: Int): LocalDate = LocalDate.of(2026, 12, day)

    private fun period(scale: GlanceScale, from: Int, to: Int) = GlancePeriod(scale, date(from), date(to))

    private fun layers(now: Long, signals: List<PhoneSignal>, manual: List<Block> = emptyList(), apps: List<AppSession> = emptyList()) =
        Layers.derive(Catalog.DEFAULT, config, zone, now, signals, emptyList(), emptyList(), manual, apps)

    private fun stored(vararg blocks: Block) = StoredTimeline(blocks.toList(), emptyList(), emptyList())

    private fun block(from: Long, to: Long, category: Category, subcategory: Subcategory? = null, source: BlockSource = BlockSource.MANUAL, label: String? = null) =
        Block(Interval(from, to), category, source, label ?: subcategory?.label ?: category.label, subcategory = subcategory)

    private fun signal(at: Long, type: PhoneEventType) = PhoneSignal(at, type)

    private fun dayView(day: Int, now: Long, coverage: Long?, source: DaySource, wake: Long? = null) =
        DayTimeline.build(date(day), zone, config, now, coverage, source, emptyList(), wake)

    private val GlanceView.allInstances: List<GlanceInstance>
        get() = categories.flatMap { c -> c.groups.flatMap { it.instances } } + unknown.instances

    private fun GlanceView.category(c: Category): GlanceCategory = categories.single { it.category == c }

    private fun GlanceView.group(c: Category, s: Subcategory?): GlanceGroup = groups.getValue(GlanceKey.GroupKey(c.id, s?.id))

    /** Invariants 1, 2, 4 (without the day views), 5, 6 and 7. */
    private fun assertConsistent(v: GlanceView) {
        assertEquals(v.wakingMs, v.categories.sumOf { it.ms } + v.unknown.ms)
        for (c in v.categories) {
            assertEquals(c.ms, c.groups.sumOf { it.ms })
            assertTrue(c.ms > 0)
            for (g in c.groups) {
                assertEquals(g.ms, g.instances.sumOf { it.ms })
                assertEquals(c.category, g.category)
                assertEquals(GlanceKey.GroupKey(g.category.id, g.subcategory?.id), g.key)
                assertTrue(g.subcategory == null || g.subcategory.category == g.category)
                assertTrue(g.instances.all { it.category == g.category && it.subcategory == g.subcategory })
                assertEquals(g.instances.sortedWith(compareBy({ it.date }, { it.interval.start })), g.instances)
                g.instances.zipWithNext().forEach { (a, b) ->
                    assertFalse(a.date == b.date && a.interval.end == b.interval.start && a.source == b.source && a.label == b.label)
                }
            }
        }
        assertEquals(v.unknown.ms, v.unknown.instances.sumOf { it.ms })
        assertTrue(v.unknown.instances.all { it.category == null && it.subcategory == null && it.source == null && it.label == null })
        val all = v.allInstances
        assertTrue(all.none { it.category?.id == Builtin.SLEEP })
        assertTrue(all.all { it.date in v.period && !it.date.isAfter(v.today) })
        v.coverageStart?.let { c -> assertTrue(all.none { it.date.isBefore(c) }) }
        all.sortedBy { it.interval.start }.zipWithNext().forEach { (a, b) -> assertTrue("$a overlaps $b", a.interval.end <= b.interval.start) }
        with(v.stats) {
            assertEquals(daysInPeriod, daysObserved + daysNotCollected)
            assertTrue(daysObserved <= daysElapsed && daysElapsed <= daysInPeriod)
        }
    }

    /** Invariant 4 against the day views: inside the waking hours and what was observed. */
    private fun assertInsideDays(v: GlanceView, views: (LocalDate) -> DayView) {
        for (i in v.allInstances) {
            val dv = views(i.date)
            assertTrue(i.interval.start >= dv.waking.start && i.interval.end <= dv.waking.end)
            assertTrue(i.interval.start >= dv.observedFrom && i.interval.end <= dv.observedUntil)
        }
    }

    /** Asleep 23:00 → 07:30, a short look at 07:30, back on the phone 12:00 → 23:30, asleep again until 08:00 (WakingDayTest). */
    private val night = listOf(
        signal(at(19, 20), PhoneEventType.TRACKING_STARTED),
        signal(at(19, 23), PhoneEventType.SCREEN_OFF),
        signal(at(20, 7, 30), PhoneEventType.UNLOCK),
        signal(at(20, 7, 40), PhoneEventType.SCREEN_OFF),
        signal(at(20, 12), PhoneEventType.UNLOCK),
        signal(at(20, 23, 30), PhoneEventType.SCREEN_OFF),
        signal(at(21, 8), PhoneEventType.UNLOCK),
    )

    /** Three days from 17 Dec 20:00 to now (20 Dec 18:00): sleep, work, phone, YouTube and a gym visit. */
    private val spanNow = at(20, 18)
    private val spanCoverage = at(17, 20)
    private val span = layers(
        now = spanNow,
        signals = listOf(
            signal(spanCoverage, PhoneEventType.TRACKING_STARTED),
            signal(at(17, 23), PhoneEventType.SCREEN_OFF),
            signal(at(18, 7), PhoneEventType.UNLOCK),
            signal(at(18, 9), PhoneEventType.SCREEN_OFF),
            signal(at(18, 18), PhoneEventType.UNLOCK),
            signal(at(18, 23), PhoneEventType.SCREEN_OFF),
            signal(at(19, 7, 30), PhoneEventType.UNLOCK),
            signal(at(19, 8, 30), PhoneEventType.SCREEN_OFF),
            signal(at(19, 20), PhoneEventType.UNLOCK),
            signal(at(19, 23, 30), PhoneEventType.SCREEN_OFF),
            signal(at(20, 8), PhoneEventType.UNLOCK),
            signal(at(20, 9), PhoneEventType.SCREEN_OFF),
            signal(at(20, 17), PhoneEventType.UNLOCK),
        ),
        manual = listOf(
            block(at(18, 10), at(18, 17), Cat.WORK),
            block(at(19, 9), at(19, 18), Cat.WORK),
            block(at(19, 18, 30), at(19, 19, 30), Cat.HEALTH, Sub.GYM),
            block(at(20, 10), at(20, 16), Cat.WORK),
        ),
        apps = listOf(
            AppSession("com.google.android.youtube", Interval(at(18, 21), at(18, 22))),
            AppSession("com.google.android.youtube", Interval(at(20, 17, 30), at(20, 17, 45))),
        ),
    )

    private fun spanGlance(p: GlancePeriod) = Glance.build(p, date(20), zone, config, spanNow, spanCoverage, span, emptyMap())

    @Test
    fun `a day's glance is the timeline's waking shares`() {
        val now = at(21, 10)
        val source = layers(now, night)
        val v = Glance.build(period(GlanceScale.DAY, 20, 20), date(21), zone, config, now, night.first().at, source, emptyMap())
        val dv = dayView(20, now, night.first().at, source)
        assertEquals(dv.wakingTotals.toMap(), v.categories.associate { it.category to it.ms })
        assertEquals(dv.wakingUnknownMs, v.unknown.ms)
        assertConsistent(v)
    }

    @Test
    fun `categories, groups and instances add up to the waking time`() {
        val v = spanGlance(period(GlanceScale.RANGE, 17, 20))
        assertConsistent(v)
        assertInsideDays(v) { dayView(it.dayOfMonth, spanNow, spanCoverage, span) }
        assertEquals(listOf(Cat.WORK, Cat.SCREEN, Cat.HEALTH), v.categories.map { it.category })
        assertEquals(22 * HOUR, v.category(Cat.WORK).ms)
        assertEquals(HOUR, v.group(Cat.HEALTH, Sub.GYM).ms)
        assertEquals(75 * MINUTE, v.group(Cat.SCREEN, Sub.YOUTUBE).ms)
        // Invariant 3 over the whole span.
        val views = (17..20).map { dayView(it, spanNow, spanCoverage, span) }
        assertEquals(views.sumOf { d -> d.wakingTotals.sumOf { it.second } + d.wakingUnknownMs }, v.wakingMs)
    }

    @Test
    fun `time without a subcategory is its own group beside the subcategories`() {
        val now = at(20, 20)
        val source = layers(
            now = now,
            signals = listOf(
                signal(at(20, 6), PhoneEventType.TRACKING_STARTED),
                signal(at(20, 12), PhoneEventType.UNLOCK),
                signal(at(20, 14, 15), PhoneEventType.SCREEN_OFF),
            ),
            manual = listOf(block(at(20, 15), at(20, 17), Cat.WORK)),
            apps = listOf(AppSession("com.google.android.youtube", Interval(at(20, 12, 30), at(20, 14)))),
        )
        val v = Glance.build(period(GlanceScale.DAY, 20, 20), date(20), zone, config, now, at(20, 6), source, emptyMap())
        val screen = v.category(Cat.SCREEN)
        assertEquals(listOf(Sub.YOUTUBE, null), screen.groups.map { it.subcategory })
        assertEquals(listOf(90 * MINUTE, 45 * MINUTE), screen.groups.map { it.ms })
        assertEquals(2, screen.groups[1].instanceCount)
        assertEquals(3, screen.instanceCount)
        assertFalse(screen.ungroupedOnly)
        assertTrue(v.category(Cat.WORK).ungroupedOnly)
        assertConsistent(v)
    }

    @Test
    fun `touching stretches of the same kind are one instance, another source or label starts a new one`() {
        val source = stored(
            block(at(20, 10), at(20, 11), Cat.HEALTH, Sub.GYM),
            block(at(20, 11), at(20, 12), Cat.HEALTH, Sub.GYM),
            block(at(20, 12), at(20, 13), Cat.HEALTH, Sub.GYM, label = "Leg day"),
            block(at(20, 14), at(20, 15), Cat.SCREEN, source = BlockSource.PHONE, label = "Phone"),
            block(at(20, 15), at(20, 15, 30), Cat.SCREEN, Sub.YOUTUBE, source = BlockSource.APP),
            block(at(20, 15, 30), at(20, 16), Cat.SCREEN, source = BlockSource.PHONE, label = "Phone"),
        )
        val v = Glance.build(period(GlanceScale.DAY, 20, 20), date(22), zone, config, at(22, 12), at(1, 4), source, emptyMap())
        val gym = v.group(Cat.HEALTH, Sub.GYM).instances
        assertEquals(listOf(Interval(at(20, 10), at(20, 12)), Interval(at(20, 12), at(20, 13))), gym.map { it.interval })
        assertEquals(listOf(null, "Leg day"), gym.map { it.label })
        val screen = v.category(Cat.SCREEN)
        assertEquals(2, screen.groups.size)
        assertEquals(3, screen.instanceCount)
        assertEquals(listOf("Phone", "Phone"), v.group(Cat.SCREEN, null).instances.map { it.label })
        assertEquals(listOf<String?>(null), v.group(Cat.SCREEN, Sub.YOUTUBE).instances.map { it.label })
        assertConsistent(v)
    }

    @Test
    fun `instances end at the waking edges and never cross a reporting day`() {
        val source = stored(
            block(at(20, 22), at(21, 5), Cat.SOCIAL),
            block(at(22, 5), at(22, 8), Cat.HEALTH, Sub.GYM),
        )
        val now = at(23, 12)
        val wakes = mapOf(date(22) to at(22, 6))
        val v = Glance.build(period(GlanceScale.RANGE, 20, 22), date(23), zone, config, now, at(1, 4), source, wakes)
        val social = v.group(Cat.SOCIAL, null).instances
        assertEquals(listOf(date(20), date(21)), social.map { it.date })
        assertEquals(listOf(Interval(at(20, 22), at(21, 4)), Interval(at(21, 4), at(21, 5))), social.map { it.interval })
        assertEquals(listOf(Interval(at(22, 6), at(22, 8))), v.group(Cat.HEALTH, Sub.GYM).instances.map { it.interval })
        assertInsideDays(v) { dayView(it.dayOfMonth, now, at(1, 4), source, wakes[it]) }
        assertConsistent(v)
    }

    @Test
    fun `sleep is left out, even when it falls inside the waking hours`() {
        // Asleep until 05:00, a look at the phone, asleep again 05:10 → 09:00; the owner says the day began at 05:00.
        val signals = listOf(
            signal(at(19, 20), PhoneEventType.TRACKING_STARTED),
            signal(at(19, 23), PhoneEventType.SCREEN_OFF),
            signal(at(20, 5), PhoneEventType.UNLOCK),
            signal(at(20, 5, 10), PhoneEventType.SCREEN_OFF),
            signal(at(20, 9), PhoneEventType.UNLOCK),
            signal(at(20, 23, 30), PhoneEventType.SCREEN_OFF),
            signal(at(21, 8), PhoneEventType.UNLOCK),
        )
        val now = at(21, 10)
        val source = layers(now, signals)
        val wakes = mapOf(date(20) to at(20, 5))
        val v = Glance.build(period(GlanceScale.DAY, 20, 20), date(21), zone, config, now, at(19, 20), source, wakes)
        val dv = dayView(20, now, at(19, 20), source, at(20, 5))
        assertEquals(Interval(at(20, 5), at(20, 23, 30)), dv.waking)
        assertTrue(v.allInstances.none { it.category == Cat.SLEEP })
        assertEquals(dv.waking.durationMs - (3 * HOUR + 50 * MINUTE), v.wakingMs)
        assertEquals(dv.wakingTotals.sumOf { it.second } + dv.wakingUnknownMs, v.wakingMs)
        assertConsistent(v)
    }

    /** Tracking began Wed 23 Dec at 10:00; now is Fri 25 Dec at 12:00. */
    private val weekNow = at(25, 12)
    private val weekCoverage = at(23, 10)
    private val week = layers(
        now = weekNow,
        signals = listOf(
            signal(weekCoverage, PhoneEventType.TRACKING_STARTED),
            signal(at(23, 10, 30), PhoneEventType.UNLOCK),
            signal(at(23, 22, 30), PhoneEventType.SCREEN_OFF),
            signal(at(24, 7, 30), PhoneEventType.UNLOCK),
            signal(at(24, 9), PhoneEventType.SCREEN_OFF),
            signal(at(24, 18), PhoneEventType.UNLOCK),
            signal(at(24, 23), PhoneEventType.SCREEN_OFF),
            signal(at(25, 8), PhoneEventType.UNLOCK),
            signal(at(25, 9), PhoneEventType.SCREEN_OFF),
            signal(at(25, 11), PhoneEventType.UNLOCK),
        ),
        manual = listOf(block(at(24, 10), at(24, 12), Cat.WORK), block(at(25, 9, 30), at(25, 10, 30), Cat.WORK)),
    )

    private fun weekGlance() = Glance.build(period(GlanceScale.WEEK, 21, 27), date(25), zone, config, weekNow, weekCoverage, week, emptyMap())

    @Test
    fun `unknown stretches are the waking gaps, and before tracking and the future are not collected`() {
        val v = weekGlance()
        assertEquals(7, v.stats.daysInPeriod)
        assertEquals(5, v.stats.daysElapsed)
        assertEquals(3, v.stats.daysObserved)
        assertEquals(4, v.stats.daysNotCollected)
        assertEquals(3, v.stats.daysRecorded)
        assertTrue(v.stats.includesToday)
        assertEquals(date(23), v.coverageStart)
        assertTrue(v.allInstances.all { it.interval.start >= weekCoverage && it.interval.end <= weekNow })
        for (day in 23..25) {
            val dv = dayView(day, weekNow, weekCoverage, week)
            val gaps = dv.waking.minus(dv.life.map { it.interval })
            assertEquals(gaps, v.unknown.instances.filter { it.date == date(day) }.map { it.interval })
        }
        assertInsideDays(v) { dayView(it.dayOfMonth, weekNow, weekCoverage, week) }
        assertConsistent(v)
    }

    @Test
    fun `today ends at now and its last stretch is ongoing`() {
        val v = weekGlance()
        val last = v.allInstances.maxBy { it.interval.end }
        assertEquals(weekNow, last.interval.end)
        assertEquals(date(25), last.date)
        assertTrue(last.ongoing)
        assertEquals(listOf(last), v.allInstances.filter { it.ongoing })

        // Yesterday's stretches are never ongoing, even when they reach the end of their day.
        val yesterday = spanGlance(period(GlanceScale.DAY, 19, 19))
        assertTrue(yesterday.allInstances.none { it.ongoing })
    }

    @Test
    fun `the owner's wake-up time moves where the day's glance begins`() {
        val now = at(21, 10)
        val source = layers(now, night)
        fun glance(wake: Long) = Glance.build(period(GlanceScale.DAY, 20, 20), date(21), zone, config, now, night.first().at, source, mapOf(date(20) to wake))

        val earlier = glance(at(20, 6))
        assertEquals(at(20, 6), earlier.allInstances.minOf { it.interval.start })
        assertEquals(90 * MINUTE + 4 * HOUR + 20 * MINUTE, earlier.unknown.ms)

        val later = glance(at(20, 9))
        assertEquals(at(20, 9), later.allInstances.minOf { it.interval.start })
        assertEquals(3 * HOUR, later.unknown.ms)
    }

    @Test
    fun `time under a missing category reads as Other, under a missing subcategory as the category alone`() {
        val catalog = Catalog(Builtin.CATEGORIES.filter { it.id != Builtin.HOBBY }, Builtin.SUBCATEGORIES.filter { it.id != Builtin.GYM })
        val source = stored(
            block(at(20, 10), at(20, 11), catalog.category(Builtin.HOBBY)),
            block(at(20, 11), at(20, 12), catalog.category(Builtin.HEALTH), catalog.subcategory(Builtin.GYM)),
            // A subcategory left pointing at another category than its entry's.
            block(at(20, 12, 30), at(20, 13), catalog.category(Builtin.OTHER), Sub.YOUTUBE),
        )
        val v = Glance.build(period(GlanceScale.DAY, 20, 20), date(22), zone, config, at(22, 12), at(1, 4), source, emptyMap())
        val other = v.category(Cat.OTHER)
        assertTrue(other.ungroupedOnly)
        assertEquals(90 * MINUTE, other.ms)
        assertEquals(2, other.instanceCount)
        assertTrue(v.category(Cat.HEALTH).ungroupedOnly)
        assertTrue(v.categories.none { it.category.id == Builtin.HOBBY })
        assertConsistent(v)
    }

    @Test
    fun `vacation is one category whatever found it`() {
        val source = stored(
            block(at(20, 10), at(20, 12), vacation, source = BlockSource.VACATION),
            block(at(20, 12), at(20, 14), vacation, source = BlockSource.LOCATION, label = "Away from home"),
        )
        val v = Glance.build(period(GlanceScale.DAY, 20, 20), date(22), zone, config, at(22, 12), at(1, 4), source, emptyMap())
        val row = v.category(vacation)
        assertTrue(row.ungroupedOnly)
        assertEquals(4 * HOUR, row.ms)
        assertEquals(listOf(BlockSource.VACATION, BlockSource.LOCATION), row.groups.single().instances.map { it.source })
        assertEquals(listOf(null, "Away from home"), row.groups.single().instances.map { it.label })
    }

    @Test
    fun `a week's glance equals the sum of its calendar days`() {
        val p = period(GlanceScale.WEEK, 14, 20)
        val v = spanGlance(p)
        val calendar = Calendar.build(date(20), YearMonth.of(2026, 12), zone, config, spanNow, spanCoverage, span, emptyMap())
        val days = calendar.days.values.filter { it.date in p }
        val totals = days.flatMap { it.wakingTotals }.groupBy({ it.first }, { it.second }).mapValues { it.value.sum() }
        assertEquals(totals, v.categories.associate { it.category to it.ms })
        assertEquals(days.sumOf { it.wakingUnknownMs }, v.unknown.ms)
    }

    @Test
    fun `stored and inferred days give the same glance`() {
        val p = period(GlanceScale.DAY, 19, 19)
        val visible = ReportingDay.bounds(date(19), zone, config.dayStartHour)
        val storedDay = StoredTimeline(span.life(visible), emptyList(), listOfNotNull(span.firstUnlock(visible)))
        val inferred = spanGlance(p)
        val fromStore = Glance.build(p, date(20), zone, config, spanNow, spanCoverage, storedDay, emptyMap())
        assertEquals(inferred, fromStore)
        assertTrue(inferred.categories.isNotEmpty())
    }

    @Test
    fun `days can be folded in any order`() {
        val p = period(GlanceScale.RANGE, 17, 20)
        val days = Glance.days(p, date(20), zone, config, spanNow, spanCoverage, span, emptyMap()).toList()
        assertEquals(4, days.size)
        assertEquals(Glance.assemble(p, date(20), date(17), days), Glance.assemble(p, date(20), date(17), days.shuffled(Random(1))))
    }

    @Test
    fun `a typical day counts days without the category as zero`() {
        val source = stored(
            block(at(20, 10), at(20, 11), Cat.HEALTH, Sub.GYM),
            block(at(23, 10), at(23, 11, 30), Cat.HEALTH, Sub.GYM),
        )
        val v = Glance.build(period(GlanceScale.RANGE, 20, 23), date(25), zone, config, at(25, 12), at(1, 4), source, emptyMap())
        assertEquals(4, v.stats.fullDays)
        // 37.5 min exactly (the list shows it as 38m once rounded to the minute); median (0 + 60) / 2.
        val expected = PerDay(meanMs = 37 * MINUTE + 30_000, medianMs = 30 * MINUTE, daysWith = 2, days = 4)
        assertEquals(expected, v.group(Cat.HEALTH, Sub.GYM).perDay)
        assertEquals(expected, v.category(Cat.HEALTH).perDay)
    }

    @Test
    fun `an odd number of days takes the middle day as the median`() {
        val source = stored(
            block(at(20, 9), at(20, 14), Cat.WORK),
            block(at(22, 9), at(22, 14, 20), Cat.WORK),
            block(at(23, 9), at(23, 13, 40), Cat.WORK),
        )
        val v = Glance.build(period(GlanceScale.RANGE, 20, 24), date(25), zone, config, at(25, 12), at(1, 4), source, emptyMap())
        val perDay = v.category(Cat.WORK).perDay!!
        assertEquals(280 * MINUTE, perDay.medianMs)
        assertEquals(180 * MINUTE, perDay.meanMs)
        assertEquals(3, perDay.daysWith)
        assertEquals(5, perDay.days)
    }

    @Test
    fun `today and a partly tracked first day are left out of the typical day`() {
        // Sunday-first week 20–26 Dec; tracking began on Sunday at 14:00; today is Wednesday.
        val source = stored(
            block(at(20, 15), at(20, 17), Cat.WORK),
            block(at(21, 9), at(21, 12), Cat.WORK),
            block(at(22, 9), at(22, 11), Cat.WORK),
            block(at(23, 9), at(23, 11), Cat.WORK),
        )
        val v = Glance.build(period(GlanceScale.WEEK, 20, 26), date(23), zone, config, at(23, 12), at(20, 14), source, emptyMap())
        assertEquals(2, v.stats.fullDays)
        assertEquals(date(20), v.stats.partialFirstDay)
        assertEquals(9 * HOUR, v.category(Cat.WORK).ms)
        assertEquals(PerDay(150 * MINUTE, 150 * MINUTE, 2, 2), v.category(Cat.WORK).perDay)
        assertEquals(2, v.wakingPerDay!!.days)
        // Monday and Tuesday are whole stored days: all 24 h of each are waking time.
        assertEquals(24 * HOUR, v.wakingPerDay.meanMs)
    }

    @Test
    fun `no full day means no typical day`() {
        val source = stored(block(at(21, 9), at(21, 10), Cat.WORK))
        fun assertNone(p: GlancePeriod) {
            val v = Glance.build(p, date(21), zone, config, at(21, 12), at(1, 4), source, emptyMap())
            assertEquals(0, v.stats.fullDays)
            assertNull(v.wakingPerDay)
            assertNull(v.unknown.perDay)
            assertTrue(v.categories.isNotEmpty() && v.categories.all { c -> c.perDay == null && c.groups.all { it.perDay == null } })
            val state = uiState(v, GlanceMetric.PER_DAY)
            assertFalse(state.perDayAvailable)
            assertEquals(GlanceMetric.TOTAL, state.shownMetric)
        }
        assertNone(period(GlanceScale.DAY, 21, 21))
        assertNone(period(GlanceScale.WEEK, 21, 27))

        // A day already over is full, but the DAY scale never offers a typical day.
        val past = Glance.build(period(GlanceScale.DAY, 21, 21), date(22), zone, config, at(22, 12), at(1, 4), source, emptyMap())
        assertEquals(1, past.stats.fullDays)
        assertFalse(uiState(past, GlanceMetric.PER_DAY).perDayAvailable)

        val withFullDays = Glance.build(period(GlanceScale.WEEK, 21, 27), date(22), zone, config, at(22, 12), at(1, 4), source, emptyMap())
        assertEquals(GlanceMetric.PER_DAY, uiState(withFullDays, GlanceMetric.PER_DAY).shownMetric)
    }

    private fun uiState(v: GlanceView, metric: GlanceMetric, exclusions: GlanceExclusions = GlanceExclusions()) = GlanceUiState(
        period = v.period,
        anchor = v.today,
        bounds = GlanceBounds(v.coverageStart ?: v.today, v.today),
        view = v,
        exclusions = exclusions,
        shares = Glance.shares(v, exclusions),
        expanded = emptySet(),
        pages = emptyMap(),
        metric = metric,
    )

    @Test
    fun `a category's typical day is its groups' days summed`() {
        val source = stored(
            block(at(20, 10), at(20, 11), Cat.SCREEN, Sub.YOUTUBE, BlockSource.APP),
            block(at(21, 10), at(21, 10, 45), Cat.SCREEN, source = BlockSource.PHONE, label = "Phone"),
            block(at(22, 10), at(22, 10, 30), Cat.SCREEN, Sub.YOUTUBE, BlockSource.APP),
            block(at(22, 11), at(22, 11, 15), Cat.SCREEN, source = BlockSource.PHONE, label = "Phone"),
        )
        val v = Glance.build(period(GlanceScale.RANGE, 20, 22), date(25), zone, config, at(25, 12), at(1, 4), source, emptyMap())
        assertEquals(PerDay(50 * MINUTE, 45 * MINUTE, 3, 3), v.category(Cat.SCREEN).perDay)
        assertEquals(PerDay(30 * MINUTE, 30 * MINUTE, 2, 3), v.group(Cat.SCREEN, Sub.YOUTUBE).perDay)
        assertEquals(PerDay(20 * MINUTE, 15 * MINUTE, 2, 3), v.group(Cat.SCREEN, null).perDay)
    }

    @Test
    fun `unchecking rows never changes a typical day`() {
        val v = spanGlance(period(GlanceScale.WEEK, 14, 20))
        assertEquals(2, v.stats.fullDays)
        fun perDays(view: GlanceView) =
            view.categories.flatMap { c -> listOf(c.perDay) + c.groups.map { it.perDay } } + view.unknown.perDay + view.wakingPerDay
        val before = perDays(v)
        val exclusions = GlanceExclusions().toggle(v.categories.first().key).toggle(GlanceKey.UnknownKey)
        val state = uiState(v, GlanceMetric.PER_DAY, exclusions)
        assertNull(state.shares!!.of(v.categories.first().key))
        assertTrue(state.perDayAvailable)
        assertEquals(before, perDays(state.view!!))
        assertTrue(before.all { it != null && it.days == 2 })
    }
}
