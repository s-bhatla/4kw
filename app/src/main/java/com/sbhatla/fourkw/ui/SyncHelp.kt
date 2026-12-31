package com.sbhatla.fourkw.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sbhatla.fourkw.devices.AwClient
import com.sbhatla.fourkw.devices.DeviceSetup
import com.sbhatla.fourkw.domain.Device
import com.sbhatla.fourkw.domain.DeviceIcon
import com.sbhatla.fourkw.domain.SyncProblem
import com.sbhatla.fourkw.util.Format
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** One step towards reading the computer; [setup] shows the computer's command under it, [tailscale] this phone's Tailscale. */
private class HelpStep(val text: String, val setup: Boolean = false, val tailscale: Boolean = false)

/** The setup command to offer for a lane icon, when the icon says which system the computer runs. */
private fun osOf(icon: DeviceIcon): DeviceSetup.Os? = when (icon) {
    DeviceIcon.WINDOWS -> DeviceSetup.Os.WINDOWS
    DeviceIcon.MAC -> DeviceSetup.Os.MAC
    DeviceIcon.LINUX -> DeviceSetup.Os.LINUX
    else -> null
}

/**
 * What to do about [problem], most likely cause first. [name] is the computer ("Laptop", or "the computer"
 * while adding one), [existing] when it already has a lane. A computer still read at a Wi-Fi address
 * ([tailnet] false) is moved to Tailscale, whatever went wrong, since that is what keeps it readable from
 * network to network. [installed]: Tailscale is on this phone.
 */
private fun stepsFor(problem: SyncProblem?, name: String, address: String?, tailnet: Boolean, installed: Boolean, existing: Boolean): List<HelpStep> {
    // While adding, there's no Try again here: the address is checked again in the flow behind the sheet.
    val again = if (existing) "Try again" else "Check again"
    val retry = HelpStep("Then tap $again.")
    val serveAgain = "Run this on $name again; it's safe to repeat:"
    val port = address?.substringAfterLast(':', "")?.toIntOrNull() ?: DeviceSetup.PORT
    val awRunning = HelpStep("Check ActivityWatch is running on $name: its icon is in the system tray or menu bar, and http://localhost:5600 opens in a browser there.")
    val readd = HelpStep("Tap Add a computer in Settings › Devices and type that address when asked. $name keeps its lane and everything read from it.")
    if (!tailnet) {
        return listOf(
            HelpStep(
                "$name is still read at its Wi-Fi address, and Wi-Fi addresses change from network to network. Move it to Tailscale, " +
                    "where its address never changes. First, on this phone: install Tailscale and sign in. 4kw switches it on only while it reads.",
                tailscale = true,
            ),
            HelpStep("Then run this on $name. It shares ActivityWatch over Tailscale and prints $name's Tailscale address:", setup = true),
            readd,
        )
    }
    return when (problem) {
        SyncProblem.TAILSCALE_OFF -> listOf(
            if (installed) {
                HelpStep(
                    "4kw switches Tailscale on only while it reads $name, and this time Tailscale didn't connect. Open it, check you're signed in, " +
                        "and connect it once by hand, so Android lets it connect on its own after that.",
                    tailscale = true,
                )
            } else {
                HelpStep("Install Tailscale on this phone and sign in with the account $name uses. 4kw switches it on only while it reads $name.", tailscale = true)
            },
            HelpStep("In Android Settings › Apps › Tailscale › Battery, choose Unrestricted, so it can start while 4kw reads in the background."),
            retry,
        )
        SyncProblem.OTHER_VPN -> listOf(
            HelpStep("Another VPN app is on, and Android runs only one VPN at a time. 4kw won't switch it off for you, so it left Tailscale off."),
            HelpStep("Turn that VPN off when you want $name read, then tap $again." + if (existing) " 4kw also tries again on its own every hour." else ""),
        )
        SyncProblem.NO_ANSWER -> listOf(
            HelpStep("Wake $name, and check Tailscale is on there and signed in to the same account as this phone. In the Tailscale app on this phone, $name shows as connected."),
            awRunning,
            HelpStep("Both running and still no answer? Tailscale on $name may have stopped sharing ActivityWatch, which looks just like this on Windows. $serveAgain", setup = true),
            retry,
        )
        SyncProblem.REFUSED -> listOf(
            HelpStep("$name is on Tailscale, but nothing answers on port $port, so Tailscale isn't sharing ActivityWatch. $serveAgain", setup = true),
            awRunning,
            retry,
        )
        SyncProblem.NO_ROUTE -> listOf(
            HelpStep("Open Tailscale on this phone and check $name is listed there as one of your devices, signed in to the same account.", tailscale = true),
            retry,
        )
        SyncProblem.OTHER_COMPUTER -> listOf(
            HelpStep("${address ?: "That address"} belongs to another computer now. Run this on $name to see its Tailscale address:", setup = true),
            readd,
        )
        SyncProblem.NOT_ACTIVITYWATCH -> listOf(
            HelpStep("Something other than ActivityWatch answers on port $port of $name. $serveAgain", setup = true),
            retry,
        )
        SyncProblem.API_KEY -> listOf(
            HelpStep("ActivityWatch on $name is set to ask for an API key, and 4kw can't send one yet. Remove the key from ActivityWatch's server settings on $name and restart ActivityWatch."),
            retry,
        )
        SyncProblem.HOST_REFUSED -> listOf(
            HelpStep("ActivityWatch on $name refused the request. $serveAgain", setup = true),
            retry,
        )
        SyncProblem.SERVER_ERROR -> listOf(
            HelpStep("ActivityWatch on $name reported an error. Restart it: quit it from the system tray or menu bar and open it again."),
            HelpStep("Then tap $again. If it keeps happening, update ActivityWatch on $name to the latest version."),
        )
        SyncProblem.UNREADABLE_TIME -> listOf(
            HelpStep("ActivityWatch on $name sent times 4kw can't read. Update ActivityWatch on $name to the latest version, then tap $again."),
        )
        SyncProblem.BAD_ADDRESS -> listOfNotNull(
            HelpStep("Use the address the command printed: four numbers starting with 100, like 100.101.102.103. It's also under the computer's name in the Tailscale app on this phone."),
            readd.takeIf { existing },
        )
        SyncProblem.NOT_TAILNET -> listOf(
            HelpStep(
                "4kw reads computers through Tailscale, so it needs the computer's Tailscale address, which starts with 100. The command on the computer prints it, " +
                    "and it's under the computer's name in the Tailscale app on this phone.",
            ),
            HelpStep("Not set up yet? Run this on the computer:", setup = true),
        )
        null -> listOf(
            HelpStep("Check Tailscale is signed in to the same account on this phone and on $name, and running on $name.", tailscale = true),
            awRunning,
            HelpStep(serveAgain, setup = true),
            retry,
        )
    }
}

