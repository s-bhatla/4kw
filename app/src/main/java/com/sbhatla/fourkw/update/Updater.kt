package com.sbhatla.fourkw.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** A published GitHub release. [apk] is null when no `.apk` asset is attached. */
data class Release(
    val tag: String,
    val name: String,
    val notes: String,
    val pageUrl: String,
    val apk: Asset?,
) {
    /** The tag without its `v` prefix, as shown to the owner. */
    val version: String get() = tag.removePrefix("v").removePrefix("V")
}

data class Asset(val name: String, val url: String, val size: Long)

/** A failure whose message is already fit to show the owner. */
class UpdateException(message: String) : IOException(message)

/** Checks GitHub Releases of [REPO] for a newer build and installs it over this one. */
object Updater {
    const val REPO = "s-bhatla/4kw"
    private const val LATEST_URL = "https://api.github.com/repos/$REPO/releases/latest"
    private const val TIMEOUT_MS = 15_000

    private val _installFailure = MutableStateFlow<String?>(null)

    /** Why the last install session failed, set by [InstallReceiver]; null when nothing to report. */
    val installFailure: StateFlow<String?> = _installFailure.asStateFlow()

    fun installedVersion(context: Context): String {
        val pm = context.packageManager
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(context.packageName, 0)
        }
        return info.versionName.orEmpty()
    }

    /**
     * The latest published release, or null when the repo has none yet (GitHub answers 404).
     * Throws [IOException] on network failure; [UpdateException] carries a readable reason.
     */
    suspend fun latest(): Release? = withContext(Dispatchers.IO) {
        val conn = connect(LATEST_URL).apply { setRequestProperty("Accept", "application/vnd.github+json") }
        try {
            when (val code = conn.responseCode) {
                HttpURLConnection.HTTP_NOT_FOUND -> null
                in 200..299 -> {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    try {
                        parseRelease(body)
                    } catch (e: JSONException) {
                        throw UpdateException("GitHub sent a release this app can't read. Try again later.")
                    }
                }
                403, 429 -> throw UpdateException("GitHub's rate limit was reached. Try again in an hour.")
                else -> throw UpdateException("GitHub answered HTTP $code. Try again later.")
            }
        } finally {
            conn.disconnect()
        }
    }

    /** Parses one item of GitHub's releases API; the APK is the first asset whose name ends in `.apk`. */
    internal fun parseRelease(json: String): Release {
        val o = JSONObject(json)
        val tag = o.getString("tag_name")
        val assets = o.optJSONArray("assets")
        val apk = assets?.let { list ->
            (0 until list.length())
                .map { list.getJSONObject(it) }
                .firstOrNull { it.getString("name").endsWith(".apk", ignoreCase = true) }
                ?.let { Asset(it.getString("name"), it.getString("browser_download_url"), it.getLong("size")) }
        }
        return Release(
            tag = tag,
            name = o.text("name").ifBlank { tag },
            notes = o.text("body").trim(),
            pageUrl = o.text("html_url"),
            apk = apk,
        )
    }

    /** GitHub sends null for an empty name or body; org.json would render that as "null". */
    private fun JSONObject.text(key: String) = if (isNull(key)) "" else getString(key)

    /** True only when [tag] is strictly greater than [installed]. */
    fun isNewer(tag: String, installed: String): Boolean = compareVersions(tag, installed) > 0

    /**
     * Compares dotted versions segment by segment as numbers, ignoring a leading `v`.
     * Missing segments count as 0, so `1.2` equals `1.2.0`; a segment's non-digit tail (`0-rc1`) is ignored.
     */
    fun compareVersions(a: String, b: String): Int {
        val x = segments(a)
        val y = segments(b)
        for (i in 0 until maxOf(x.size, y.size)) {
            val c = x.getOrElse(i) { 0 }.compareTo(y.getOrElse(i) { 0 })
            if (c != 0) return c
        }
        return 0
    }

    private fun segments(version: String): List<Long> =
        version.trim().removePrefix("v").removePrefix("V").split('.')
            .map { it.takeWhile(Char::isDigit).toLongOrNull() ?: 0L }

    /**
     * Downloads the release's APK into `cacheDir/updates/`, replacing anything left there.
     * GitHub redirects the asset URL to its download host over https, which [HttpURLConnection] follows.
     * [onProgress] gets 0..1 on the IO thread, once per whole percent.
     */
    suspend fun download(context: Context, release: Release, onProgress: (Float) -> Unit): File =
        withContext(Dispatchers.IO) {
            val asset = checkNotNull(release.apk) { "Release ${release.tag} has no APK" }
            val dir = File(context.cacheDir, "updates")
            dir.listFiles()?.forEach { it.deleteRecursively() }
            dir.mkdirs()
            val file = File(dir, "4kw-${release.version}.apk")
            val conn = connect(asset.url)
            try {
                val code = conn.responseCode
                if (code !in 200..299) throw UpdateException("The download failed with HTTP $code. Try again.")
                val total = conn.contentLengthLong.takeIf { it > 0 } ?: asset.size
                var written = 0L
                var percent = -1
                conn.inputStream.use { input ->
                    file.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            ensureActive()
                            val n = input.read(buffer)
                            if (n < 0) break
                            output.write(buffer, 0, n)
                            written += n
                            val now = (written * 100 / total).toInt()
                            if (now != percent) {
                                percent = now
                                onProgress((written.toFloat() / total).coerceAtMost(1f))
                            }
                        }
                    }
                }
                if (written != total) throw UpdateException("The download was incomplete. Try again.")
                file
            } catch (e: Throwable) {
                file.delete()
                throw e
            } finally {
                conn.disconnect()
            }
        }

    /**
     * Hands [file] to Android as an update of this app. The outcome arrives at [InstallReceiver]:
     * usually a confirmation screen first, then either the app is replaced or [installFailure] is set.
     */
    suspend fun install(context: Context, file: File) = withContext(Dispatchers.IO) {
        _installFailure.value = null
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(file.length())
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            try {
                file.inputStream().use { input ->
                    session.openWrite("base.apk", 0, file.length()).use { output ->
                        input.copyTo(output)
                        session.fsync(output)
                    }
                }
                session.commit(statusReceiver(context).intentSender)
            } catch (e: Throwable) {
                session.abandon()
                throw e
            }
        }
    }

    /** The system fills in the status extras, so the PendingIntent must be mutable on S+. */
    private fun statusReceiver(context: Context): PendingIntent {
        val mutable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        return PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, InstallReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or mutable,
        )
    }

    fun canInstall(context: Context): Boolean = context.packageManager.canRequestPackageInstalls()

    /** Opens this app's "Install unknown apps" toggle. */
    fun unknownSourcesSettings(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))

    fun clearInstallFailure() {
        _installFailure.value = null
    }

    internal fun reportInstallFailure(status: Int, detail: String?) {
        _installFailure.value = when (status) {
            PackageInstaller.STATUS_FAILURE_ABORTED -> "Install cancelled."
            PackageInstaller.STATUS_FAILURE_BLOCKED -> "Android blocked the install."
            PackageInstaller.STATUS_FAILURE_CONFLICT ->
                "The update doesn't match the installed app. It may be signed with a different key."
            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> "This phone can't run the update."
            PackageInstaller.STATUS_FAILURE_INVALID -> "The downloaded file isn't a valid APK. Try again."
            PackageInstaller.STATUS_FAILURE_STORAGE -> "Not enough storage to install. Free some space and try again."
            else -> "Install failed: ${detail ?: "status $status"}."
        }
    }

    private fun connect(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = TIMEOUT_MS
        readTimeout = TIMEOUT_MS
        instanceFollowRedirects = true
        setRequestProperty("User-Agent", "4kw")
    }
}
