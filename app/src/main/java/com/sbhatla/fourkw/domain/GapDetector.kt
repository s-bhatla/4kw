package com.sbhatla.fourkw.domain

import java.time.ZoneId

object GapDetector {
    /**
     * Pieces of an idle period worth asking about: not sleep, not covered by a location slot,
     * a manual entry or an already-recorded gap, and each at least the gap threshold long.
     */
    fun unaccounted(idle: Interval, config: Config, zone: ZoneId, covered: List<Interval>): List<Interval> {
        val threshold = config.gapThresholdMinutes * MINUTE
        if (idle.durationMs < threshold) return emptyList()
        if (SleepRule.isSleep(idle, config, zone)) return emptyList()
        return idle.minus(covered).filter { it.durationMs >= threshold }
    }
}
