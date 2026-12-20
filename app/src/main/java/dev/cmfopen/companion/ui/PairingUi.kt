package dev.cmfopen.companion.ui

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.cmfopen.companion.CompanionApp
import dev.cmfopen.companion.WatchManager
import dev.cmfopen.companion.WatchManager.Phase
import dev.cmfopen.companion.ble.FoundWatch
import dev.cmfopen.companion.ble.WatchScanner
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.withTimeoutOrNull

/*
 * Getting a watch connected: first-run setup, the permission checklist, the watch picker, and
 * the tucked-away recovery actions (reconnect, pair again, switch, forget).
 */

// -- setup checks --------------------------------------------------------------

internal class SetupItem(val title: String, val help: String, val required: Boolean, val done: Boolean, val grant: () -> Unit)

private fun Context.granted(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

internal fun bluetoothPermissions(): Array<String> =
    if (Build.VERSION.SDK_INT >= 31) arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
    else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)

/** What the app needs from Android, re-checked each time the screen comes back to the front. */
@Composable
internal fun rememberSetupItems(): List<SetupItem> {
    val ctx = LocalContext.current
    val app = CompanionApp.instance
    var granted by remember { mutableIntStateOf(0) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted++
        app.watch.start()
    }
    // Notification access and battery settings come back without a result, so re-check on resume.
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    return remember(lifecycle, granted) {
        val bt = bluetoothPermissions()
        buildList {
            add(SetupItem("Nearby devices", "Bluetooth, to talk to the watch.", true, bt.all { ctx.granted(it) }) { launcher.launch(bt) })
            add(SetupItem("Notification access", "Forward texts and calls, and see what's playing.", true,
                androidx.core.app.NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName)) {
                ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            })
            if (Build.VERSION.SDK_INT >= 33) {
                add(SetupItem("Show notifications", "Connection status and find my phone.", true,
                    ctx.granted(Manifest.permission.POST_NOTIFICATIONS)) { launcher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS)) })
            }
            add(SetupItem("Run in background", "Keeps Android from cutting the connection.", true,
                ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName)) {
                @SuppressLint("BatteryLife")
                val i = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}"))
                ctx.startActivity(i)
            })
            add(SetupItem("Location", "Optional. Local weather; you can type a city instead.", false,
                ctx.granted(Manifest.permission.ACCESS_COARSE_LOCATION)) { launcher.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION)) })
        }
    }
}

@Composable
private fun SetupRow(item: SetupItem) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Column(Modifier.weight(1f)) {
            Text(item.title)
            Hint(item.help)
        }
        if (item.done) Icon(Icons.Filled.Check, contentDescription = "Allowed", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 12.dp))
        else LinkButton("Allow", onClick = item.grant)
    }
}

/** Shown under the watch panel only while something required is still missing. */
@Composable
internal fun MissingSetupCard(items: List<SetupItem>) {
    val missing = items.filter { it.required && !it.done }
    if (missing.isEmpty()) return
    Panel(spacing = 4.dp) {
        MonoLabel("Finish setup · ${missing.size} left", color = MaterialTheme.colorScheme.onSurface)
        missing.forEach { SetupRow(it) }
    }
}

// -- first run -----------------------------------------------------------------

@Composable
internal fun Onboarding(items: List<SetupItem>, onPick: (BluetoothDevice, String) -> Unit) {
    val btOk = items.first().done
    val requiredOk = items.all { it.done || !it.required }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // The README banner, at phone size.
        BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 28.dp, bottom = 8.dp)) {
            val pitch = minOf(6.dp, maxWidth / 56)
            Column(verticalArrangement = Arrangement.spacedBy(pitch * 2)) {
                DotText("CMF", pitch = pitch)
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(pitch)) {
                    DotText("COMPANION", pitch = pitch)
                    StatusDot(Accent, size = pitch * 1.6f)
                }
            }
        }
        MonoLabel("Open companion · CMF Watch 3 Pro")
        Hint("No account, no cloud. Three steps, about a minute.")
        Step("01", "Close Nothing X", done = false, active = true) {
            Hint("The watch talks to one phone app at a time. Force-stop or uninstall Nothing X first.")
        }
        Step("02", "Allow access", done = requiredOk, active = true) {
            items.forEach { SetupRow(it) }
        }
        Step("03", "Choose your watch", done = false, active = btOk) {
            if (btOk) WatchPicker(onPick)
            else Hint("Allow Nearby devices first.")
        }
    }
}

@Composable
private fun Step(number: String, title: String, done: Boolean, active: Boolean, content: @Composable ColumnScope.() -> Unit) {
    val ink = if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
    Panel(spacing = 8.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Two full-width digits are 11 columns; "01" is narrower, so hold the column for all three.
            Box(Modifier.width(33.dp)) { DotText(number, pitch = 3.dp, color = ink) }
            Spacer(Modifier.width(14.dp))
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), color = ink)
            if (done) Icon(Icons.Filled.Check, contentDescription = "Done", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        content()
    }
}

