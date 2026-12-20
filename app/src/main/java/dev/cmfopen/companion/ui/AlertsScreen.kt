package dev.cmfopen.companion.ui

import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.cmfopen.companion.CompanionApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class InstalledApp(val pkg: String, val label: String)

private enum class Show(val label: String) { ALL("All"), ON("On"), OFF("Off") }

/** The Alerts tab: the two rules at the top, then every app with a switch. */
@Composable
fun AlertsScreen(modifier: Modifier) {
    val ctx = LocalContext.current
    val app = CompanionApp.instance
    val prefs = app.prefs
    val version by prefs.version.collectAsStateWithLifecycle()
    var apps by remember { mutableStateOf<List<InstalledApp>?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var show by rememberSaveable { mutableStateOf(Show.ALL) }

    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.IO) {
            val pm = ctx.packageManager
            val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            pm.queryIntentActivities(launcher, PackageManager.MATCH_ALL)
                .map { it.activityInfo.packageName }
                .plus(prefs.notifyApps)
                .distinct()
                .filter { it != ctx.packageName }
                .map { pkg -> InstalledApp(pkg, runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)) }
                .sortedBy { it.label.lowercase() }
        }
    }

    // Prefs aren't Compose state: read them once per write (version) and work from that copy.
    val allowlist = remember(version) { prefs.notifyAllowlist }
    val listed = remember(version) { prefs.notifyApps }
    fun forwarded(pkg: String) = if (allowlist) pkg in listed else pkg !in listed

    val all = apps.orEmpty()
    // The On/Off filter is applied when it is picked, so a row stays put while you flip it.
    val kept = remember(show, apps, allowlist) {
        when (show) {
            Show.ALL -> null
            Show.ON -> all.filter { forwarded(it.pkg) }.mapTo(HashSet()) { it.pkg }
            Show.OFF -> all.filterNot { forwarded(it.pkg) }.mapTo(HashSet()) { it.pkg }
        }
    }
    val shown = all.filter { a ->
        (kept == null || a.pkg in kept) && (query.isBlank() || a.label.contains(query, true) || a.pkg.contains(query, true))
    }

    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ScreenHeader("Alerts") {
                    LinkButton("Send test") {
                        app.watch.enqueueNotification("CMF Companion", "Test notification. If you can read this, forwarding works.")
                    }
                }
                Panel(spacing = 4.dp) {
                    ToggleRow("Send notifications to the watch", prefs.forwardNotifications) { prefs.forwardNotifications = it }
                    HorizontalDivider()
                    ToggleRow("Pause while I'm on the phone", prefs.skipWhenPhoneInUse, "Nothing is sent while the phone is unlocked and on.") {
                        prefs.skipWhenPhoneInUse = it
                    }
                    HorizontalDivider()
                    Segmented(
                        listOf(false to "All but muted", true to "Only picked"), allowlist,
                        Modifier.fillMaxWidth().padding(top = 8.dp), fill = true,
                    ) { prefs.notifyAllowlist = it }
                    Hint(
                        if (allowlist) "Only the apps you switch on reach the watch."
                        else "Every app reaches the watch unless you switch it off.",
                    )
                    Hint("The watch cuts long texts: 20 bytes of title, 128 of message.")
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MonoLabel(
                        if (apps == null) "Loading apps" else "${all.count { forwarded(it.pkg) }} of ${all.size} apps on",
                        Modifier.weight(1f),
                    )
                    Segmented(Show.entries.map { it to it.label }, show) { show = it }
                }
                OutlinedTextField(query, { query = it }, placeholder = { Text("Search apps") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        }
        items(shown, key = { it.pkg }) { a ->
            val on = forwarded(a.pkg)
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp).toggleable(value = on, role = Role.Switch) { prefs.setAppForwarded(a.pkg, it) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                    Text(a.label, maxLines = 1)
                    Hint(a.pkg, maxLines = 1)
                }
                Spacer(Modifier.width(12.dp))
                Switch(checked = on, onCheckedChange = null)
            }
            HorizontalDivider()
        }
        if (apps != null && shown.isEmpty()) item { Hint("No app matches.", Modifier.padding(top = 16.dp)) }
    }
}
