package com.sbhatla.fourkw.domain

/** Icons a device lane can carry; drawn as line icons in the app's own style. */
enum class DeviceIcon(val label: String) {
    WINDOWS("Windows laptop"),
    MAC("Mac"),
    LINUX("Linux"),
    DESKTOP("Desktop"),
    TABLET("Tablet"),
    OTHER("Other"),
}

/** A computer running ActivityWatch that 4kw reads over the local network. */
data class Device(
    val id: Long,
    val name: String,
    val icon: DeviceIcon,
    val baseUrl: String,
    /** ActivityWatch's own id for its installation: the same computer at a new address is the same device. */
    val awDeviceId: String,
    val hostname: String,
    val version: String,
    /** The last read that finished. */
    val lastSyncAt: Long?,
    /** Why the last attempt failed, in words; null once one succeeds. */
    val lastError: String?,
    /** What kind of failure [lastError] is, so 4kw can say what to do; null when it worked or the kind isn't known. */
    val problem: SyncProblem?,
)

/** Why reading a computer's ActivityWatch failed, as a kind 4kw can explain step by step. */
enum class SyncProblem {
    /** Tailscale on this phone couldn't be switched on (not installed, signed out, or it didn't connect), so no tailnet address can be reached. */
    TAILSCALE_OFF,

    /** Another app's VPN is on; Android runs one at a time, and 4kw doesn't push it aside for Tailscale. */
    OTHER_VPN,

    /** Nothing answered in time: the computer is asleep, off the tailnet, or (at an old Wi-Fi address) somewhere else. */
    NO_ANSWER,

    /** The computer is there but nothing listens on the port: Tailscale Serve isn't sharing it, or ActivityWatch isn't running. */
    REFUSED,

    /** The address can't be reached from this phone. */
    NO_ROUTE,

    /** A different ActivityWatch answers at the computer's address. */
    OTHER_COMPUTER,

    /** Something answered, but not ActivityWatch. */
    NOT_ACTIVITYWATCH,

    /** ActivityWatch asks for an API key. */
    API_KEY,

    /** ActivityWatch refused the request's host. */
    HOST_REFUSED,

    /** ActivityWatch answered with another HTTP error. */
    SERVER_ERROR,

    /** ActivityWatch sent times 4kw can't read. */
    UNREADABLE_TIME,

    /** What was typed isn't an address. */
    BAD_ADDRESS,

    /** What was typed isn't a tailnet address. */
    NOT_TAILNET,
}

/** What one ActivityWatch event says, reduced to what a lane needs. Window titles are never kept. */
sealed interface DeviceSignal {
    val interval: Interval

    /** The AFK watcher: [away] is false while there was keyboard or mouse input. */
    data class Presence(override val interval: Interval, val away: Boolean) : DeviceSignal

    /** The window watcher: [app] was the window in front; [title] is kept for browser tabs only. */
    data class Window(override val interval: Interval, val app: String, val title: String? = null) : DeviceSignal
}

/** One app (and, in a browser, one tab) in front while someone was at the device. */
data class DeviceApp(val app: String, val title: String?, val interval: Interval)

/** One line of what a device was used for: the same app and tab, across short breaks, with the time actually in front. */
data class DeviceUse(val app: String, val title: String?, val interval: Interval, val activeMs: Long)

/** One device's lane over a stretch of time: a computer's, or this phone's own. */
data class DeviceLane(
    /** The computer's id; [PHONE_ID] for this phone. */
    val id: Long,
    val name: String,
    /** The computer's line icon; null for this phone. */
    val icon: DeviceIcon?,
    /** When someone was at the device, chronological and disjoint. */
    val active: List<Interval>,
    /** Apps in front while active, chronological. */
    val apps: List<DeviceApp>,
    /** Each app's tint on this day, so the lane and the details agree. */
    val tints: Map<String, Long>,
    /** Everything up to here has been read from the device; later time is not synced yet, not idle. Null: never synced. */
    val syncedThrough: Long?,
    /** The last read failed: the lane's head offers what to do about it. */
    val failing: Boolean,
) {
    /** Read live from this phone's unlocks and usage record: never behind, never failing, nothing to sync. */
    val isThisPhone: Boolean get() = id == PHONE_ID

    companion object {
        /** Room never generates 0, so it can't name a computer. */
        const val PHONE_ID = 0L
    }
}

object DeviceActivity {
    /** Moving between two windows of one app leaves a brief gap; anything shorter is the same stretch. */
    const val SAME_APP_MS: Long = 2_000

    /** Time the AFK watcher reports input, merged. Time without any AFK event is not active: the watcher wasn't running. */
    fun active(signals: List<DeviceSignal>): List<Interval> =
        union(signals.filterIsInstance<DeviceSignal.Presence>().filter { !it.away }.map { it.interval })

    /** Windows in front during [active] time, stretches of the same app and tab merged. */
    fun apps(signals: List<DeviceSignal>, active: List<Interval>): List<DeviceApp> {
        val clipped = ArrayList<DeviceApp>()
        for (w in signals.filterIsInstance<DeviceSignal.Window>().sortedBy { it.interval.start }) {
            // First active stretch that ends after the window opened.
            var i = active.binarySearch { if (it.end <= w.interval.start) -1 else 1 }.let { -(it + 1) }
            while (i < active.size && active[i].start < w.interval.end) {
                w.interval.intersect(active[i])?.let { clipped += DeviceApp(w.app, w.title, it) }
                i++
            }
        }
        val merged = ArrayList<DeviceApp>()
        for (a in clipped) {
            val last = merged.lastOrNull()
            if (last != null && last.app == a.app && last.title == a.title && a.interval.start - last.interval.end <= SAME_APP_MS) {
                merged[merged.lastIndex] = last.copy(interval = Interval(last.interval.start, maxOf(last.interval.end, a.interval.end)))
            } else {
                merged += a
            }
        }
        return merged
    }