// -- watch picker --------------------------------------------------------------

/** Lists this phone's paired CMF watches, then scans for 20 s. Tap one to use it. */
@SuppressLint("MissingPermission")
@Composable
internal fun WatchPicker(onPick: (BluetoothDevice, String) -> Unit) {
    val ctx = LocalContext.current
    var round by remember { mutableIntStateOf(0) }
    val found = remember { mutableStateListOf<FoundWatch>() }
    var scanning by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(round) {
        scanning = true
        error = null
        // Bonded watches first: a watch busy with another phone app may not advertise.
        runCatching {
            ctx.getSystemService(BluetoothManager::class.java)?.adapter?.bondedDevices
                ?.filter { (it.name ?: "").startsWith("CMF Watch") }
                ?.forEach { d -> if (found.none { it.device.address == d.address }) found += FoundWatch(d, d.name, 0) }
        }
        withTimeoutOrNull(20_000) {
            WatchScanner.scan(ctx).catch { error = it.message }.collect { w ->
                if (found.none { it.device.address == w.device.address }) found += w
            }
        }
        scanning = false
    }
    Column {
        found.forEachIndexed { i, w ->
            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                Modifier.fillMaxWidth().clickable { onPick(w.device, w.name) }.padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(w.name, fontWeight = FontWeight.Medium)
                    Hint(if (w.rssi == 0) "Paired with this phone" else signal(w.rssi))
                }
                MonoLabel("Connect", color = MaterialTheme.colorScheme.onSurface)
            }
        }
        if (scanning) {
            Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Hint("Searching nearby…")
            }
        } else {
            if (found.isEmpty()) Hint("No watch found. Keep it close, awake, and away from Nothing X.")
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            LinkButton("Search again") { round++ }
        }
    }
}

private fun signal(rssi: Int) = when {
    rssi >= -60 -> "Right here"
    rssi >= -75 -> "Nearby"
    else -> "Weak signal"
}

// -- link menu ------------------------------------------------------------------

/** The recovery actions, behind the three dots on the watch panel. */
@Composable
internal fun LinkMenu(state: WatchManager.State, name: String, address: String) {
    val watch = CompanionApp.instance.watch
    var menu by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<Confirm?>(null) }
    var switching by remember { mutableStateOf(false) }

    Box {
        IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "Connection options") }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            if (state.phase != Phase.CONNECTED) DropdownMenuItem(text = { Text("Reconnect now") }, onClick = { menu = false; watch.start() })
            DropdownMenuItem(text = { Text("Pair again") }, onClick = { menu = false; confirm = Confirm.PAIR })
            DropdownMenuItem(text = { Text("Switch watch") }, onClick = { menu = false; switching = true })
            DropdownMenuItem(text = { Text("Forget watch") }, onClick = { menu = false; confirm = Confirm.FORGET })
            HorizontalDivider()
            DropdownMenuItem(text = { MonoLabel(address) }, onClick = { menu = false }, enabled = false)
        }
    }

    when (confirm) {
        Confirm.PAIR -> ConfirmDialog(
            title = "Pair again?",
            body = "Makes a new key. The watch will ask you to accept. Only needed if it stopped recognising this phone.",
            action = "Pair again",
            onDismiss = { confirm = null },
        ) { watch.pairAgain() }
        Confirm.FORGET -> ConfirmDialog(
            title = "Forget $name?",
            body = "Disconnects and deletes the stored key. You'll set the watch up again from the start.",
            action = "Forget",
            onDismiss = { confirm = null },
        ) { watch.forget() }
        null -> {}
    }
    if (switching) {
        AlertDialog(
            onDismissRequest = { switching = false },
            confirmButton = { LinkButton("Cancel") { switching = false } },
            title = { Text("Switch watch") },
            text = { WatchPicker { device, n -> switching = false; watch.select(device, n) } },
        )
    }
}

private enum class Confirm { PAIR, FORGET }

@Composable
private fun ConfirmDialog(title: String, body: String, action: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = { LinkButton(action) { onDismiss(); onConfirm() } },
        dismissButton = { LinkButton("Cancel", onClick = onDismiss) },
    )
}

internal fun statusText(s: WatchManager.State) = when (s.phase) {
    Phase.IDLE -> "Not connected"
    Phase.CONNECTING -> "Connecting"
    Phase.PAIRING -> "Pairing"
    Phase.AWAITING_ACCEPT -> "Accept on the watch"
    Phase.CONNECTED -> "Connected"
    Phase.WAITING_RETRY -> "Out of reach" + (s.retryInS?.let { " · retry ${it}s" } ?: "")
    Phase.NEEDS_PAIRING -> "Needs pairing"
}