/** Tailscale on this phone: its tailnet [address] while it's on, and whether it's [installed] at all. */
internal data class PhoneTailscaleState(val address: String?, val installed: Boolean) {
    /** For the "This phone" fact. */
    val summary: String
        get() = when {
            address != null -> "$address · Tailscale on"
            installed -> "Tailscale off · on while reading"
            else -> "Tailscale not installed"
        }
}

private fun phoneTailscale(context: Context) = PhoneTailscaleState(
    DeviceSetup.phoneTailnetAddress(context),
    context.packageManager.getLaunchIntentForPackage(DeviceSetup.TAILSCALE_PACKAGE) != null,
)

/** This phone's Tailscale, rechecked every two seconds, so installing it or turning it on shows up without leaving the screen. */
@Composable
internal fun rememberPhoneTailscale(): PhoneTailscaleState {
    val context = LocalContext.current
    var state by remember { mutableStateOf(phoneTailscale(context)) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(2_000)
            state = withContext(Dispatchers.IO) { phoneTailscale(context) }
        }
    }
    return state
}

/**
 * This phone's side of Tailscale: its tailnet address while it's on; while it's off, the way into Tailscale
 * (to sign in once); when it isn't installed, the way to get it. [explain] says which, for where nothing
 * else on screen does.
 */
