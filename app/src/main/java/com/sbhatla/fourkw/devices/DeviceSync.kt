package com.sbhatla.fourkw.devices

import android.content.Context
import com.sbhatla.fourkw.app
import com.sbhatla.fourkw.data.DeviceBucketEntity
import com.sbhatla.fourkw.data.DeviceBucketKind
import com.sbhatla.fourkw.data.DeviceEntity
import com.sbhatla.fourkw.data.DeviceEventEntity
import com.sbhatla.fourkw.data.Repository
import com.sbhatla.fourkw.domain.DAY
import com.sbhatla.fourkw.domain.DeviceActivity
import com.sbhatla.fourkw.domain.HOUR
import com.sbhatla.fourkw.domain.MINUTE
import com.sbhatla.fourkw.domain.SyncProblem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import java.io.IOException

/** What checking an address found. */
sealed interface Probe {
    data class Found(val baseUrl: String, val info: AwInfo, val hasWindow: Boolean, val hasAfk: Boolean) : Probe

    data class Failed(val message: String, val problem: SyncProblem?) : Probe
}

/**
 * Reads each device's ActivityWatch through Tailscale: hourly, when the app opens, and when its lane icon is
 * tapped, on any network. Tailscale on this phone is switched on for the read and off again after, when it
 * was off. Each bucket's read continues where the last one stopped; the first goes back to when observation began.
 */
object DeviceSync {
    const val MAX_DEVICES = 4
    const val PERIOD_MS = HOUR

    /** One read or check at a time, so Tailscale sessions never overlap. */
    private val mutex = Mutex()

    /** When each device was last tried, worked or not; guarded by [mutex]. */
    private val triedAt = HashMap<Long, Long>()

    /** Opening the app within this of a device's last try doesn't try it again. */
    private const val FRESH_MS = 5 * MINUTE

    /** One request covers at most this much time, so a long first read stays a few small responses. */
    private const val CHUNK_MS = DAY

    /** A first read goes back to when observation began, but never further than this. */
    private const val BACKFILL_MS = 14 * DAY

    /** With nothing new, the next read still starts this far back: watchers hold events briefly before sending. */
    private const val SETTLE_MS = 10 * MINUTE

    /** After switching Tailscale on, how long a computer may take to answer while the tunnel to it comes up. */
    private const val REACH_TIMEOUT_MS = 10_000

    /**
     * Asks what answers at [address], a computer's tailnet address: an ActivityWatch, and whether it has the
     * window and AFK watchers. Switches Tailscale on for the check when it's off.
     */
    suspend fun probe(context: Context, address: String): Probe = exclusive(context) {
        val url = AwClient.baseUrl(address) ?: return@exclusive Probe.Failed("Enter an address like 100.101.102.103", SyncProblem.BAD_ADDRESS)
        if (!DeviceSetup.isTailnet(AwClient.host(url))) {
            return@exclusive Probe.Failed("That isn't a Tailscale address; those start with 100.", SyncProblem.NOT_TAILNET)
        }
        val open = when (val s = TailscaleSwitch.open(context, foreground = true)) {
            is TailscaleSwitch.Session.Failed -> return@exclusive Probe.Failed(s.message, s.problem)
            is TailscaleSwitch.Session.Open -> s
        }
        session = open
        try {
            withContext(Dispatchers.IO) {
                if (open.switchedOn) AwClient.awaitReachable(url, REACH_TIMEOUT_MS)
                val info = AwClient.info(url)
                val buckets = AwClient.buckets(url).filter { it.hostname.equals(info.hostname, ignoreCase = true) }
                Probe.Found(url, info, buckets.any { it.type == AwClient.WINDOW_TYPE }, buckets.any { it.type == AwClient.AFK_TYPE })
            }
        } catch (e: IOException) {
            Probe.Failed(e.message ?: "Couldn't reach it", (e as? AwException)?.problem)
        }
    }

    /**
     * Reads every device not tried in the last few minutes, all in one Tailscale session. [foreground] while
     * 4kw is on screen. A tap's read pauses and resumes 4kw, and the resume lands here; skipping what was just
     * tried keeps it from reading again, and from overwriting what the tap found.
     */
    suspend fun syncAll(context: Context, foreground: Boolean = false) {
        exclusive(context) {
            val now = System.currentTimeMillis()
            val due = context.app.repository.devices().filter {
                val last = maxOf(it.lastSyncAt ?: 0, triedAt[it.id] ?: 0)
                now - last >= FRESH_MS
            }
            if (due.isEmpty()) {
                session = TailscaleSwitch.leftOn(context)
                return@exclusive
            }
            readAll(context, due, foreground)
        }
    }

    /** Reads one device now; returns why it failed, or null. [foreground] while 4kw is on screen. */
    suspend fun sync(context: Context, deviceId: Long, foreground: Boolean = false): String? = exclusive(context) {
        val device = context.app.repository.device(deviceId) ?: return@exclusive null
        readAll(context, listOf(device), foreground)[deviceId]
    }

    /** The Tailscale session a read under [exclusive] opened, if it opened one. */
    private class Hold {
        var session: TailscaleSwitch.Session.Open? = null
    }

