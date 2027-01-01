package com.sbhatla.fourkw.domain

enum class PhoneEventType { SCREEN_ON, SCREEN_OFF, UNLOCK, TRACKING_STARTED, SHUTDOWN, CALL_START, CALL_END }

data class PhoneSignal(val at: Long, val type: PhoneEventType)

data class PhoneActivity(
    /** Unlock → screen off: the phone was in use. */
    val sessions: List<Interval>,
    /** Screen off → next unlock, with continuous tracking throughout. */
    val idles: List<Interval>,
    /**
     * Call start → call end: a phone or internet call was on, whatever the screen, the lock or the app in front.
     * Calls overlap sessions and idles; they are kept apart and take precedence where the day is resolved.
     */
    val calls: List<Interval>,
) {
    companion object {
        /** Shorter stretches are apps briefly taking the call audio (a voice note), not a conversation. */
        const val MIN_CALL_MS: Long = 30_000

        /**
         * Screen-on without unlock (peeking at the lock screen) does not end an idle period.
         * Tracking restarts and shutdowns break the chain: time before them is not observed.
         * An open session or call is extended to [now] when given (it is still going on).
         */
        fun derive(signals: List<PhoneSignal>, now: Long?): PhoneActivity {
            val sessions = ArrayList<Interval>()
            val idles = ArrayList<Interval>()
            val calls = ArrayList<Interval>()
            var sessionStart: Long? = null
            var idleStart: Long? = null
            var callStart: Long? = null
            fun endCall(at: Long) {
                callStart?.let { if (at - it >= MIN_CALL_MS) calls += Interval(it, at) }
                callStart = null
            }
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
                        endCall(s.at)
                    }
                    PhoneEventType.CALL_START -> if (callStart == null) callStart = s.at
                    PhoneEventType.CALL_END -> endCall(s.at)
                    PhoneEventType.SCREEN_ON -> Unit
                }
            }
            val open = sessionStart
            if (open != null && now != null && now > open) sessions += Interval(open, now)
            if (now != null) endCall(now)
            return PhoneActivity(sessions, idles, calls)
        }
    }
}
