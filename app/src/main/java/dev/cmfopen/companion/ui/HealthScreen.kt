package dev.cmfopen.companion.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.cmfopen.companion.CompanionApp
import dev.cmfopen.companion.WatchManager.Phase
import dev.cmfopen.companion.health.HealthConnectWriter

@Composable
fun HealthScreen(modifier: Modifier, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val app = CompanionApp.instance
    val health = app.watch.health
    val status by health.status.collectAsStateWithLifecycle()
    @Suppress("UNUSED_VARIABLE") val v by health.settingsVersion.collectAsStateWithLifecycle()
    val watchState by app.watch.state.collectAsStateWithLifecycle()
    val connected = watchState.phase == Phase.CONNECTED

    var sdkStatus by remember { mutableIntStateOf(health.writer.sdkStatus()) }
    var granted by remember { mutableStateOf<Set<String>>(emptySet()) }
    var refresh by remember { mutableIntStateOf(0) }
    LaunchedEffect(refresh) {
        sdkStatus = health.writer.sdkStatus()
        granted = runCatching { health.writer.granted() }.getOrDefault(emptySet())
    }

    val wanted = HealthConnectWriter.permissions(health.distanceAndCalories)
    val required = wanted - HealthConnectWriter.PERM_ROUTE
    val hasRequired = granted.containsAll(required)
    val askPermissions = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { got ->
        granted = got
        refresh++
        if (got.containsAll(required)) health.autoSync = true
    }

    SubScreen(Route.HEALTH.title, modifier, onBack) {
        Section("Health Connect") {
            when (sdkStatus) {
                HealthConnectClient.SDK_AVAILABLE -> {
                    Telemetry("Access", if (hasRequired) "Allowed" else "Needs permission")
                    Hint("Watch data goes to Health Connect on this phone. Google Health reads it from there: open its Connections and turn on Health Connect.")
                    if (hasRequired && HealthConnectWriter.PERM_ROUTE !in granted) Hint("Workout routes are off. Allow \"exercise routes\" in Health Connect to include GPS tracks.")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!hasRequired) PrimaryButton("Allow") { askPermissions.launch(wanted) }
                        QuietButton("Open Health Connect") {
                            runCatching { ctx.startActivity(Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS)) }
                        }
                    }
                }
                HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> {
                    Text("Health Connect needs to be installed or updated.")
                    PrimaryButton("Get Health Connect") {
                        val uri = Uri.parse("market://details?id=com.google.android.apps.healthdata&url=healthconnect%3A%2F%2Fonboarding")
                        try {
                            ctx.startActivity(Intent(Intent.ACTION_VIEW, uri).setPackage("com.android.vending"))
                        } catch (_: ActivityNotFoundException) {
                            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=com.google.android.apps.healthdata")))
                        }
                    }
                }
                else -> Text("Health Connect isn't available on this phone.")
            }
        }

        Section("Sync") {
            ToggleRow(
                "Sync automatically",
                health.autoSync,
                help = "Pulls new data from the watch while it's connected, at most this often. Uses the existing connection; no extra wakeups.",
            ) { on ->
                if (on && !hasRequired && sdkStatus == HealthConnectClient.SDK_AVAILABLE) askPermissions.launch(wanted)
                else health.autoSync = on
            }
            ChoiceChips(listOf(30 to "30 min", 60 to "1 hour", 180 to "3 hours", 360 to "6 hours"), health.intervalMin) { health.intervalMin = it }
            HorizontalDivider()
            Row(verticalAlignment = Alignment.CenterVertically) {
                val last = if (status.lastFetchMs == 0L) "Never" else DateUtils.getRelativeTimeSpanString(status.lastFetchMs).toString()
                Telemetry("Last sync", last, Modifier.weight(1f))
                // One accent action in view: Allow comes first while access is missing.
                val label = if (status.running) "Syncing" else "Sync now"
                if (hasRequired) PrimaryButton(label, enabled = !status.running && connected) { health.syncNow() }
                else QuietButton(label, enabled = !status.running && connected) { health.syncNow() }
            }
            if (!connected) Hint("Connect the watch to sync.")
            status.lastResult?.let { Hint(it) }
            if (status.pending > 0) Hint("${status.pending} record batch(es) waiting on the phone for Health Connect.")
        }

        Section("What gets sent") {
            Hint("Steps, heart rate, resting heart rate, blood oxygen (SpO2), sleep with stages, and workouts with GPS routes.")
            ToggleRow(
                "Distance and calories",
                health.distanceAndCalories,
                help = "Off by default: the watch's units for these aren't confirmed yet. Compare the numbers below with the watch's own screen first.",
            ) { on ->
                health.distanceAndCalories = on
                if (on && sdkStatus == HealthConnectClient.SDK_AVAILABLE) askPermissions.launch(HealthConnectWriter.permissions(true))
            }
            status.today?.let { t ->
                val at = DateUtils.formatDateTime(ctx, t.tsS * 1000, DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_DATE)
                MonoLabel("Watch totals · $at")
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    Telemetry("Steps", "${t.stepsTotal}")
                    Telemetry("Distance", "${t.distanceRaw}")
                    Telemetry("Calories", "${t.caloriesRaw}")
                }
                Hint("Distance and calories are the watch's raw numbers, sent as metres and kcal.")
            } ?: Hint("Watch totals appear here after the first sync.")
        }

        WatchHealthSettingsSections()
    }
}
