package com.sbhatla.fourkw.devices

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.IOException

/** What checking an address found. */
sealed interface Probe {
    data class Found(val baseUrl: String, val info: AwInfo, val hasWindow: Boolean, val hasAfk: Boolean) : Probe

    data class Failed(val message: String) : Probe
}

/**
 * Reads each device's ActivityWatch over the local network: hourly, when the app opens, and when its lane
 * icon is tapped. Only on Wi-Fi or Ethernet; elsewhere nothing is tried and lanes show "not synced" past the
 * last read. Each bucket's read continues where the last one stopped; the first goes back to when
 * observation began.
 */
object DeviceSync {
    const val MAX_DEVICES = 4
    const val PERIOD_MS = HOUR

    private val mutex = Mutex()

    /** Opening the app within this of a device's last read doesn't read it again. */
    private const val FRESH_MS = 5 * MINUTE

    /** One request covers at most this much time, so a long first read stays a few small responses. */
    private const val CHUNK_MS = DAY

    /** A first read goes back to when observation began, but never further than this. */
    private const val BACKFILL_MS = 14 * DAY

    /** With nothing new, the next read still starts this far back: watchers hold events briefly before sending. */
    private const val SETTLE_MS = 10 * MINUTE

    /** Searching the Wi-Fi: addresses tried at once, and how long each may take to accept a connection. */
    private const val SEARCH_PARALLEL = 64
    private const val SEARCH_TIMEOUT_MS = 500

    /** On Wi-Fi or Ethernet, where the owner's computers can be. */
    @Suppress("DEPRECATION")
    fun onLocalNetwork(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        return cm.allNetworks.any { network ->
            cm.getNetworkCapabilities(network)?.let {
                it.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || it.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
            } == true
        }
    }

    /** Asks what answers at [address]: an ActivityWatch, and whether it has the window and AFK watchers. */
    suspend fun probe(context: Context, address: String): Probe {
        val urls = AwClient.baseUrls(address)
        if (urls.isEmpty()) return Probe.Failed("Enter an address like 192.168.0.106")
        if (!onLocalNetwork(context)) return Probe.Failed("Connect to the same Wi-Fi as the computer first")
        return withContext(Dispatchers.IO) {
            val tries = urls.map { probeUrl(it) }
            // The first that worked; otherwise why the first (the setup's port) failed.
            tries.firstOrNull { it is Probe.Found } ?: tries.first()
        }
    }

    /** Every ActivityWatch this phone can read on its Wi-Fi, on the setup's port or ActivityWatch's own. */
    suspend fun search(context: Context): List<Probe.Found> {
        val local = DeviceSetup.phoneAddress(context) ?: return emptyList()
        val permits = Semaphore(SEARCH_PARALLEL)
        return withContext(Dispatchers.IO) {
            neighbours(local.ip, local.prefixLength).map { host ->
                async {
                    permits.withPermit {
                        listOf(DeviceSetup.PORT, AwClient.DEFAULT_PORT).firstNotNullOfOrNull { port ->
                            if (AwClient.isOpen(host, port, SEARCH_TIMEOUT_MS)) probeUrl("http://$host:$port") as? Probe.Found else null
                        }
                    }
                }
            }.awaitAll().filterNotNull().distinctBy { it.info.deviceId }
        }
    }

    /** The other addresses of this phone's network; never more than the 254 of a /24. */
    internal fun neighbours(ip: String, prefixLength: Int): List<String> {
        val parts = ip.split('.').mapNotNull { it.toIntOrNull() }
        if (parts.size != 4) return emptyList()
        val own = parts.fold(0L) { acc, p -> acc shl 8 or p.toLong() }
        val prefix = prefixLength.coerceIn(24, 30)
        val size = 1L shl (32 - prefix)
        val network = own and (size - 1).inv() and 0xFFFFFFFFL
        return (1L until size - 1).map { network + it }.filter { it != own }.map { a ->
            "${a shr 24 and 255}.${a shr 16 and 255}.${a shr 8 and 255}.${a and 255}"
        }
    }

    private fun probeUrl(baseUrl: String): Probe = try {
        val info = AwClient.info(baseUrl)
        val buckets = AwClient.buckets(baseUrl).filter { it.hostname.equals(info.hostname, ignoreCase = true) }
        Probe.Found(baseUrl, info, buckets.any { it.type == AwClient.WINDOW_TYPE }, buckets.any { it.type == AwClient.AFK_TYPE })
    } catch (e: IOException) {
        Probe.Failed(e.message ?: "Couldn't reach it")
    }

    /** Reads every device not read in the last few minutes. Off the local network nothing is tried. */
    suspend fun syncAll(context: Context) {
        if (!onLocalNetwork(context)) return
        val now = System.currentTimeMillis()
        for (device in context.app.repository.devices()) {
            if (device.lastSyncAt != null && now - device.lastSyncAt < FRESH_MS) continue
            sync(context, device.id)
        }
    }

    /** Reads one device now; returns why it failed, or null. */
    suspend fun sync(context: Context, deviceId: Long): String? = mutex.withLock {
        val repository = context.app.repository
        val device = repository.device(deviceId) ?: return@withLock null
        if (!onLocalNetwork(context)) return@withLock "Not on Wi-Fi"
        try {
            withContext(Dispatchers.IO) { read(repository, device) }
            null
        } catch (e: IOException) {
            val message = e.message ?: "Couldn't read it"
            repository.markDeviceFailed(device.id, message)
            message
        }
    }

    private suspend fun read(repository: Repository, device: DeviceEntity) {
        val now = System.currentTimeMillis()
        val info = AwClient.info(device.baseUrl)
        if (info.deviceId != device.awDeviceId) throw AwException("A different ActivityWatch answers there now (${info.hostname})")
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
