package dev.cmfopen.companion.ui

import android.Manifest
import android.content.pm.PackageManager
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.cmfopen.companion.CompanionApp
import dev.cmfopen.companion.media.SpeakerCallService
import dev.cmfopen.companion.media.SpeakerExperiment
import kotlinx.coroutines.launch

/*
 * The Settings tab: an index of everything you set once, each on its own short screen. The
 * current state sits on the right of a row, so most of the time you never open it.
 */

@Composable
fun SettingsScreen(modifier: Modifier, open: (Route) -> Unit) {
    val ctx = LocalContext.current
    val app = CompanionApp.instance
    val prefs = app.prefs
    val version by prefs.version.collectAsStateWithLifecycle()
    val healthVersion by app.watch.health.settingsVersion.collectAsStateWithLifecycle()
    val weather by app.watch.weather.report.collectAsStateWithLifecycle()
    val settings by app.watch.settings.state.collectAsStateWithLifecycle()

    fun onOff(on: Boolean) = if (on) "On" else "Off"

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ScreenHeader("Settings")
        // Prefs aren't Compose state; reading the versions recomposes these rows after a change.
        if (version < 0 || healthVersion < 0) return@Column

        Group("On the watch") {
            NavRow("Display", "Wake, time format, do not disturb") { open(Route.DISPLAY) }
            HorizontalDivider()
            NavRow("Alarms", value = settings.values.alarms?.let { list -> "${list.count { it.enabled }} on" }) { open(Route.ALARMS) }
            HorizontalDivider()
            NavRow("Controls", "Crown shortcut and wrist gestures") { open(Route.CONTROLS) }
        }
        Group("From the phone") {
            NavRow("Music", value = onOff(prefs.mirrorMedia)) { open(Route.MUSIC) }
            HorizontalDivider()
            NavRow(
                "Weather",
                value = if (!prefs.weatherEnabled) "Off" else weather?.let { "${temperature(it.tempC, prefs.useFahrenheit)}° ${it.place}" } ?: "On",
            ) { open(Route.WEATHER) }
            HorizontalDivider()
            NavRow("Contacts", value = onOff(prefs.contactsEnabled && app.watch.contacts.permitted)) { open(Route.CONTACTS) }
            HorizontalDivider()
            NavRow("Health", "Health Connect, monitoring, reminders, goals", value = if (app.watch.health.autoSync) "Auto" else "Manual") { open(Route.HEALTH) }
        }
        Group("Developer") {
            NavRow("Log", "Every frame in and out") { open(Route.LOG) }
            HorizontalDivider()
            NavRow("Speaker", "Experiment: phone audio through the watch") { open(Route.SPEAKER) }
        }
        val versionName = remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "" }
        MonoLabel("CMF Companion $versionName · open source", Modifier.padding(top = 4.dp))
        Hint("Not affiliated with Nothing Technology Limited.")
    }
}

@Composable
private fun Group(title: String, content: @Composable () -> Unit) {
    Panel(padding = PaddingValues(start = 16.dp, top = 14.dp, end = 12.dp, bottom = 4.dp), spacing = 4.dp) {
        MonoLabel(title)
        content()
    }
}

// -- on the watch ----------------------------------------------------------------

@Composable
fun DisplayScreen(modifier: Modifier, onBack: () -> Unit) {
    SubScreen(Route.DISPLAY.title, modifier, onBack) {
        ReadWatchSettingsWhenConnected()
        WatchDisplaySettingsSection()
    }
}

@Composable
fun AlarmsScreen(modifier: Modifier, onBack: () -> Unit) {
    SubScreen(Route.ALARMS.title, modifier, onBack) {
        ReadWatchSettingsWhenConnected()
        WatchAlarmsSection()
    }
}

@Composable
fun ControlsScreen(modifier: Modifier, onBack: () -> Unit) {
    SubScreen(Route.CONTROLS.title, modifier, onBack) {
        ReadWatchSettingsWhenConnected()
        ButtonsAndGesturesSection()
    }
}

// -- music -----------------------------------------------------------------------

@Composable
fun MusicScreen(modifier: Modifier, onBack: () -> Unit) {
    val app = CompanionApp.instance
    val prefs = app.prefs
    val state by app.watch.state.collectAsStateWithLifecycle()
    val nowPlaying by app.watch.media.nowPlaying.collectAsStateWithLifecycle()
    SubScreen(Route.MUSIC.title, modifier, onBack) {
        Section("Now playing") {
            val np = nowPlaying
            if (np == null) Hint("Nothing playing on the phone.")
            else {
                Text(np.title)
                if (np.artist.isNotBlank()) Hint(np.artist)
                MonoLabel(if (np.playing) "Playing" else "Paused")
            }
        }
        Section("Music card") {
            ToggleRow("Show what's playing on the watch", prefs.mirrorMedia, "Any app: YouTube, podcasts, Spotify. The watch can play, skip and change volume.") {
                prefs.mirrorMedia = it
                if (it) app.watch.media.push(force = true)
            }
        }
        Section("Watch buttons") {
            Telemetry("Last button", state.lastButton ?: "None yet")
            Hint("If a button does the wrong thing, press it and read its code here or in the Log.")
        }
    }
}

