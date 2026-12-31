package com.sbhatla.fourkw.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sbhatla.fourkw.devices.AwClient
import com.sbhatla.fourkw.devices.DeviceSetup
import com.sbhatla.fourkw.devices.DeviceSync
import com.sbhatla.fourkw.devices.Probe
import com.sbhatla.fourkw.domain.Device
import com.sbhatla.fourkw.domain.DeviceIcon
import com.sbhatla.fourkw.util.Format

/** Settings › Devices: computers running ActivityWatch, each shown as its own lane beside the phone's. */
@Composable
fun DevicesSection(viewModel: MainViewModel) {
    val devices by viewModel.devices.collectAsStateWithLifecycle()
    val syncing by viewModel.syncing.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var adding by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<Device?>(null) }
    var helping by remember { mutableStateOf<Long?>(null) }

    Text(
        "Computers running ActivityWatch, read through Tailscale from wherever you are; 4kw switches Tailscale on only while it reads them. " +
            "Each gets a lane beside Phone showing when you were at it; your day itself doesn't change. " +
            "Read every hour, when you open 4kw, and when you tap its icon above the lane.",
        style = MaterialTheme.typography.bodySmall,
        color = Ink.Text2,
    )
    if (devices.isNotEmpty()) {
        Column(Modifier.padding(top = 4.dp)) {
            devices.forEach { device ->
                HorizontalDivider(color = Ink.Hairline)
                DeviceRow(
                    device,
                    busy = device.id in syncing,
                    onSync = {
                        viewModel.syncDevice(device.id) { error ->
                            Toast.makeText(context, error?.let { "${device.name}: $it" } ?: "${device.name} synced", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onDelete = { removing = device },
                    onHelp = { helping = device.id },
                )
            }
            HorizontalDivider(color = Ink.Hairline)
        }
    }
    // Full, a computer still read at a Wi-Fi address can still be moved to Tailscale through the same flow.
    val full = devices.size >= DeviceSync.MAX_DEVICES
    if (!full || devices.any { !DeviceSetup.isTailnet(AwClient.host(it.baseUrl)) }) {
        OutlinedButton(onClick = { adding = true }, modifier = Modifier.padding(top = 4.dp)) { Text("Add a computer") }
    }
    if (full) {
        Text("Up to ${DeviceSync.MAX_DEVICES} computers, so the lanes stay readable.", style = MaterialTheme.typography.bodySmall, color = Ink.Text2)
    }

    if (adding) AddDeviceSheet(viewModel, onDismiss = { adding = false })
    helping?.let { id -> DeviceHelpSheet(viewModel, id, onDismiss = { helping = null }) }
    removing?.let { device ->
        AlertDialog(
            onDismissRequest = { removing = null },
            containerColor = Ink.Surface2,
            title = { Text("Remove ${device.name}?") },
            text = { Text("Its lane and everything read from it go. ActivityWatch on the computer keeps its own data.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteDevice(device.id)
                    removing = null
                }) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun DeviceRow(device: Device, busy: Boolean, onSync: () -> Unit, onDelete: () -> Unit, onHelp: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(16.dp), contentAlignment = Alignment.Center) { DeviceGlyph(device.icon, Ink.Text2, size = 16.dp) }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(device.name, style = MaterialTheme.typography.bodyLarge, color = Ink.Text)
            val status = when {
                busy -> "Syncing…"
                device.lastError != null -> device.lastError
                device.lastSyncAt != null -> "Synced ${Format.dayTime(device.lastSyncAt)}"
                else -> "Not synced yet"
            }
            Text(status, style = MaterialTheme.typography.bodySmall, color = if (device.lastError != null && !busy) Ink.Red else Ink.Text2)
            Text(device.baseUrl.removePrefix("http://"), style = Mono.Small, color = Ink.Text3)
        }
        if (device.lastError != null && !busy) {
            IconButton(onClick = onHelp) { Icon(Icons.Filled.Info, "What to do about ${device.name}", tint = Ink.Text) }
        }
        IconButton(onClick = onSync, enabled = !busy) { Icon(Icons.Filled.Refresh, "Sync ${device.name} now", tint = Ink.Text2) }
        IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, "Remove ${device.name}", tint = Ink.Text2) }
    }
}


private enum class AddStep { SYSTEM, SETUP, CONNECT, NAME }