@Composable
internal fun PhoneTailscale(state: PhoneTailscaleState, explain: Boolean = true) {
    val context = LocalContext.current
    if (state.address != null) {
        if (explain) Fact("This phone", state.summary)
        return
    }
    if (explain) {
        if (state.installed) {
            Text(
                "Tailscale is off. 4kw switches it on only while it reads your computers, then off again. Sign in to Tailscale once if you haven't.",
                style = MaterialTheme.typography.bodyMedium,
                color = Ink.Text2,
            )
        } else {
            Text("Tailscale isn't installed on this phone.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        }
    }
    OutlinedButton(onClick = {
        val open = context.packageManager.getLaunchIntentForPackage(DeviceSetup.TAILSCALE_PACKAGE)
        if (open != null) {
            context.startActivity(open)
        } else {
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${DeviceSetup.TAILSCALE_PACKAGE}")))
            } catch (e: ActivityNotFoundException) {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=${DeviceSetup.TAILSCALE_PACKAGE}")))
            }
        }
    }) { Text(if (state.installed) "Open Tailscale" else "Get Tailscale") }
}

/**
 * Why a computer can't be read and how to put it right: what 4kw knows (the computer's address, this phone's
 * Tailscale, the last read), then numbered steps, most likely cause first, with the computer's setup command
 * and this phone's Tailscale where they help. With a [device], ends in Try again, and says so once a read works.
 * Without one, [checked] is the address that was tried.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SyncHelpSheet(
    title: String,
    message: String?,
    problem: SyncProblem?,
    computerName: String,
    device: Device?,
    os: DeviceSetup.Os?,
    checked: String? = null,
    busy: Boolean = false,
    onRetry: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val address = device?.baseUrl?.removePrefix("http://") ?: checked
    val tailnet = device == null || DeviceSetup.isTailnet(AwClient.host(device.baseUrl))
    val phone = rememberPhoneTailscale()
    val existing = device != null
    val steps = remember(problem, computerName, address, tailnet, phone.installed, existing) {
        stepsFor(problem, computerName, address, tailnet, phone.installed, existing)
    }
    val fixed = device != null && device.lastError == null && !busy
    var setupOs by remember { mutableStateOf(os ?: DeviceSetup.Os.WINDOWS) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Ink.Surface2) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Ink.Text)
            when {
                fixed -> Text(
                    "Read again just now${device?.lastSyncAt?.let { " (${Format.dayTime(it)})" } ?: ""}. Its lane is up to date.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Ink.Text2,
                )
                message != null -> Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            }

            // What 4kw knows: where the computer is read, whether this phone can reach the tailnet, and when it last worked.
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (address != null) Fact("Computer", if (tailnet) address else "$address · Wi-Fi")
                Fact("This phone", phone.summary)
                if (device != null) Fact("Last synced", device.lastSyncAt?.let { Format.dayTime(it) } ?: "Never")
            }

            if (!fixed) {
                HorizontalDivider(color = Ink.Hairline)
                Text("What to do", style = MaterialTheme.typography.labelLarge, color = Ink.Text2)
                steps.forEachIndexed { i, step ->
                    Row {
                        Text("${i + 1}", Modifier.width(24.dp).padding(top = 2.dp), style = Mono.Small, color = Ink.Text3)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(step.text, style = MaterialTheme.typography.bodyMedium, color = Ink.Text)
                            if (step.tailscale) PhoneTailscale(phone, explain = false)
                            if (step.setup) {
                                if (os == null) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        DeviceSetup.Os.entries.forEach { option ->
                                            InkChip(selected = setupOs == option, onClick = { setupOs = option }, label = { Text(option.label) })
                                        }
                                    }
                                }
                                Text("${setupOs.install} ${setupOs.where}", style = MaterialTheme.typography.bodySmall, color = Ink.Text2)
                                SetupScript(setupOs)
                            }
                        }
                    }
                }
            }

            if (onRetry != null) {
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (busy) "Reading $computerName…" else "",
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall,
                        color = Ink.Text2,
                    )
                    if (fixed) {
                        Button(onClick = onDismiss) { Text("Done") }
                    } else {
                        Button(onClick = onRetry, enabled = !busy) { Text("Try again") }
                    }
                }
            }
        }
    }
}

@Composable
internal fun Fact(label: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(112.dp), style = MaterialTheme.typography.labelSmall, color = Ink.Text3)
        Text(value, style = Mono.Small, color = Ink.Text)
    }
}

/** The help sheet for one of the owner's computers, kept up to date while a retry runs. */
@Composable
fun DeviceHelpSheet(viewModel: MainViewModel, deviceId: Long, onDismiss: () -> Unit) {
    val devices by viewModel.devices.collectAsStateWithLifecycle()
    val syncing by viewModel.syncing.collectAsStateWithLifecycle()
    val device = devices.firstOrNull { it.id == deviceId } ?: return
    SyncHelpSheet(
        title = if (device.lastError == null) "${device.name} is syncing again" else "${device.name} isn't syncing",
        message = device.lastError,
        problem = device.problem,
        computerName = device.name,
        device = device,
        os = osOf(device.icon),
        busy = device.id in syncing,
        onRetry = { viewModel.syncDevice(device.id) },
        onDismiss = onDismiss,
    )
}
