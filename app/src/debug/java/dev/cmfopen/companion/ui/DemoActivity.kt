package dev.cmfopen.companion.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.cmfopen.companion.WatchManager
import dev.cmfopen.companion.WatchManager.Phase
import dev.cmfopen.companion.health.HealthSync
import dev.cmfopen.companion.media.MediaBridge
import dev.cmfopen.companion.weather.WeatherSync
import dev.cmfopen.protocol.Payloads

/**
 * Debug builds only. Draws the screens that need a connected watch, with sample data, so they can
 * be looked at and photographed without one:
 *
 *     adb shell am start -n dev.cmfopen.companion/.ui.DemoActivity --es screen dashboard
 *
 * screen: dashboard (default), connecting, ringing, faces, faces-pick, faces-upload.
 */
class DemoActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val screen = intent.getStringExtra("screen") ?: "dashboard"
        val faces = screen.startsWith("faces")
        setContent {
            CompanionTheme {
                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    bottomBar = { BottomBar(if (faces) Tab.FACES else Tab.WATCH) {} },
                ) { padding ->
                    Column(
                        Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (faces) Faces(facesUi(screen), FacesActions(), link = Link.LIVE)
                        else Dashboard(dashboardUi(screen), DashboardActions()) {
                            IconButton(onClick = {}) { Icon(Icons.Filled.MoreVert, contentDescription = null) }
                        }
                    }
                }
            }
        }
    }

    private fun dashboardUi(screen: String): DashboardUi {
        val now = System.currentTimeMillis()
        val connected = WatchManager.State(Phase.CONNECTED, firmware = "1.0.1.77", battery = 87, timeSyncedAt = now - 4 * 60_000)
        return DashboardUi(
            name = "CMF Watch 3 Pro",
            state = if (screen == "connecting") WatchManager.State(Phase.CONNECTING) else connected,
            ringing = screen == "ringing",
            nowPlaying = MediaBridge.NowPlaying("Windowlicker", "Aphex Twin", playing = true),
            weather = WeatherSync.Report("Lisbon", 22, "Partly cloudy", now - 12 * 60_000),
            fahrenheit = true,
            health = HealthSync.Status(lastFetchMs = now - 38 * 60_000),
            healthAuto = true,
            runningApp = if (screen == "ringing") "Pomodoro" else null,
        )
    }

    private fun facesUi(screen: String) = FacesUi(
        connected = true,
        dials = listOf(
            Payloads.Dial(1001, 1, false), Payloads.Dial(1002, 1, true), Payloads.Dial(1003, 2, false),
            Payloads.Dial(1004, 2, false), Payloads.Dial(2001, 3, false),
        ),
        progress = if (screen == "faces-upload") 0.62f else null,
        note = if (screen == "faces-upload") "Sending 148 KB" else null,
        picking = screen == "faces-pick",
    )
}
