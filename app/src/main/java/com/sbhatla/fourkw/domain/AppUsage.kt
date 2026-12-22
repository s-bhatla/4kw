package com.sbhatla.fourkw.domain

/** What Android's usage record says happened, reduced to what 4kw needs. */
enum class UsageKind {
    /** An activity of [UsageSignal.packageName] came to the front. */
    FOREGROUND,

    /** An activity of [UsageSignal.packageName] left the front. */
    BACKGROUND,

    /** The lock screen went away. */
    UNLOCK,

    /** The screen went off or the lock screen came back: nothing is in use any more. */
    LOCKED,
}

data class UsageSignal(val at: Long, val kind: UsageKind, val packageName: String? = null)

/** One app continuously in front. */
data class AppSession(val packageName: String, val interval: Interval)

object AppUsage {
    /** Moving between two screens of one app leaves a brief gap; anything shorter is the same session. */
    const val SAME_SESSION_MS: Long = 2_000

    /** Sessions that have ended, and the start of the one still in front when the signals stop. */
    data class Sessions(val closed: List<AppSession>, val openSince: Long?)

    fun sessions(signals: List<UsageSignal>): Sessions {
        val raw = ArrayList<AppSession>()
        var current: String? = null
        var since = 0L
        fun close(at: Long) {
            current?.let { if (at > since) raw += AppSession(it, Interval(since, at)) }
            current = null
        }
        for (s in signals.sortedBy { it.at }) {
            when (s.kind) {
                UsageKind.FOREGROUND -> if (s.packageName != current) {
                    close(s.at)
                    current = s.packageName
                    since = s.at
                }
                UsageKind.BACKGROUND -> if (s.packageName == current) close(s.at)
                UsageKind.LOCKED -> close(s.at)
                UsageKind.UNLOCK -> Unit
            }
        }
        val merged = ArrayList<AppSession>()
        for (session in raw) {
            val last = merged.lastOrNull()
            if (last != null && last.packageName == session.packageName && session.interval.start - last.interval.end <= SAME_SESSION_MS) {
                merged[merged.lastIndex] = last.copy(interval = Interval(last.interval.start, session.interval.end))
            } else {
                merged += session
            }
        }
        return Sessions(merged, since.takeIf { current != null })
    }

    /**
     * Phone time inside apps that have a subcategory, as Screen time blocks of that subcategory.
     * App time only counts while the phone was observed in use, so it never claims more than phone use does.
     * [phoneSessions] are chronological and disjoint, as [PhoneActivity] derives them.
     */
    fun screenBlocks(apps: List<AppSession>, phoneSessions: List<Interval>, catalog: Catalog): List<Block> {
        val out = ArrayList<Block>()
        for (app in apps) {
            val subcategory = catalog.forPackage(app.packageName) ?: continue
            // First session that ends after the app came to the front.
            var i = phoneSessions.binarySearch { if (it.end <= app.interval.start) -1 else 1 }.let { -(it + 1) }
            while (i < phoneSessions.size && phoneSessions[i].start < app.interval.end) {
                app.interval.intersect(phoneSessions[i])?.let {
                    out += Block(it, subcategory.category, BlockSource.APP, subcategory.label, subcategory = subcategory)
                }
                i++
            }
        }
        return out
    }
}
