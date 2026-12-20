package dev.cmfopen.companion.ui

import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.cmfopen.companion.CompanionApp
import dev.cmfopen.companion.WatchManager
import dev.cmfopen.companion.WatchManager.Phase
import dev.cmfopen.companion.health.HealthSync
import dev.cmfopen.companion.media.MediaBridge
import dev.cmfopen.companion.weather.WeatherSync
import java.util.Date
import kotlin.math.roundToInt

/*
 * The Watch tab: is it connected, how is it doing, and the three things you reach for (find the
 * watch, ring the phone, set the clock). Under that, what the phone is feeding it right now.
 * Everything you set once lives in Settings.
 */

/** Everything the dashboard shows, so it can be drawn without a watch (see the debug DemoActivity). */
internal data class DashboardUi(
    val name: String,
    val state: WatchManager.State,
    val ringing: Boolean = false,
    val nowPlaying: MediaBridge.NowPlaying? = null,
    val mirrorMedia: Boolean = true,
    val weather: WeatherSync.Report? = null,
    val weatherOn: Boolean = true,
    val fahrenheit: Boolean = false,
    val health: HealthSync.Status = HealthSync.Status(),
    val healthAuto: Boolean = false,
    val runningApp: String? = null,
)

internal class DashboardActions(
    val connect: () -> Unit = {},
    val pairAgain: () -> Unit = {},
    val findWatch: () -> Unit = {},
    val ringPhone: () -> Unit = {},
    val syncTime: () -> Unit = {},
    val open: (Route) -> Unit = {},
    val openApps: () -> Unit = {},
)

@Composable
fun WatchScreen(modifier: Modifier, open: (Route) -> Unit, openApps: () -> Unit) {
    val app = CompanionApp.instance
    val prefs = app.prefs
    val watch = app.watch
    val state by watch.state.collectAsStateWithLifecycle()
    val version by prefs.version.collectAsStateWithLifecycle()
    val healthVersion by watch.health.settingsVersion.collectAsStateWithLifecycle()
    val ringing by watch.ringer.ringing.collectAsStateWithLifecycle()
    val nowPlaying by watch.media.nowPlaying.collectAsStateWithLifecycle()
    val weather by watch.weather.report.collectAsStateWithLifecycle()
    val health by watch.health.status.collectAsStateWithLifecycle()
    val running by watch.apps.running.collectAsStateWithLifecycle()
    val setup = rememberSetupItems()

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Prefs aren't Compose state; reading `version` recomposes when a watch is chosen or forgotten.
        val address = if (version >= 0) prefs.deviceAddress else null
        if (address == null) {
            Onboarding(setup) { device, name -> watch.select(device, name) }
            return@Column
        }
        val name = prefs.deviceName ?: "CMF Watch"
        val ui = DashboardUi(
            name = name,
            state = state,
            ringing = ringing,
            nowPlaying = nowPlaying,
            mirrorMedia = prefs.mirrorMedia,
            weather = weather,
            weatherOn = prefs.weatherEnabled,
            fahrenheit = prefs.useFahrenheit,
            health = health,
            healthAuto = if (healthVersion >= 0) watch.health.autoSync else false,
            runningApp = running?.name,
        )
        val actions = DashboardActions(
            connect = { watch.start() },
            pairAgain = { watch.pairAgain() },
            findWatch = { watch.findWatch() },
            ringPhone = { watch.ringer.toggle() },
            syncTime = { watch.syncTime() },
            open = open,
            openApps = openApps,
        )
        Dashboard(ui, actions, setup = { MissingSetupCard(setup) }) { LinkMenu(state, name, address) }
    }
}

@Composable
internal fun ColumnScope.Dashboard(
    ui: DashboardUi,
    a: DashboardActions,
    link: Link = linkOf(ui.state.phase),
    setup: @Composable () -> Unit = {},
    menu: @Composable () -> Unit = {},
) {
    ScreenHeader("Watch", link = link)
    WatchPanel(ui, a, menu)
    setup()
    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        NowPlayingTile(ui, Modifier.weight(1f).fillMaxHeight()) { a.open(Route.MUSIC) }
        WeatherTile(ui, Modifier.weight(1f).fillMaxHeight()) { a.open(Route.WEATHER) }
    }
    Panel(padding = PaddingValues(horizontal = 16.dp), spacing = 0.dp) {
        NavRow("Health sync", value = healthValue(ui)) { a.open(Route.HEALTH) }
        HorizontalDivider()
        NavRow("Watch app", value = ui.runningApp ?: "None", onClick = a.openApps)
    }
}

// -- the watch panel -------------------------------------------------------------

