package dev.cmfopen.companion.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.cmfopen.companion.CompanionApp
import dev.cmfopen.companion.WatchManager.Phase

// The shared pieces every screen is built from. See Theme.kt for the rules.

// -- text ------------------------------------------------------------------------

/** A monospace caption in capitals: section titles, states, telemetry labels. */
@Composable
fun MonoLabel(text: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Text(text.uppercase(), modifier, color = color, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
fun Hint(text: String, modifier: Modifier = Modifier, maxLines: Int = Int.MAX_VALUE) {
    Text(
        text, modifier,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

/** A caption over a monospace reading. */
@Composable
fun Telemetry(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        MonoLabel(label)
        Text(value.uppercase(), fontFamily = FontFamily.Monospace, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// -- the link dot ----------------------------------------------------------------

enum class Link { LIVE, BUSY, OFF }

fun linkOf(phase: Phase) = when (phase) {
    Phase.CONNECTED -> Link.LIVE
    Phase.CONNECTING, Phase.PAIRING, Phase.AWAITING_ACCEPT -> Link.BUSY
    Phase.IDLE, Phase.WAITING_RETRY, Phase.NEEDS_PAIRING -> Link.OFF
}

@Composable
fun rememberLink(): Link {
    val state by CompanionApp.instance.watch.state.collectAsStateWithLifecycle()
    return linkOf(state.phase)
}

@Composable
fun StatusDot(color: Color, modifier: Modifier = Modifier, size: Dp = 8.dp, hollow: Boolean = false) {
    Box(
        if (hollow) modifier.size(size).border(1.5.dp, color, CircleShape)
        else modifier.size(size).background(color, CircleShape),
    )
}

/** The banner's red dot, wired to the watch: solid while connected, blinking while connecting, hollow when off. */
@Composable
fun LinkDot(link: Link, modifier: Modifier = Modifier, size: Dp = 8.dp) {
    when (link) {
        Link.LIVE -> StatusDot(Accent, modifier, size)
        Link.BUSY -> {
            val t = rememberInfiniteTransition(label = "link")
            val a by t.animateFloat(1f, 0.2f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "blink")
            StatusDot(Accent, modifier.alpha(a), size)
        }
        Link.OFF -> StatusDot(MaterialTheme.colorScheme.outline, modifier, size, hollow = true)
    }
}

// -- screen frames ---------------------------------------------------------------

/** A tab's title in the dot-matrix face, closed by the link dot, the way the banner closes on its red dot. */
@Composable
fun ScreenHeader(title: String, modifier: Modifier = Modifier, link: Link = rememberLink(), actions: @Composable RowScope.() -> Unit = {}) {
    Row(modifier.fillMaxWidth().heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).semantics(mergeDescendants = true) { heading() }, verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            DotText(title)
            LinkDot(link, size = 7.dp)
        }
        actions()
    }
}

/** A screen opened from another one: back arrow, title, then [content] in a scrolling column. */
@Composable
fun SubScreen(
    title: String,
    modifier: Modifier,
    onBack: () -> Unit,
    scroll: Boolean = true,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(start = 4.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
            Row(Modifier.weight(1f).semantics(mergeDescendants = true) { heading() }, verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                DotText(title, pitch = 3.5.dp)
                LinkDot(rememberLink(), size = 6.dp)
            }
            actions()
        }
        HorizontalDivider()
        Column(
            Modifier.weight(1f).then(if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

// -- containers ------------------------------------------------------------------

/** A square surface with a hairline border. [grid] lays the banner's dot grid behind the content. */
@Composable
fun Panel(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(16.dp),
    spacing: Dp = 12.dp,
    grid: Boolean = false,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = MaterialTheme.shapes.medium
    val line = MaterialTheme.colorScheme.outlineVariant
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface)
            .then(if (grid) Modifier.dotGrid(line) else Modifier)
            .border(1.dp, line, shape)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(padding),
        verticalArrangement = Arrangement.spacedBy(spacing),
        content = content,
    )
}

/** A panel with a caption. */
@Composable
fun Section(title: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Panel(modifier) {
        MonoLabel(title, Modifier.semantics { heading() })
        content()
    }
}

// -- rows ------------------------------------------------------------------------

/** A label and a switch. The whole row toggles, so it works from either thumb. */
@Composable
fun ToggleRow(label: String, checked: Boolean, help: String? = null, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    // Prefs aren't Compose state, so keep the switch's own state; otherwise it only redraws on rotation.
    var on by remember(checked) { mutableStateOf(checked) }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(value = on, enabled = enabled, role = Role.Switch) {
            on = it
            onChange(it)
        },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
            Text(label)
            if (help != null) Hint(help)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = on, onCheckedChange = null, enabled = enabled)
    }
}

/** A row that opens another screen. [value] is a short current state, shown in capitals. */
@Composable
fun NavRow(title: String, summary: String? = null, value: String? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Text(title)
            if (summary != null) Hint(summary, maxLines = 1)
        }
        if (value != null) MonoLabel(value, Modifier.padding(start = 12.dp))
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A label with a two- or three-way switch on the same line. [selected] null = unknown (nothing lit). */
@Composable
fun <T> InlineChoice(label: String, options: List<Pair<T, String>>, selected: T?, enabled: Boolean = true, help: String? = null, onSelect: (T) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
            Text(label)
            if (help != null) Hint(help)
        }
        Spacer(Modifier.width(12.dp))
        Segmented(options, selected, enabled = enabled, onSelect = onSelect)
    }
}

// -- controls --------------------------------------------------------------------

@Composable
private fun ButtonLabel(text: String) {
    Text(text.uppercase(), style = MaterialTheme.typography.labelLarge, maxLines = 1)
}

/** The one action a screen is waiting for. Accent fill; use at most one in view. */
@Composable
fun PrimaryButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Button(onClick, modifier, enabled, colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = OnAccent)) { ButtonLabel(text) }
}