// -- contacts --------------------------------------------------------------------

@Composable
fun ContactsScreen(modifier: Modifier, onBack: () -> Unit) {
    val app = CompanionApp.instance
    val prefs = app.prefs
    val sync = app.watch.contacts
    val scope = rememberCoroutineScope()
    val version by prefs.version.collectAsStateWithLifecycle()
    var note by remember { mutableStateOf<String?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        prefs.contactsEnabled = ok
        note = if (ok) null else "Contacts permission denied."
        if (ok) sync.syncSoon()
    }
    SubScreen(Route.CONTACTS.title, modifier, onBack) {
        Section("Favourites") {
            if (version < 0) return@Section // recompose on settings changes
            ToggleRow("Send favourite contacts", prefs.contactsEnabled && sync.permitted, "Starred contacts with a number, up to 20.") { on ->
                if (on && !sync.permitted) launcher.launch(Manifest.permission.READ_CONTACTS)
                else {
                    prefs.contactsEnabled = on
                    if (on) sync.syncSoon()
                }
            }
            if (prefs.contactsEnabled && sync.permitted) {
                QuietButton("Send now") {
                    scope.launch {
                        note = runCatching { "Sent ${sync.syncOnce()} contacts." }.getOrElse { "Failed: ${it.message}" }
                    }
                }
            }
            note?.let { Hint(it) }
        }
    }
}

// -- weather ---------------------------------------------------------------------

@Composable
fun WeatherScreen(modifier: Modifier, onBack: () -> Unit) {
    val app = CompanionApp.instance
    val prefs = app.prefs
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    val report by app.watch.weather.report.collectAsStateWithLifecycle()
    var city by remember { mutableStateOf(prefs.weatherCity) }
    var fahrenheit by remember { mutableStateOf(prefs.useFahrenheit) }
    var miles by remember { mutableStateOf(prefs.useMiles) }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var locationOk by remember { mutableStateOf(ctx.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) }
    val locationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        locationOk = ok
        if (ok) scope.launch { runCatching { app.watch.weather.syncOnce() } }
    }

    SubScreen(Route.WEATHER.title, modifier, onBack) {
        Section("Last forecast") {
            val r = report
            if (r == null) Hint("None yet. Forecasts come from Open-Meteo while the watch is connected.")
            else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                DotText("${temperature(r.tempC, fahrenheit)}°", pitch = 5.dp)
                Column {
                    Text(r.description)
                    Hint("${r.place} · ${DateUtils.getRelativeTimeSpanString(r.at)}")
                }
            }
        }
        Section("Forecast") {
            ToggleRow("Send weather to the watch", prefs.weatherEnabled, "Now, hourly and 7 days, refreshed every 30 minutes while connected.") { prefs.weatherEnabled = it }
            OutlinedTextField(
                value = city,
                onValueChange = { city = it },
                label = { Text("City") },
                placeholder = { Text("Blank uses the phone's location") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            if (city.isBlank() && !locationOk) {
                LinkButton("Allow location") { locationLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                QuietButton("Save and send", enabled = !busy) {
                    prefs.weatherCity = city
                    busy = true
                    scope.launch {
                        note = runCatching {
                            app.watch.weather.syncOnce()
                            if (app.watch.weather.last == null) "No location yet." else null
                        }.getOrElse { "Failed: ${it.message}" }
                        busy = false
                    }
                }
                if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            }
            note?.let { Hint(it) }
        }
        Section("Units on the watch") {
            InlineChoice("Temperature", listOf(false to "°C", true to "°F"), fahrenheit) {
                fahrenheit = it
                prefs.useFahrenheit = it
                app.watch.pushUnits()
            }
            HorizontalDivider()
            InlineChoice("Distance", listOf(false to "km", true to "mi"), miles) {
                miles = it
                prefs.useMiles = it
                app.watch.pushUnits()
            }
        }
    }
}

// -- speaker ---------------------------------------------------------------------

@Composable
fun SpeakerScreen(modifier: Modifier, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val exp = remember { SpeakerExperiment(ctx.applicationContext) }
    var on by remember { mutableStateOf(exp.on) }
    var callOn by remember { mutableStateOf(SpeakerCallService.current != null) }
    var note by remember { mutableStateOf<String?>(null) }
    SubScreen(Route.SPEAKER.title, modifier, onBack) {
        Section("Watch as speaker · experiment") {
            Hint("Plays phone audio through the watch's call link, so it sounds like a phone call. The watch must be connected for calls in Android's Bluetooth settings.")
            ToggleRow("Mode 1: open the call audio link", on, "Plain SCO link. Didn't work on Nov 24; kept for comparison.") {
                note = if (it) exp.start() else { exp.stop(); "Stopped." }
                on = exp.on
            }
            HorizontalDivider()
            ToggleRow("Mode 2: pretend phone call", callOn, "Starts a silent call so the watch switches into call audio.") {
                if (it) {
                    note = SpeakerCallService.start(ctx)
                    callOn = true
                } else {
                    SpeakerCallService.stop()
                    callOn = false
                    note = "Call ended."
                }
            }
            note?.let { Hint(it) }
        }
    }
}
