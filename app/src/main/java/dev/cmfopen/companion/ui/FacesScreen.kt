package dev.cmfopen.companion.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.cmfopen.companion.CompanionApp
import dev.cmfopen.companion.WatchManager.Phase
import dev.cmfopen.protocol.Payloads
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/*
 * The Faces tab: send a .bin from the CMF-Open face editor, and see what is on the watch.
 * A photo face goes to the photo slot. A structured face replaces one that is installed, so
 * after you choose the file you tap the face it should replace.
 */

/** The watch switches to a new face right after an upload; let it settle before asking for the list. */
private const val AFTER_UPLOAD_MS = 1_500L

internal data class FacesUi(
    val connected: Boolean,
    /** Faces on the watch; null = not read (yet). */
    val dials: List<Payloads.Dial>? = null,
    val reading: Boolean = false,
    /** Upload progress 0..1, or null when idle. */
    val progress: Float? = null,
    val note: String? = null,
    /** A structured face is chosen and waiting for the face it replaces. */
    val picking: Boolean = false,
)

internal class FacesActions(
    val photo: () -> Unit = {},
    val structured: () -> Unit = {},
    val refresh: () -> Unit = {},
    val replace: (Payloads.Dial) -> Unit = {},
    val cancelPick: () -> Unit = {},
)

@Composable
fun FacesScreen(modifier: Modifier) {
    val ctx = LocalContext.current
    val watch = CompanionApp.instance.watch
    val state by watch.state.collectAsStateWithLifecycle()
    val connected = state.phase == Phase.CONNECTED
    val scope = rememberCoroutineScope()
    var progress by remember { mutableStateOf<Float?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var dials by remember { mutableStateOf<List<Payloads.Dial>?>(null) }
    var reading by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<ByteArray?>(null) }

    suspend fun read(uri: Uri): ByteArray? = withContext(Dispatchers.IO) { ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } }

    /** Read the list. A failed read keeps the list already shown rather than blanking it. */
    suspend fun refresh() {
        reading = true
        val got = watch.withSession("list faces") { it.listDials() }
        if (got != null || dials == null) dials = got
        reading = false
    }

    fun finished(ok: Boolean?) {
        progress = null
        note = when (ok) {
            true -> "Face installed."
            false -> "The watch rejected that face."
            null -> "Upload failed. See Settings > Log."
        }
    }

    LaunchedEffect(connected) {
        if (connected) refresh() else {
            dials = null
            pending = null
        }
    }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            val blob = read(uri) ?: return@launch
            progress = 0f
            note = "Sending ${blob.size / 1024} KB"
            finished(watch.withSession("photo face") { s -> s.uploadPhotoDial(blob) { done, total -> progress = done.toFloat() / total } })
            delay(AFTER_UPLOAD_MS)
            refresh()
        }
    }
    val structuredPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            pending = read(uri)
            note = null
            refresh()
            if (dials.isNullOrEmpty()) {
                pending = null
                note = "Couldn't read the faces on the watch."
            }
        }
    }

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Faces(
            FacesUi(connected, dials, reading, progress, note, picking = pending != null),
            FacesActions(
                photo = { photoPicker.launch(arrayOf("*/*")) },
                structured = { structuredPicker.launch(arrayOf("*/*")) },
                refresh = { scope.launch { refresh() } },
                replace = { d ->
                    val blob = pending ?: return@FacesActions
                    pending = null
                    scope.launch {
                        progress = 0f
                        note = "Sending ${blob.size / 1024} KB"
                        finished(watch.withSession("structured face") { s -> s.uploadStructuredDial(blob, d.id) { done, total -> progress = done.toFloat() / total } })
                        delay(AFTER_UPLOAD_MS)
                        refresh()
                    }
                },
                cancelPick = { pending = null },
            ),
        )
    }
}

@Composable
internal fun ColumnScope.Faces(ui: FacesUi, a: FacesActions, link: Link = if (ui.connected) Link.LIVE else rememberLink()) {
    val idle = ui.connected && ui.progress == null && !ui.picking
    ScreenHeader("Faces", link = link)

    Panel(spacing = 4.dp) {
        MonoLabel("Install a .bin")
        InstallRow("Photo face", "Your picture, from the face editor.", idle, a.photo)
        HorizontalDivider()
        InstallRow("Structured face", "Replaces a face on the watch.", idle, a.structured)
        ui.progress?.let {
            Spacer(Modifier.padding(top = 4.dp))
            DotProgress(it)
        }
        ui.note?.let { Hint(it, Modifier.padding(top = 4.dp)) }
        if (!ui.connected) Hint("Connect the watch to install faces.", Modifier.padding(top = 4.dp))
    }

    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MonoLabel(if (ui.picking) "Tap the face to replace" else "On the watch", Modifier.weight(1f), color = if (ui.picking) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
            if (ui.picking) LinkButton("Cancel", onClick = a.cancelPick)
            else LinkButton("Refresh", enabled = ui.connected && !ui.reading && ui.progress == null, onClick = a.refresh)
        }
        val dials = ui.dials
        when {
            !ui.connected -> Hint("Shown when the watch is connected.")
            dials == null && ui.reading -> Hint("Reading from the watch")
            dials.isNullOrEmpty() -> Hint("The watch didn't list its faces.")
            else -> dials.chunked(3).forEachIndexed { r, row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEachIndexed { i, d ->
                        FaceTile(r * 3 + i + 1, d, Modifier.weight(1f), onClick = if (ui.picking) ({ a.replace(d) }) else null)
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun InstallRow(title: String, help: String, enabled: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title)
            Hint(help)
        }
        QuietButton("Choose", enabled = enabled, onClick = onClick)
    }
}

/**
 * One face on the watch. The watch gives no picture, so a tile is the round screen as a ring of
 * dots with the face's position in it: lit when it is the face showing now.
 */
@Composable
private fun FaceTile(slot: Int, dial: Payloads.Dial, modifier: Modifier, onClick: (() -> Unit)?) {
    val shape = MaterialTheme.shapes.medium
    val on = MaterialTheme.colorScheme.onSurface
    val off = MaterialTheme.colorScheme.outline
    val ring = if (dial.active) on else off
    Column(
        modifier
            .clip(shape)
            .border(1.dp, if (onClick != null) on else MaterialTheme.colorScheme.outlineVariant, shape)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClickLabel = "Replace this face", onClick = onClick) else Modifier)
            .padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val count = 24
                val dot = 2.dp.toPx()
                val r = size.minDimension / 2 - dot
                for (i in 0 until count) {
                    val angle = i / count.toFloat() * 2 * PI
                    drawCircle(ring, dot, Offset(center.x + r * cos(angle).toFloat(), center.y + r * sin(angle).toFloat()))
                }
            }
            DotText("%02d".format(slot), pitch = 3.dp, color = ring)
        }
        MonoLabel(if (dial.active) "Showing" else "Type ${dial.type}", color = if (dial.active) on else MaterialTheme.colorScheme.onSurfaceVariant)
        Hint("#${dial.id}", maxLines = 1)
    }
}
