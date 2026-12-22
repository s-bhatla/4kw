package com.sbhatla.fourkw.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sbhatla.fourkw.update.Release
import com.sbhatla.fourkw.update.UpdateException
import com.sbhatla.fourkw.update.Updater
import kotlinx.coroutines.launch
import java.io.IOException

private sealed interface Phase {
    data object Idle : Phase
    data object Checking : Phase
    data object UpToDate : Phase
    data object NoReleases : Phase
    data class Available(val release: Release) : Phase
    data class NeedsPermission(val release: Release) : Phase
    data class Downloading(val release: Release, val progress: Float) : Phase
    /** Handed to Android; waiting for the owner to confirm. */
    data object Installing : Phase
    /** [release] is what to retry installing; null retries the check. */
    data class Failed(val message: String, val release: Release?) : Phase
}

/** Body of Settings > Updates: checks GitHub Releases and installs a newer build over this one. */
@Composable
fun UpdateSection() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val installed = remember { Updater.installedVersion(context) }
    var phase by remember { mutableStateOf<Phase>(Phase.Idle) }
    val installFailure by Updater.installFailure.collectAsStateWithLifecycle()

    LaunchedEffect(installFailure) {
        installFailure?.let { message ->
            phase = Phase.Failed(message, null)
            Updater.clearInstallFailure()
        }
    }

    fun check() {
        phase = Phase.Checking
        scope.launch {
            phase = try {
                val release = Updater.latest()
                when {
                    release == null -> Phase.NoReleases
                    !Updater.isNewer(release.tag, installed) -> Phase.UpToDate
                    release.apk == null -> Phase.Failed(
                        "Release ${release.version} has no APK attached. Attach one on GitHub, then check again.",
                        null,
                    )
                    else -> Phase.Available(release)
                }
            } catch (e: IOException) {
                Phase.Failed(e.readable("Can't reach GitHub. Check the connection and try again."), null)
            }
        }
    }

    fun install(release: Release) {
        if (!Updater.canInstall(context)) {
            phase = Phase.NeedsPermission(release)
            return
        }
        phase = Phase.Downloading(release, 0f)
        scope.launch {
            phase = try {
                val file = Updater.download(context, release) { phase = Phase.Downloading(release, it) }
                Updater.install(context, file)
                Phase.Installing
            } catch (e: IOException) {
                Phase.Failed(e.readable("The download stopped. Check the connection and try again."), release)
            }
        }
    }

    // Back from the "Install unknown apps" screen: carry on if the owner allowed it.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        (phase as? Phase.NeedsPermission)?.let { if (Updater.canInstall(context)) install(it.release) }
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Installed", style = MaterialTheme.typography.bodyMedium, color = Ink.Text2)
            Text(installed, style = Mono.Small, color = Ink.Text)
        }

        when (val p = phase) {
            Phase.Idle -> CheckButton(::check)
            Phase.Checking -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CircularProgressIndicator(Modifier.size(16.dp), color = Ink.Text2, strokeWidth = 2.dp)
                Note("Checking GitHub…")
            }
            Phase.UpToDate -> {
                Note("You have the latest version.")
                CheckButton(::check)
            }
            Phase.NoReleases -> {
                Note("No releases are published yet.")
                CheckButton(::check)
            }
            is Phase.Available -> {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Available", style = MaterialTheme.typography.bodyMedium, color = Ink.Text)
                    Text(p.release.version, style = Mono.Small, color = Ink.Text)
                }
                if (p.release.notes.isNotEmpty()) {
                    Text(
                        plainText(p.release.notes),
                        style = MaterialTheme.typography.bodySmall,
                        color = Ink.Text2,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                OutlinedButton(onClick = { install(p.release) }) { Text("Download and install ${p.release.version}") }
            }
            is Phase.NeedsPermission -> {
                Note("Android needs your permission before 4kw can install updates.")
                OutlinedButton(onClick = { context.startActivity(Updater.unknownSourcesSettings(context)) }) {
                    Text("Allow installs from 4kw")
                }
            }
            is Phase.Downloading -> {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Downloading", style = MaterialTheme.typography.bodyMedium, color = Ink.Text2)
                    Text(p.release.version, style = Mono.Small, color = Ink.Text2)
                    Text("${(p.progress * 100).toInt()}%", style = Mono.Small, color = Ink.Text)
                }
                LinearProgressIndicator(
                    progress = { p.progress },
                    modifier = Modifier.fillMaxWidth(),
                    color = Ink.Text,
                    trackColor = Ink.Surface3,
                )
            }
            Phase.Installing -> Note("Confirm the install when Android asks.")
            is Phase.Failed -> {
                Text(p.message, style = MaterialTheme.typography.bodyMedium, color = Ink.Red)
                OutlinedButton(onClick = { if (p.release != null) install(p.release) else check() }) { Text("Try again") }
            }
        }
    }
}

@Composable
private fun CheckButton(onClick: () -> Unit) {
    OutlinedButton(onClick = onClick) { Text("Check for updates") }
}

@Composable
private fun Note(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = Ink.Text2)
}

/** Release notes are Markdown; shown as text, emphasis and code marks go and list dashes become bullets. */
private fun plainText(markdown: String): String =
    markdown.replace("**", "").replace("`", "").lines()
        .joinToString("\n") { it.replaceFirst(Regex("^\\s*[-*] "), "• ") }

/** [UpdateException]s are already written for the owner; anything else gets [fallback]. */
private fun IOException.readable(fallback: String): String = if (this is UpdateException) message.orEmpty() else fallback
