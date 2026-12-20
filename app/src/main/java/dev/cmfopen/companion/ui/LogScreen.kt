package dev.cmfopen.companion.ui

import android.content.Intent
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.cmfopen.companion.DebugLog

/** Protocol log: every frame in and out, unknown messages, and button codes. */
@Composable
fun LogScreen(modifier: Modifier, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val lines by DebugLog.lines.collectAsStateWithLifecycle()
    val list = rememberLazyListState()
    LaunchedEffect(lines.size) { if (lines.isNotEmpty()) list.scrollToItem(lines.size - 1) }
    SubScreen(
        Route.LOG.title, modifier, onBack, scroll = false,
        actions = {
            LinkButton("Share") {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, DebugLog.dump())
                ctx.startActivity(Intent.createChooser(send, "Share log"))
            }
            LinkButton("Clear") { DebugLog.clear() }
        },
    ) {
        Hint("Also in logcat: adb logcat -s CmfCompanion")
        if (lines.isEmpty()) Hint("Nothing logged yet.")
        LazyColumn(state = list, modifier = Modifier.weight(1f)) {
            items(lines) { line ->
                // Warnings ("!!") in ink, the rest in grey, so a problem stands out in a long scroll.
                val warning = line.contains(" !! ")
                Text(
                    line,
                    fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 14.sp,
                    color = if (warning) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
