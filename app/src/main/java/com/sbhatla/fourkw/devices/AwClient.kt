package com.sbhatla.fourkw.devices

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import com.sbhatla.fourkw.domain.SyncProblem
import java.io.IOException
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.NoRouteToHostException
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.net.UnknownHostException
import java.time.Instant
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException
import kotlin.math.roundToLong

/** What `/api/0/info` says about an ActivityWatch installation. */
data class AwInfo(val hostname: String, val version: String, val deviceId: String)

data class AwBucket(val id: String, val type: String, val hostname: String)

/** One event; [app] and [title] are set for window events and [status] ("afk" or "not-afk") for AFK events. */
data class AwEvent(val id: Long, val start: Long, val end: Long, val app: String?, val status: String?, val title: String? = null)

/** A failure worth showing as it is, with the kind of problem it is so 4kw can say what to do about it. */
class AwException(message: String, val problem: SyncProblem) : IOException(message)

/**
 * The one place that knows ActivityWatch's REST API (`/api/0/…`), which is documented as still changing.
 * Only reads; blocking, so callers run it on an IO dispatcher.
 */
object AwClient {
    const val WINDOW_TYPE = "currentwindow"
    const val AFK_TYPE = "afkstatus"

    /**
     * Where to look for "100.101.102.103", "100.101.102.103:5601" or "http://host:5601/", as http://host:port.
     * Without a port, the one the setup's Tailscale Serve opens. Null when it isn't an address.
     */
    fun baseUrl(address: String): String? {
        val bare = address.trim().removePrefix("http://").trimEnd('/')
        if (bare.isEmpty() || bare.any { it.isWhitespace() || it == '/' } || bare.contains("://")) return null
        val host = bare.substringBefore(':')
        if (host.isEmpty()) return null
        if (':' !in bare) return "http://$host:${DeviceSetup.PORT}"
        val port = bare.substringAfter(':').toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
        return "http://$host:$port"
    }

    /** The host of a base URL from [baseUrl]: "100.101.102.103" for http://100.101.102.103:5601. */
    fun host(baseUrl: String): String = baseUrl.removePrefix("http://").substringBefore(':')

    /**
     * Waits, up to [timeoutMs], until something accepts connections at [baseUrl]; returns either way, and the
     * read that follows says what went wrong. Used just after Tailscale comes up, while the tunnel forms.
     */
    fun awaitReachable(baseUrl: String, timeoutMs: Int) {
        val host = host(baseUrl)
        val port = baseUrl.substringAfterLast(':').toIntOrNull() ?: return
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            try {
                Socket().use { it.connect(InetSocketAddress(host, port), REACH_ATTEMPT_MS) }
                return
            } catch (e: IOException) {
                Thread.sleep(REACH_PAUSE_MS)
            }
        }
    }

    fun info(baseUrl: String): AwInfo = readable { parseInfo(get("$baseUrl/api/0/info")) }

    fun buckets(baseUrl: String): List<AwBucket> = readable { parseBuckets(get("$baseUrl/api/0/buckets/")) }

    /** Events of [bucketId] overlapping [from, to). Servers may clip events at the edges of the range. */
    fun events(baseUrl: String, bucketId: String, from: Long, to: Long): List<AwEvent> {
        val id = URLEncoder.encode(bucketId, "UTF-8").replace("+", "%20")
        val start = URLEncoder.encode(Instant.ofEpochMilli(from).toString(), "UTF-8")
        val end = URLEncoder.encode(Instant.ofEpochMilli(to).toString(), "UTF-8")
        return readable { parseEvents(get("$baseUrl/api/0/buckets/$id/events?start=$start&end=$end&limit=-1")) }
    }

    /** Something answered, but not the way ActivityWatch does. */
    private fun <T> readable(block: () -> T): T = try {
        block()
    } catch (e: JSONException) {
        throw AwException("That doesn't look like ActivityWatch", SyncProblem.NOT_ACTIVITYWATCH)
    } catch (e: DateTimeParseException) {
        throw AwException("ActivityWatch sent a time 4kw can't read", SyncProblem.UNREADABLE_TIME)
    }

    fun parseInfo(json: String): AwInfo {
        val o = JSONObject(json)
        return AwInfo(o.getString("hostname"), o.optString("version"), o.getString("device_id"))
    }

    fun parseBuckets(json: String): List<AwBucket> {
        val o = JSONObject(json)
        return o.keys().asSequence().map { key ->
            val b = o.getJSONObject(key)
            AwBucket(b.optString("id", key), b.optString("type"), b.optString("hostname"))
        }.toList()
    }

    fun parseEvents(json: String): List<AwEvent> {
        val list = JSONArray(json)
        return (0 until list.length()).mapNotNull { i ->
            val e = list.getJSONObject(i)
            if (e.isNull("id")) return@mapNotNull null
            val start = OffsetDateTime.parse(e.getString("timestamp")).toInstant().toEpochMilli()
            val duration = (e.optDouble("duration", 0.0) * 1000).roundToLong().coerceAtLeast(0)
            val data = e.optJSONObject("data")
            AwEvent(
                id = e.getLong("id"),
                start = start,
                end = start + duration,
                app = data?.optString("app")?.takeIf { it.isNotEmpty() },
                status = data?.optString("status")?.takeIf { it.isNotEmpty() },
                title = data?.optString("title")?.takeIf { it.isNotEmpty() },
            )
        }
    }

    private fun get(url: String): String {
        val port = try {
            URL(url).port
        } catch (e: IOException) {
            throw AwException("Not a usable address", SyncProblem.BAD_ADDRESS)
        }
        val connection = try {
            (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("Accept", "application/json")
                // ActivityWatch serves a loopback-bound server only to Host "localhost", which blocks DNS rebinding
                // from web pages. Saying so lets it be reached through a port forward on the computer, so it never
                // has to listen on the network itself; servers that do listen accept this Host too.
                setRequestProperty("Host", "localhost")
            }
        } catch (e: IOException) {
            throw AwException("Not a usable address", SyncProblem.BAD_ADDRESS)
        }
        try {
            val code = try {
                connection.responseCode
            } catch (e: SocketTimeoutException) {
                throw AwException("No answer on port $port", SyncProblem.NO_ANSWER)
            } catch (e: ConnectException) {
                throw AwException("Something is at that address, but nothing answers on port $port", SyncProblem.REFUSED)
            } catch (e: NoRouteToHostException) {
                throw AwException("Can't reach that address from this network", SyncProblem.NO_ROUTE)
            } catch (e: UnknownHostException) {
                throw AwException("Can't find ${URL(url).host}; use its 100.x Tailscale address instead", SyncProblem.BAD_ADDRESS)
            }
            when (code) {
                HttpURLConnection.HTTP_OK -> return connection.inputStream.bufferedReader().use { it.readText() }
                HttpURLConnection.HTTP_UNAUTHORIZED -> throw AwException("This ActivityWatch asks for an API key; 4kw doesn't send one yet", SyncProblem.API_KEY)
                HttpURLConnection.HTTP_BAD_REQUEST -> throw AwException("ActivityWatch refused the request (HTTP 400)", SyncProblem.HOST_REFUSED)
                else -> throw AwException("ActivityWatch answered HTTP $code", SyncProblem.SERVER_ERROR)
            }
        } finally {
            connection.disconnect()
        }
    }

    private const val CONNECT_TIMEOUT_MS = 4_000
    private const val READ_TIMEOUT_MS = 30_000
    private const val REACH_ATTEMPT_MS = 2_000
    private const val REACH_PAUSE_MS = 500L
}
