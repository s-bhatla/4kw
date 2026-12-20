package com.sbhatla.fourkw.domain

enum class PhoneEventType { SCREEN_ON, SCREEN_OFF, UNLOCK, TRACKING_STARTED, SHUTDOWN }

data class PhoneSignal(val at: Long, val type: PhoneEventType)

data class PhoneActivity(
    /** Unlock → screen off: the phone was in use. */
    val sessions: List<Interval>,
    /** Screen off → next unlock, with continuous tracking throughout. */
    val idles: List<Interval>,
) {
    companion object {
        /**
         * Screen-on without unlock (peeking at the lock screen) does not end an idle period.
         * Tracking restarts and shutdowns break the chain: time before them is not observed.
         * An open session is extended to [now] when given (the phone is in use right now).
         */
        fun derive(signals: List<PhoneSignal>, now: Long?): PhoneActivity {
            val sessions = ArrayList<Interval>()
            val idles = ArrayList<Interval>()
            var sessionStart: Long? = null
            var idleStart: Long? = null
            for (s in signals.sortedBy { it.at }) {
                when (s.type) {
                    PhoneEventType.UNLOCK -> if (sessionStart == null) {
                        idleStart?.let { if (s.at > it) idles += Interval(it, s.at) }
                        idleStart = null
                        sessionStart = s.at
                    }
                    PhoneEventType.SCREEN_OFF -> {
                        sessionStart?.let { sessions += Interval(it, s.at) }
                        sessionStart = null
                        if (idleStart == null) idleStart = s.at
                    }
                    PhoneEventType.TRACKING_STARTED, PhoneEventType.SHUTDOWN -> {
                        sessionStart?.let { sessions += Interval(it, s.at) }
                        sessionStart = null
                        idleStart = null
                    }
                    PhoneEventType.SCREEN_ON -> Unit
                }
            }
            val open = sessionStart
            if (open != null && now != null && now > open) sessions += Interval(open, now)
            return PhoneActivity(sessions, idles)
        }
    }
}
