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
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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

    Text(
        "Computers running ActivityWatch on the same Wi-Fi. Each gets a lane beside Phone showing when you were at it; " +
            "your day itself doesn't change. Read every hour, when you open 4kw, and when you tap its icon above the lane.",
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
                )
            }
            HorizontalDivider(color = Ink.Hairline)
        }
    }
    if (devices.size < DeviceSync.MAX_DEVICES) {
        OutlinedButton(onClick = { adding = true }, modifier = Modifier.padding(top = 4.dp)) { Text("Add a computer") }
    } else {
        Text("Up to ${DeviceSync.MAX_DEVICES} computers, so the lanes stay readable.", style = MaterialTheme.typography.bodySmall, color = Ink.Text2)
    }

    if (adding) AddDeviceSheet(viewModel, onDismiss = { adding = false })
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
private fun DeviceRow(device: Device, busy: Boolean, onSync: () -> Unit, onDelete: () -> Unit) {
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
        IconButton(onClick = onSync, enabled = !busy) { Icon(Icons.Filled.Refresh, "Sync ${device.name} now", tint = Ink.Text2) }
        IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, "Remove ${device.name}", tint = Ink.Text2) }
    }
}


private enum class AddStep { SYSTEM, SETUP, FIND, NAME }

/** Which computer, the one-time setup on it, finding it on the Wi-Fi, then a name and icon for its lane. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddDeviceSheet(viewModel: MainViewModel, onDismiss: () -> Unit) {
    var step by remember { mutableStateOf(AddStep.SYSTEM) }
    var os by remember { mutableStateOf(DeviceSetup.Os.WINDOWS) }
    var found by remember { mutableStateOf<Probe.Found?>(null) }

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
                        AddStep.FIND -> "Find it on this Wi-Fi"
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
                AddStep.SETUP -> SetupStep(os, remember { viewModel.phoneIp() }, onNext = { step = AddStep.FIND })
                AddStep.FIND -> FindStep(viewModel, os, onFound = {
                    found = it
                    step = AddStep.NAME
                })
                AddStep.NAME -> found?.let { f ->
                    NameStep(f, os, onAdd = { name, icon ->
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

/** The commands to run once on the computer, with this phone's address filled in, to copy or send there. */
@Composable
private fun SetupStep(os: DeviceSetup.Os, phoneIp: String?, onNext: () -> Unit) {
    val context = LocalContext.current
    if (phoneIp == null) {
        Text("Connect this phone to the same Wi-Fi as the computer first.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        return
    }
    val script = remember(os, phoneIp) { DeviceSetup.script(os, phoneIp) }
    Text(
        "Once, on the computer: this lets only this phone ($phoneIp) read its ActivityWatch. Nothing else on the Wi-Fi can, " +
            "and ActivityWatch keeps working as before.",
        style = MaterialTheme.typography.bodySmall,
        color = Ink.Text2,
    )
    Text(os.where, style = MaterialTheme.typography.bodyMedium, color = Ink.Text)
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
    Text("If this phone's address on the Wi-Fi ever changes, run it again.", style = MaterialTheme.typography.bodySmall, color = Ink.Text3)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Button(onClick = onNext) { Text("Done, find it") }
    }
}

/** Searches the Wi-Fi straight away; an address can be typed instead. */
@Composable
private fun FindStep(viewModel: MainViewModel, os: DeviceSetup.Os, onFound: (Probe.Found) -> Unit) {
    var round by remember { mutableIntStateOf(0) }
    var results by remember { mutableStateOf<List<Probe.Found>?>(null) }
    LaunchedEffect(round) {
        results = null
        results = viewModel.search()
    }
    var address by remember { mutableStateOf("") }
    var checking by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    when (val list = results) {
        null -> Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(16.dp), color = Ink.Text2, strokeWidth = 2.dp)
            Text("Looking for ActivityWatch on this Wi-Fi…", Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyMedium, color = Ink.Text2)
        }
        else -> {
            if (list.isEmpty()) {
                Text(
                    "Nothing found. Check the setup finished without errors on the computer, that it's awake, and that ActivityWatch is running.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Ink.Text2,
                )
            } else {
                Column {
                    list.forEach { found ->
                        HorizontalDivider(color = Ink.Hairline)
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Button) { onFound(found) },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            DeviceGlyph(os.icon, Ink.Text, size = 20.dp)
                            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                                Text(found.info.hostname, style = MaterialTheme.typography.bodyLarge, color = Ink.Text)
                                Text(found.baseUrl.removePrefix("http://"), style = Mono.Small, color = Ink.Text3)
                            }
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = Ink.Text3)
                        }
                    }
                    HorizontalDivider(color = Ink.Hairline)
                }
            }
            TextButton(onClick = { round++ }) { Text("Search again") }
        }
    }

    Text("Or type its address", style = MaterialTheme.typography.labelLarge, color = Ink.Text2, modifier = Modifier.padding(top = 8.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            address,
            {
                address = it
                error = null
            },
            label = { Text("IP address") },
            placeholder = { Text("192.168.0.106") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
            modifier = Modifier.weight(1f),
        )
        TextButton(
            onClick = {
                checking = true
                viewModel.probeDevice(address) { probe ->
                    checking = false
                    when (probe) {
                        is Probe.Found -> onFound(probe)
                        is Probe.Failed -> error = probe.message
                    }
                }
            },
            enabled = !checking && address.isNotBlank(),
            modifier = Modifier.padding(start = 8.dp),
        ) { Text(if (checking) "Checking…" else "Check") }
    }
    error?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NameStep(found: Probe.Found, os: DeviceSetup.Os, onAdd: (String, DeviceIcon) -> Unit) {
    var name by remember(found) { mutableStateOf(found.info.hostname) }
    var icon by remember(found) { mutableStateOf(os.icon) }
    Text("${found.info.hostname} · ActivityWatch ${found.info.version}", style = Mono.Small, color = Ink.Text)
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
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Button(enabled = found.hasAfk && name.isNotBlank(), onClick = { onAdd(name.trim(), icon) }) { Text("Add") }
    }
}
