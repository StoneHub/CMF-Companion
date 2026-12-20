package dev.cmfopen.companion.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Dot diameter over dot pitch. The banner's is 0.66 (r 4.6 on a 14 grid); at phone sizes the dots
 * are a few pixels across and antialiasing thins them, so they are drawn a little fuller.
 */
private const val DOT_FILL = 0.74f

/** [text] in the banner's dot-matrix face. [pitch] is the distance between dots; a line is 7 pitches tall. */
@Composable
fun DotText(text: String, modifier: Modifier = Modifier, pitch: Dp = 4.dp, color: Color = MaterialTheme.colorScheme.onSurface) {
    val layout = remember(text) { DotFont.layout(text) }
    Spacer(
        modifier
            .size(pitch * layout.columns, pitch * DotFont.ROWS)
            .semantics { contentDescription = text }
            .drawWithCache {
                val p = pitch.toPx()
                val r = p * DOT_FILL / 2
                val points = layout.dots.map { Offset((it.col + 0.5f) * p, (it.row + 0.5f) * p) }
                onDrawBehind { points.forEach { drawCircle(color, r, it) } }
            },
    )
}

/** The banner's faint background grid. */
fun Modifier.dotGrid(color: Color, pitch: Dp = 12.dp, dot: Dp = 1.5.dp): Modifier = drawWithCache {
    val p = pitch.toPx()
    val (width, height) = size
    val points = buildList {
        var y = p / 2
        while (y < height) {
            var x = p / 2
            while (x < width) {
                add(Offset(x, y))
                x += p
            }
            y += p
        }
    }
    onDrawBehind { drawPoints(points, PointMode.Points, color, strokeWidth = dot.toPx(), cap = StrokeCap.Round) }
}

/** A row of dots that fills left to right: upload progress. */
@Composable
fun DotProgress(progress: Float, modifier: Modifier = Modifier, count: Int = 28) {
    val on = MaterialTheme.colorScheme.onSurface
    val off = MaterialTheme.colorScheme.outlineVariant
    val lit = (progress.coerceIn(0f, 1f) * count).roundToInt()
    Canvas(
        modifier.fillMaxWidth().height(8.dp).semantics { progressBarRangeInfo = ProgressBarRangeInfo(progress.coerceIn(0f, 1f), 0f..1f) },
    ) {
        val step = size.width / count
        val r = minOf(step * DOT_FILL, size.height) / 2
        for (i in 0 until count) drawCircle(if (i < lit) on else off, r, Offset(step * (i + 0.5f), size.height / 2))
    }
}

/**
 * A ring of dots around a dot-matrix number. Lit dots show the battery level; while [spinning]
 * an accent dot runs around the ring. The animation only runs while spinning, so an idle screen
 * costs nothing.
 */
@Composable
fun DotRing(battery: Int?, charging: Boolean, spinning: Boolean, modifier: Modifier = Modifier, size: Dp = 144.dp) {
    val count = 36
    val lit = battery?.let { (it.coerceIn(0, 100) * count / 100f).roundToInt() } ?: 0
    val on = MaterialTheme.colorScheme.onSurface
    val off = MaterialTheme.colorScheme.outlineVariant
    val head = if (spinning) {
        val t = rememberInfiniteTransition(label = "ring")
        t.animateFloat(0f, count.toFloat(), infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart), label = "head").value
    } else null
    val spoken = when {
        battery == null -> "Battery unknown"
        charging -> "Battery $battery percent, charging"
        else -> "Battery $battery percent"
    }

    Box(modifier.size(size).clearAndSetSemantics { contentDescription = spoken }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val dot = 2.5.dp.toPx()
            val r = this.size.minDimension / 2 - dot
            for (i in 0 until count) {
                // Start at 12 o'clock and go clockwise.
                val a = (i / count.toFloat()) * 2 * PI - PI / 2
                val c = Offset(center.x + r * cos(a).toFloat(), center.y + r * sin(a).toFloat())
                val color = when {
                    head != null -> {
                        val behind = ((head - i) + count) % count
                        when {
                            behind < 1f -> Accent
                            behind < 5f -> Accent.copy(alpha = 0.6f - behind * 0.1f)
                            else -> off
                        }
                    }
                    i < lit -> on
                    else -> off
                }
                drawCircle(color, dot, c)
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (battery != null) DotText("$battery%")
            else Text("--", fontFamily = FontFamily.Monospace, fontSize = 28.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            MonoLabel(if (charging && battery != null) "Charging" else "Battery")
        }
    }
}