/** Which computer, Tailscale and the one command on it, its Tailscale address, then a name and icon for its lane. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddDeviceSheet(viewModel: MainViewModel, onDismiss: () -> Unit) {
    var step by remember { mutableStateOf(AddStep.SYSTEM) }
    var os by remember { mutableStateOf(DeviceSetup.Os.WINDOWS) }
    var found by remember { mutableStateOf<Probe.Found?>(null) }
    val devices by viewModel.devices.collectAsStateWithLifecycle()

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Ink.Surface2) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                if (step != AddStep.SYSTEM) {
                    IconButton(onClick = { step = AddStep.entries[step.ordinal - 1] }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Ink.Text2)
                    }
                }
                Text(
                    when (step) {
                        AddStep.SYSTEM -> "Add a computer"
                        AddStep.SETUP -> "Set up the ${os.label} computer"
                        AddStep.CONNECT -> "Connect to it"
                        AddStep.NAME -> "Name its lane"
                    },
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                    color = Ink.Text,
                )
                Text("${step.ordinal + 1}/${AddStep.entries.size}", style = Mono.Small, color = Ink.Text3)
            }
            when (step) {
                AddStep.SYSTEM -> SystemStep(onPick = {
                    os = it
                    step = AddStep.SETUP
                })
                AddStep.SETUP -> SetupStep(os, onNext = { step = AddStep.CONNECT })
                AddStep.CONNECT -> ConnectStep(viewModel, os, onFound = {
                    found = it
                    step = AddStep.NAME
                })
                AddStep.NAME -> found?.let { f ->
                    NameStep(f, os, existing = devices.firstOrNull { it.awDeviceId == f.info.deviceId }, full = devices.size >= DeviceSync.MAX_DEVICES, onAdd = { name, icon ->
                        viewModel.addDevice(f, name, icon)
                        onDismiss()
                    })
                }
            }
        }
    }
}

@Composable
private fun SystemStep(onPick: (DeviceSetup.Os) -> Unit) {
    Text("Which kind of computer runs ActivityWatch?", style = MaterialTheme.typography.bodyMedium, color = Ink.Text2)
    Column {
        DeviceSetup.Os.entries.forEach { os ->
            HorizontalDivider(color = Ink.Hairline)
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Button) { onPick(os) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DeviceGlyph(os.icon, Ink.Text, size = 20.dp)
                Text(os.label, Modifier.weight(1f).padding(start = 14.dp), style = MaterialTheme.typography.bodyLarge, color = Ink.Text)
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = Ink.Text3)
            }
        }
        HorizontalDivider(color = Ink.Hairline)
    }
}

/**
 * Tailscale on both ends: this phone's state (with the way to turn it on), then what to install on the
 * computer and the one command that shares ActivityWatch over Tailscale.
 */
@Composable
private fun SetupStep(os: DeviceSetup.Os, onNext: () -> Unit) {
    Text(
        "4kw reads the computer through Tailscale, from anywhere and on any network, and only your own devices can. " +
            "ActivityWatch keeps working as before.",
        style = MaterialTheme.typography.bodySmall,
        color = Ink.Text2,
    )
    Text("On this phone", style = MaterialTheme.typography.labelLarge, color = Ink.Text2)
    PhoneTailscale(rememberPhoneTailscale())
    Text("On the computer", style = MaterialTheme.typography.labelLarge, color = Ink.Text2)
    Text(os.install, style = MaterialTheme.typography.bodyMedium, color = Ink.Text)
    Text(os.where, style = MaterialTheme.typography.bodyMedium, color = Ink.Text)
    SetupScript(os)
    Text(
        "It ends by printing the computer's Tailscale address, which you'll type next. If it shows a link to turn on Serve, open it, turn Serve on, and run the command again.",
        style = MaterialTheme.typography.bodySmall,
        color = Ink.Text3,
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Button(onClick = onNext) { Text("Done, connect") }
    }
}

/** The setup command for [os], to copy or send to the computer. */
@Composable
internal fun SetupScript(os: DeviceSetup.Os) {
    val context = LocalContext.current
    val script = remember(os) { DeviceSetup.script(os) }
    SelectionContainer {
        Text(
            script,
            Modifier
                .fillMaxWidth()
                .background(Ink.Ground, RoundedCornerShape(2.dp))
                .border(1.dp, Ink.Outline, RoundedCornerShape(2.dp))
                .horizontalScroll(rememberScrollState())
                .padding(12.dp),
            style = Mono.Small,
            color = Ink.Text,
            softWrap = false,
        )
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = {
            context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("4kw setup", script))
        }) { Text("Copy") }
        OutlinedButton(onClick = {
            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, script)
            context.startActivity(Intent.createChooser(send, "Send the setup to your computer"))
        }) { Text("Send to computer") }
    }
}