    /**
     * What a device was used for inside [span], in order: lines with less than [minMs] in front are left out,
     * and the same app and tab either side of a break up to [joinGapMs] (or of a glance at something else) reads
     * as one line.
     */
    fun uses(apps: List<DeviceApp>, span: Interval, joinGapMs: Long = 2 * MINUTE, minMs: Long = MINUTE): List<DeviceUse> {
        fun join(items: List<DeviceUse>): List<DeviceUse> {
            val out = ArrayList<DeviceUse>()
            for (u in items) {
                val last = out.lastOrNull()
                if (last != null && last.app == u.app && last.title == u.title && u.interval.start - last.interval.end <= joinGapMs) {
                    out[out.lastIndex] = last.copy(interval = Interval(last.interval.start, u.interval.end), activeMs = last.activeMs + u.activeMs)
                } else {
                    out += u
                }
            }
            return out
        }
        val parts = apps.mapNotNull { a -> a.interval.intersect(span)?.let { DeviceUse(a.app, a.title, it, it.durationMs) } }
        return join(join(parts).filter { it.activeMs >= minMs })
    }

    /**
     * This phone's lane: in use while unlocked ([sessions], chronological and disjoint), with each app's time in
     * front inside that, named by [label].
     */
    fun phoneLane(sessions: List<Interval>, appSessions: List<AppSession>, label: (String) -> String): DeviceLane {
        val inFront = apps(appSessions.map { DeviceSignal.Window(it.interval, label(it.packageName)) }, sessions)
        return DeviceLane(DeviceLane.PHONE_ID, "Phone", null, sessions, inFront, tints(totals(inFront)), syncedThrough = null, failing = false)
    }

    /** The lanes in the owner's order: computers by position, with the phone's lane [phoneIndex] lanes in. */
    fun ordered(computers: List<DeviceLane>, phone: DeviceLane, phoneIndex: Int): List<DeviceLane> =
        computers.toMutableList().apply { add(phoneIndex.coerceIn(0, size), phone) }

    /** An app as people call it, without ".exe" or ".app". */
    fun appName(app: String): String = app.removeSuffix(".exe").removeSuffix(".EXE").removeSuffix(".app")

    private val BROWSERS = setOf(
        "brave", "brave browser", "chrome", "google chrome", "chromium", "msedge", "microsoft edge", "firefox",
        "opera", "vivaldi", "arc", "safari", "zen",
    )

    /** A cleaned tab title when [app] is a browser; null for every other app, whose window titles are never kept. */
    fun browserTitle(app: String, title: String?): String? {
        if (appName(app).lowercase() !in BROWSERS || title.isNullOrBlank()) return null
        val cleaned = title
            .replace(BROWSER_SUFFIX, "")
            .replace(UNREAD_COUNT, "")
            .trim()
        return cleaned.ifEmpty { null }
    }

    /** Browsers end their window title with their own name; only that is cut, never the site's own " - YouTube". */
    private val BROWSER_SUFFIX = Regex(
        "\\s+[-\u2013\u2014]\\s+(Brave|Google Chrome|Chromium|Mozilla Firefox|Firefox|Microsoft\u200b? ?Edge|Opera|Vivaldi|Arc|Safari|Zen Browser)\\s*$",
    )
    private val UNREAD_COUNT = Regex("^\\(\\d+\\)\\s*")

    /** The time each app was in front over [apps], largest first. */
    fun totals(apps: List<DeviceApp>): List<Pair<String, Long>> {
        val totals = HashMap<String, Long>()
        for (a in apps) totals[a.app] = (totals[a.app] ?: 0) + a.interval.durationMs
        return totals.entries.sortedByDescending { it.value }.map { it.key to it.value }
    }

    /**
     * A muted tint per app, so apps can be told apart without looking like categories: low chroma, at hues away
     * from purple. Each app keeps the hue its name hashes to unless a busier app already holds it, so colours stay
     * the same from day to day while two apps on screen never share one.
     */
    fun tints(totals: List<Pair<String, Long>>): Map<String, Long> {
        val taken = HashSet<Int>()
        val out = LinkedHashMap<String, Long>()
        for ((app, _) in totals) {
            val preferred = Math.floorMod(appName(app).lowercase().hashCode(), TINT_HUES.size)
            val slot = (0 until TINT_HUES.size).map { (preferred + it) % TINT_HUES.size }.firstOrNull { it !in taken }
            if (slot == null) {
                out[app] = Oklch(TINT_L, 0.0, 0.0).toArgb()
            } else {
                taken += slot
                out[app] = Oklch(TINT_L, TINT_C, TINT_HUES[slot]).toArgb()
            }
        }
        return out
    }

    /** Six hues far enough apart to tell at low chroma; nothing between blue and red, so no purple. */
    private val TINT_HUES = listOf(25.0, 80.0, 130.0, 175.0, 215.0, 250.0)
    private const val TINT_L = 0.76
    private const val TINT_C = 0.09

    fun union(intervals: List<Interval>): List<Interval> {
        val out = ArrayList<Interval>()
        for (i in intervals.sortedBy { it.start }) {
            val last = out.lastOrNull()
            if (last != null && i.start <= last.end) {
                if (i.end > last.end) out[out.lastIndex] = Interval(last.start, i.end)
            } else {
                out += i
            }
        }
        return out
    }
}
