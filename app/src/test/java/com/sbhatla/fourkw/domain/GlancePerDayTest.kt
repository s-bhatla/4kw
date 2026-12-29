package com.sbhatla.fourkw.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GlancePerDayTest {
    @Test
    fun `an empty series has no typical day`() {
        assertNull(Glance.perDay(LongArray(0)))
    }

    @Test
    fun `the median of an even count is the mean of the middle two, rounded half up`() {
        assertEquals(90_000L, Glance.perDay(longArrayOf(3 * MINUTE, 0, 2 * MINUTE, MINUTE))!!.medianMs)
        assertEquals(2L, Glance.perDay(longArrayOf(1, 2))!!.medianMs)
        // The mean rounds the same way: 3 ms over 2 days is 1.5 → 2.
        assertEquals(2L, Glance.perDay(longArrayOf(1, 2))!!.meanMs)
    }

    @Test
    fun `a series of zeros has a zero typical day and no days with time`() {
        assertEquals(PerDay(meanMs = 0, medianMs = 0, daysWith = 0, days = 3), Glance.perDay(LongArray(3)))
    }
}