@Composable
private fun WatchPanel(ui: DashboardUi, a: DashboardActions, menu: @Composable () -> Unit) {
    val s = ui.state
    val live = s.phase == Phase.CONNECTED
    // The ring only runs while something is happening now, not while waiting out a retry.
    val busy = linkOf(s.phase) == Link.BUSY
    val ctx = LocalContext.current

    Panel(padding = PaddingValues(start = 16.dp, top = 8.dp, end = 4.dp, bottom = 16.dp), grid = true) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                MonoLabel(ui.name, color = MaterialTheme.colorScheme.onSurface)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LinkDot(linkOf(s.phase))
                    MonoLabel(statusText(s))
                }
            }
            menu()
        }
        Column(Modifier.padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                DotRing(battery = if (live) s.battery else null, charging = live && s.charging, spinning = busy)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Telemetry("Power", if (!live) "--" else if (s.charging) "Charging" else "On battery")
                    Telemetry("Firmware", s.firmware?.takeIf { live } ?: "--")
                    Telemetry("Clock", s.timeSyncedAt?.takeIf { live }?.let { "Set ${DateFormat.getTimeFormat(ctx).format(Date(it))}" } ?: "--")
                }
            }
            when (s.phase) {
                Phase.CONNECTED -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    QuickAction(Icons.Outlined.Vibration, "Find watch", Modifier.weight(1f), onClick = a.findWatch)
                    QuickAction(
                        Icons.Outlined.NotificationsActive, if (ui.ringing) "Stop ring" else "Ring phone", Modifier.weight(1f),
                        active = ui.ringing, onClick = a.ringPhone,
                    )
                    QuickAction(Icons.Outlined.Schedule, "Set clock", Modifier.weight(1f), onClick = a.syncTime)
                }
                Phase.AWAITING_ACCEPT -> Callout("Tap the check mark on your watch to finish pairing.")
                Phase.NEEDS_PAIRING -> {
                    Callout("The watch no longer knows this phone. Pair again and accept on your wrist.")
                    PrimaryButton("Pair again", Modifier.fillMaxWidth(), onClick = a.pairAgain)
                }
                Phase.WAITING_RETRY -> {
                    Callout("Move the watch closer, and check that Nothing X isn't running.")
                    QuietButton("Try now", Modifier.fillMaxWidth(), onClick = a.connect)
                }
                Phase.IDLE -> PrimaryButton("Connect", Modifier.fillMaxWidth(), onClick = a.connect)
                Phase.CONNECTING, Phase.PAIRING -> {}
            }
            if (!live) s.error?.let { Hint(it) }
        }
    }
}

@Composable
private fun Callout(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
}

/** A square key: icon over a caption. [active] fills it with the accent (the phone is ringing). */
@Composable
private fun QuickAction(icon: ImageVector, label: String, modifier: Modifier = Modifier, active: Boolean = false, onClick: () -> Unit) {
    val shape = MaterialTheme.shapes.medium
    val content = if (active) OnAccent else MaterialTheme.colorScheme.onSurface
    Column(
        modifier
            .height(64.dp)
            .clip(shape)
            .background(if (active) Accent else MaterialTheme.colorScheme.surface)
            .border(1.dp, if (active) Accent else MaterialTheme.colorScheme.outline, shape)
            .clickable(role = Role.Button, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
    ) {
        Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(20.dp))
        Text(label.uppercase(), style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, letterSpacing = 1.sp), color = content, maxLines = 1)
    }
}

// -- what the phone is feeding the watch -------------------------------------------

@Composable
private fun Tile(label: String, modifier: Modifier, onClick: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Panel(modifier, padding = PaddingValues(start = 14.dp, top = 12.dp, end = 8.dp, bottom = 14.dp), spacing = 6.dp, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MonoLabel(label, Modifier.weight(1f))
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp),
            )
        }
        content()
    }
}

@Composable
private fun NowPlayingTile(ui: DashboardUi, modifier: Modifier, onClick: () -> Unit) {
    Tile("Now playing", modifier, onClick) {
        val np = ui.nowPlaying
        when {
            !ui.mirrorMedia -> Idle("Off", "Not sent to the watch")
            np == null -> Idle(null, "Nothing playing")
            else -> {
                Text(np.title, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 20.sp)
                if (np.artist.isNotBlank()) Hint(np.artist, maxLines = 1)
                MonoLabel(if (np.playing) "Playing" else "Paused", color = MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

@Composable
private fun WeatherTile(ui: DashboardUi, modifier: Modifier, onClick: () -> Unit) {
    Tile("Weather", modifier, onClick) {
        val w = ui.weather
        when {
            !ui.weatherOn -> Idle("Off", "Not sent to the watch")
            w == null -> Idle(null, "No forecast yet")
            else -> {
                DotText("${temperature(w.tempC, ui.fahrenheit)}°")
                Text(w.description, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Hint("${w.place} · ${DateUtils.getRelativeTimeSpanString(w.at)}", maxLines = 1)
            }
        }
    }
}

/** A tile with nothing to show: [reading] in dots when there is a word for it (Off), a dash when there is no data. */
@Composable
private fun Idle(reading: String?, why: String) {
    val grey = MaterialTheme.colorScheme.onSurfaceVariant
    if (reading != null) DotText(reading, color = grey)
    else Text("--", fontFamily = FontFamily.Monospace, fontSize = 24.sp, lineHeight = 28.sp, color = grey)
    Hint(why)
}

internal fun temperature(tempC: Int, fahrenheit: Boolean) = if (fahrenheit) (tempC * 9 / 5.0 + 32).roundToInt() else tempC

private fun healthValue(ui: DashboardUi): String = when {
    ui.health.running -> "Syncing"
    !ui.healthAuto && ui.health.lastFetchMs == 0L -> "Off"
    ui.health.lastFetchMs == 0L -> "Not yet"
    else -> DateUtils.getRelativeTimeSpanString(ui.health.lastFetchMs, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE).toString()
}