    /**
     * Runs [block] holding [mutex]. Its result comes back as soon as the read is done; switching Tailscale off
     * after it, which can take several seconds, follows in the app's scope, still holding [mutex], so the next
     * read can't start before Tailscale is off. It is switched off even when [block] fails or is cancelled.
     */
    private suspend fun <T> exclusive(context: Context, block: suspend Hold.() -> T): T {
        mutex.lock()
        val hold = Hold()
        try {
            return hold.block()
        } finally {
            val session = hold.session
            if (session == null) {
                mutex.unlock()
            } else {
                context.app.appScope.launch {
                    try {
                        session.close()
                    } finally {
                        mutex.unlock()
                    }
                }
            }
        }
    }

    /**
     * Reads [devices], those at tailnet addresses inside one Tailscale session; returns why each failed, or
     * null. A computer still at a Wi-Fi address is read as it is, without Tailscale.
     */
    private suspend fun Hold.readAll(context: Context, devices: List<DeviceEntity>, foreground: Boolean): Map<Long, String?> {
        val repository = context.app.repository
        val results = HashMap<Long, String?>()
        val now = System.currentTimeMillis()
        devices.forEach { triedAt[it.id] = now }
        val (viaTailnet, direct) = devices.partition { DeviceSetup.isTailnet(AwClient.host(it.baseUrl)) }
        direct.forEach { results[it.id] = readOne(repository, it, awaitTunnel = false) }
        if (viaTailnet.isEmpty()) return results
        when (val session = TailscaleSwitch.open(context, foreground)) {
            is TailscaleSwitch.Session.Failed -> viaTailnet.forEach {
                repository.markDeviceFailed(it.id, session.message, session.problem)
                results[it.id] = session.message
            }
            is TailscaleSwitch.Session.Open -> {
                this.session = session
                viaTailnet.forEach { results[it.id] = readOne(repository, it, awaitTunnel = session.switchedOn) }
            }
        }
        return results
    }

    /** Reads one device; returns why it failed, or null. [awaitTunnel] just after Tailscale was switched on. */
    private suspend fun readOne(repository: Repository, device: DeviceEntity, awaitTunnel: Boolean): String? = try {
        withContext(Dispatchers.IO) {
            if (awaitTunnel) AwClient.awaitReachable(device.baseUrl, REACH_TIMEOUT_MS)
            read(repository, device)
        }
        null
    } catch (e: IOException) {
        val message = e.message ?: "Couldn't read it"
        repository.markDeviceFailed(device.id, message, (e as? AwException)?.problem)
        message
    }

    private suspend fun read(repository: Repository, device: DeviceEntity) {
        val now = System.currentTimeMillis()
        val info = AwClient.info(device.baseUrl)
        if (info.deviceId != device.awDeviceId) {
            throw AwException("A different computer answers there now (${info.hostname})", SyncProblem.OTHER_COMPUTER)
        }
        repository.addDeviceBuckets(
            AwClient.buckets(device.baseUrl).mapNotNull { b -> kindOf(b, info.hostname)?.let { DeviceBucketEntity(device.id, b.id, it, cursor = null) } },
        )
        val firstFrom = (repository.coverageStart() ?: (now - DAY)).coerceAtLeast(now - BACKFILL_MS)
        for (bucket in repository.deviceBuckets(device.id)) {
            var from = bucket.cursor ?: firstFrom
            var latest: Long? = null
            while (from < now) {
                val to = minOf(from + CHUNK_MS, now)
                val rows = AwClient.events(device.baseUrl, bucket.bucketId, from, to).mapNotNull { toRow(it, device.id, bucket) }
                repository.importDeviceEvents(device.id, bucket.bucketId, rows)?.let { start -> latest = maxOf(latest ?: start, start) }
                from = to
            }
            // From the newest event's start: ActivityWatch keeps extending that event, so the next read sees it whole.
            repository.setDeviceCursor(device.id, bucket.bucketId, latest ?: (now - SETTLE_MS))
        }
        repository.markDeviceSynced(device.id, now)
    }

    /** Only this computer's own window and AFK buckets: aw-sync may hold copies of other computers' buckets. */
    internal fun kindOf(bucket: AwBucket, hostname: String): DeviceBucketKind? {
        if (!bucket.hostname.equals(hostname, ignoreCase = true)) return null
        return when (bucket.type) {
            AwClient.WINDOW_TYPE -> DeviceBucketKind.WINDOW
            AwClient.AFK_TYPE -> DeviceBucketKind.AFK
            else -> null
        }
    }

    internal fun toRow(event: AwEvent, deviceId: Long, bucket: DeviceBucketEntity): DeviceEventEntity? {
        val base = DeviceEventEntity(
            deviceId = deviceId,
            bucketId = bucket.bucketId,
            eventId = event.id,
            kind = bucket.kind,
            startAt = event.start,
            endAt = event.end,
        )
        return when (bucket.kind) {
            DeviceBucketKind.WINDOW -> event.app?.let { base.copy(app = it, title = DeviceActivity.browserTitle(it, event.title)) }
            DeviceBucketKind.AFK -> when (event.status) {
                "afk" -> base.copy(away = true)
                "not-afk" -> base.copy(away = false)
                else -> null
            }
        }
    }
}