/**
 * The computer's Tailscale address, as the setup command printed it, checked before going on. A computer
 * that is already a lane (read at another address, say) keeps its lane and history.
 */
@Composable
private fun ConnectStep(viewModel: MainViewModel, os: DeviceSetup.Os, onFound: (Probe.Found) -> Unit) {
    var address by remember { mutableStateOf("") }
    var checking by remember { mutableStateOf(false) }
    var checked by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<Probe.Failed?>(null) }
    var help by remember { mutableStateOf<Probe.Failed?>(null) }
    help?.let { failed ->
        SyncHelpSheet(
            title = "Couldn't read it",
            message = failed.message,
            problem = failed.problem,
            computerName = "the computer",
            device = null,
            os = os,
            checked = AwClient.baseUrl(checked)?.removePrefix("http://"),
            onDismiss = { help = null },
        )
    }

    Text(
        "Type the address the command printed on the computer. It's also under the computer's name in the Tailscale app on this phone.",
        style = MaterialTheme.typography.bodyMedium,
        color = Ink.Text2,
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            address,
            {
                address = it
                error = null
            },
            label = { Text("Tailscale address") },
            placeholder = { Text("100.101.102.103") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
            modifier = Modifier.weight(1f),
        )
        TextButton(
            onClick = {
                checking = true
                checked = address
                viewModel.probeDevice(address) { probe ->
                    checking = false
                    when (probe) {
                        is Probe.Found -> onFound(probe)
                        is Probe.Failed -> error = probe
                    }
                }
            },
            enabled = !checking && address.isNotBlank(),
            modifier = Modifier.padding(start = 8.dp),
        ) { Text(if (checking) "Checking…" else "Check") }
    }
    error?.let { failed ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(failed.message, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            IconButton(onClick = { help = failed }) { Icon(Icons.Filled.Info, "What to do", tint = Ink.Text) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NameStep(found: Probe.Found, os: DeviceSetup.Os, existing: Device?, full: Boolean, onAdd: (String, DeviceIcon) -> Unit) {
    // A computer that already has a lane keeps its name and icon unless they're changed here.
    var name by remember(found) { mutableStateOf(existing?.name ?: found.info.hostname) }
    var icon by remember(found) { mutableStateOf(existing?.icon ?: os.icon) }
    Text("${found.info.hostname} · ActivityWatch ${found.info.version}", style = Mono.Small, color = Ink.Text)
    if (existing != null) {
        Text(
            "This computer already has a lane, ${existing.name}. It moves to this address with everything read from it.",
            style = MaterialTheme.typography.bodySmall,
            color = Ink.Text2,
        )
    }
    Text(
        when {
            !found.hasAfk -> "ActivityWatch's AFK watcher isn't running there, so 4kw can't tell when you were at this computer. Turn it on in ActivityWatch."
            !found.hasWindow -> "The window watcher isn't running there: the lane works, but it won't show which apps were open."
            os == DeviceSetup.Os.MAC -> "Ready. If no apps show up later, allow ActivityWatch in the Mac's System Settings › Privacy & Security › Accessibility."
            else -> "Ready: it records when you're at the computer and which app is in front."
        },
        style = MaterialTheme.typography.bodySmall,
        color = if (found.hasAfk) Ink.Text2 else MaterialTheme.colorScheme.error,
    )
    OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    Text("Lane icon", style = MaterialTheme.typography.labelLarge, color = Ink.Text2)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        DeviceIcon.entries.forEach { option ->
            InkChip(
                selected = icon == option,
                onClick = { icon = option },
                label = { Text(option.label) },
                leadingIcon = { DeviceGlyph(option, if (icon == option) Ink.Text else Ink.Text2) },
            )
        }
    }
    // Moving a lane is always allowed; a new one only below the limit.
    val tooMany = existing == null && full
    if (tooMany) {
        Text(
            "This computer has no lane yet, and there are already ${DeviceSync.MAX_DEVICES}. Remove one to add it.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Button(enabled = found.hasAfk && name.isNotBlank() && !tooMany, onClick = { onAdd(name.trim(), icon) }) {
            Text(if (existing != null) "Move lane" else "Add")
        }
    }
}
