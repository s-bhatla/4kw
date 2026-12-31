package com.sbhatla.fourkw.domain

data class Config(
    /** Local hour at which a reporting day starts (04:00 → 04:00). */
    val dayStartHour: Int = 4,
    /** Sleep window in minutes after local midnight; may wrap past midnight. */
    val sleepStartMinute: Int = 23 * 60,
    val sleepEndMinute: Int = 8 * 60,
    /** An idle period overlapping the sleep window by at least this much is sleep in its entirety. */
    val sleepMinOverlapMinutes: Int = 60,
    /** Idle periods and unaccounted pieces shorter than this never prompt. */
    val gapThresholdMinutes: Int = 30,
    /** Farther than this from Home counts as vacation / travel rather than "out". */
    val farAwayKm: Int = 50,
    /** Location fixes must span at least this long before a place/out/away slot counts. */
    val placeMinDwellMinutes: Int = 10,
    val trackingEnabled: Boolean = false,
    /** The timeline shows the whole reporting day instead of only the waking hours. */
    val showWholeDay: Boolean = false,
    /** How many computer lanes come before the phone's; first by default. */
    val phoneLaneIndex: Int = 0,
)