/** Every other action: a hairline outline. */
@Composable
fun QuietButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val line = if (enabled) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.outlineVariant
    OutlinedButton(onClick, modifier, enabled, border = BorderStroke(1.dp, line)) { ButtonLabel(text) }
}

@Composable
fun LinkButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    TextButton(onClick, modifier, enabled) { ButtonLabel(text) }
}

/** A pill that is either lit (ink) or not. */
@Composable
fun Chip(label: String, selected: Boolean, enabled: Boolean = true, role: Role = Role.RadioButton, onClick: () -> Unit) {
    val ink = MaterialTheme.colorScheme.onSurface
    Box(
        Modifier
            .height(36.dp)
            .defaultMinSize(minWidth = 40.dp)
            .alpha(if (enabled) 1f else 0.38f)
            .clip(CircleShape)
            .background(if (selected) ink else Color.Transparent)
            .border(1.dp, if (selected) ink else MaterialTheme.colorScheme.outline, CircleShape)
            .selectable(selected = selected, enabled = enabled, role = role, onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) MaterialTheme.colorScheme.inverseOnSurface else ink,
            maxLines = 1,
        )
    }
}

/** One choice from a row of chips that scrolls sideways when it is long. */
@Composable
fun <T> ChoiceChips(options: List<Pair<T, String>>, selected: T?, modifier: Modifier = Modifier, enabled: Boolean = true, onSelect: (T) -> Unit) {
    Row(modifier.horizontalScroll(rememberScrollState()).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (value, text) -> Chip(text, value == selected, enabled) { onSelect(value) } }
    }
}

/** A segmented switch: one hairline pill, the chosen segment in ink. [fill] stretches it across the width. */
@Composable
fun <T> Segmented(
    options: List<Pair<T, String>>,
    selected: T?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    fill: Boolean = false,
    onSelect: (T) -> Unit,
) {
    val ink = MaterialTheme.colorScheme.onSurface
    Row(
        modifier
            .height(40.dp)
            .alpha(if (enabled) 1f else 0.38f)
            .clip(CircleShape)
            .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
            .padding(3.dp)
            .selectableGroup(),
    ) {
        options.forEach { (value, text) ->
            val on = value == selected
            Box(
                Modifier
                    .then(if (fill) Modifier.weight(1f) else Modifier)
                    .fillMaxHeight()
                    .defaultMinSize(minWidth = 48.dp)
                    .clip(CircleShape)
                    .background(if (on) ink else Color.Transparent)
                    .selectable(selected = on, enabled = enabled, role = Role.RadioButton) { onSelect(value) }
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text.uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (on) MaterialTheme.colorScheme.inverseOnSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}
