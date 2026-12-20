package dev.cmfopen.companion.ui

import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.cmfopen.companion.CompanionApp
import dev.cmfopen.companion.WatchManager.Phase
import dev.cmfopen.companion.apps.AppRuntime
import org.json.JSONObject

/** The web store's watch apps, running on the phone. One at a time drives the watch. */
@Composable
fun AppsScreen(modifier: Modifier) {
    val ctx = LocalContext.current
    val runtime = CompanionApp.instance.watch.apps
    val running by runtime.running.collectAsStateWithLifecycle()
    val logs by runtime.logs.collectAsStateWithLifecycle()
    val watchState by CompanionApp.instance.watch.state.collectAsStateWithLifecycle()
    val connected = watchState.phase == Phase.CONNECTED
    var catalogVersion by remember { mutableIntStateOf(0) }
    val catalog = remember(catalogVersion) { runtime.catalog() }
    var editing by remember { mutableStateOf(false) }
    var importNote by remember { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        importNote = runCatching {
            val name = ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            } ?: "app.js"
            val src = ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() }
            runtime.import(name, src)
            catalogVersion++
            "Imported $name"
        }.getOrElse { it.message }
    }

    val shown = catalog.filter { query.isBlank() || it.name.contains(query, true) || it.description.contains(query, true) }

    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ScreenHeader("Apps") { LinkButton("Import .js") { importer.launch(arrayOf("*/*")) } }
                val r = running
                if (r != null) RunningPanel(r, logs, connected, onStop = { runtime.stop() }, onSettings = { editing = true })
                else Hint(
                    if (connected) "One app at a time takes over the watch's music card and buttons."
                    else "Connect the watch to run apps.",
                )
                importNote?.let { Hint(it) }
                OutlinedTextField(
                    query, { query = it },
                    placeholder = { Text("Search ${catalog.size} apps") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        items(shown, key = { it.id }) { e ->
            AppRow(e, running?.id == e.id, onRun = { runtime.run(e) }, onDelete = { runtime.delete(e); catalogVersion++ })
            HorizontalDivider()
        }
        if (shown.isEmpty()) item { Hint("No app matches \"$query\".", Modifier.padding(top = 16.dp)) }
    }

    val r = running
    if (editing && r != null) SettingsDialog(r, runtime.settingsFor(r.id), onDismiss = { editing = false }) {
        editing = false
        runtime.saveSettings(r.id, it)
    }
}

/** The app that has the watch right now: what its buttons do, its last lines, and Stop. */
@Composable
private fun RunningPanel(r: AppRuntime.Running, logs: List<String>, connected: Boolean, onStop: () -> Unit, onSettings: () -> Unit) {
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LinkDot(if (connected) Link.LIVE else Link.OFF)
            MonoLabel(if (connected) "Running on the watch" else "Running · watch offline")
        }
        Text(r.name, style = MaterialTheme.typography.titleMedium)
        if (r.buttons.isNotEmpty()) MonoBlock(r.buttons.entries.joinToString("\n") { "${it.key.uppercase().padEnd(6)} ${it.value}" })
        if (logs.isNotEmpty()) MonoBlock(logs.takeLast(4).joinToString("\n"))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PrimaryButton("Stop", onClick = onStop)
            if (r.settings.isNotEmpty()) QuietButton("Settings", onClick = onSettings)
        }
    }
}

@Composable
private fun MonoBlock(text: String) {
    Text(text, fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun AppRow(e: AppRuntime.Entry, isRunning: Boolean, onRun: () -> Unit, onDelete: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(enabled = !isRunning, role = Role.Button, onClickLabel = "Run", onClick = onRun).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(e.icon.ifBlank { "🧩" }, fontSize = 24.sp, modifier = Modifier.width(44.dp))
        Column(Modifier.weight(1f)) {
            Text(e.name, fontWeight = FontWeight.Medium)
            Hint(e.description, maxLines = 2)
        }
        when {
            isRunning -> MonoLabel("Running", Modifier.padding(start = 12.dp), color = MaterialTheme.colorScheme.onSurface)
            !e.builtIn -> LinkButton("Remove", onClick = onDelete)
        }
    }
}

@Composable
private fun SettingsDialog(r: AppRuntime.Running, current: JSONObject, onDismiss: () -> Unit, onSave: (JSONObject) -> Unit) {
    val values = remember { mutableStateMapOf<String, Any?>().apply { r.settings.forEach { put(it.key, current.opt(it.key) ?: it.default) } } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${r.name} settings") },
        confirmButton = {
            LinkButton("Save and restart") {
                val out = JSONObject()
                r.settings.forEach { s ->
                    val v = values[s.key]
                    out.put(s.key, if (s.type == "number") (v?.toString()?.toDoubleOrNull() ?: 0.0) else v)
                }
                onSave(out)
            }
        },
        dismissButton = { LinkButton("Cancel", onClick = onDismiss) },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(r.settings, key = { it.key }) { s ->
                    if (s.type == "boolean") {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(s.label, Modifier.weight(1f))
                            Switch(checked = values[s.key] == true, onCheckedChange = { values[s.key] = it })
                        }
                    } else {
                        OutlinedTextField(
                            value = values[s.key]?.let { v -> if (v is Double && v % 1.0 == 0.0) v.toLong().toString() else v.toString() } ?: "",
                            onValueChange = { values[s.key] = it },
                            label = { Text(s.label) },
                            singleLine = s.type != "textarea",
                            supportingText = s.help?.let { h -> { Text(h) } },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        },
    )
}
