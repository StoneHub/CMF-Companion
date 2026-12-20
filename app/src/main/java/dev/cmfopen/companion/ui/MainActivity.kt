package dev.cmfopen.companion.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Watch
import androidx.compose.material.icons.outlined.Wallpaper
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.cmfopen.companion.CompanionApp
import dev.cmfopen.companion.WatchService

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { CompanionTheme { Root() } }
    }

    override fun onResume() {
        super.onResume()
        val app = CompanionApp.instance
        if (app.prefs.autoConnect) WatchService.start(this)
        app.watch.media.start()
    }
}

internal enum class Tab(val label: String, val icon: ImageVector) {
    WATCH("Watch", Icons.Outlined.Watch),
    ALERTS("Alerts", Icons.Outlined.NotificationsNone),
    FACES("Faces", Icons.Outlined.Wallpaper),
    APPS("Apps", Icons.Outlined.GridView),
    SETTINGS("Settings", Icons.Outlined.Tune),
}

/** Screens opened from the dashboard or from Settings. Titles are short: they are set in dots. */
enum class Route(val title: String) {
    DISPLAY("Display"),
    ALARMS("Alarms"),
    CONTROLS("Controls"),
    MUSIC("Music"),
    WEATHER("Weather"),
    CONTACTS("Contacts"),
    HEALTH("Health"),
    LOG("Log"),
    SPEAKER("Speaker"),
}

@Composable
private fun Root() {
    var tab by rememberSaveable { mutableStateOf(Tab.WATCH) }
    var route by rememberSaveable { mutableStateOf<Route?>(null) }
    BackHandler(enabled = route != null) { route = null }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            BottomBar(tab) {
                tab = it
                route = null
            }
        },
    ) { padding ->
        // The bar's inset is spent here, so the keyboard only adds what it covers beyond the bar.
        val m = Modifier.padding(padding).consumeWindowInsets(padding).imePadding()
        val open: (Route) -> Unit = { route = it }
        val back = { route = null }
        when (route) {
            null -> when (tab) {
                Tab.WATCH -> WatchScreen(m, open) { tab = Tab.APPS }
                Tab.ALERTS -> AlertsScreen(m)
                Tab.FACES -> FacesScreen(m)
                Tab.APPS -> AppsScreen(m)
                Tab.SETTINGS -> SettingsScreen(m, open)
            }
            Route.DISPLAY -> DisplayScreen(m, back)
            Route.ALARMS -> AlarmsScreen(m, back)
            Route.CONTROLS -> ControlsScreen(m, back)
            Route.MUSIC -> MusicScreen(m, back)
            Route.WEATHER -> WeatherScreen(m, back)
            Route.CONTACTS -> ContactsScreen(m, back)
            Route.HEALTH -> HealthScreen(m, back)
            Route.LOG -> LogScreen(m, back)
            Route.SPEAKER -> SpeakerScreen(m, back)
        }
    }
}

/** Five destinations under a hairline. The current one is ink with a dot under it; the rest are grey. */
@Composable
internal fun BottomBar(selected: Tab, onSelect: (Tab) -> Unit) {
    Column(Modifier.background(MaterialTheme.colorScheme.background)) {
        HorizontalDivider()
        Row(Modifier.fillMaxWidth().navigationBarsPadding().height(64.dp).selectableGroup()) {
            Tab.entries.forEach { t ->
                val on = t == selected
                val color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                Column(
                    Modifier.weight(1f).fillMaxHeight().selectable(selected = on, role = Role.Tab) { onSelect(t) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(t.icon, contentDescription = null, tint = color, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.height(4.dp))
                    Text(
                        t.label.uppercase(),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, letterSpacing = 1.sp),
                        color = color,
                        maxLines = 1,
                    )
                    Spacer(Modifier.height(4.dp))
                    StatusDot(if (on) color else Color.Transparent, size = 4.dp)
                }
            }
        }
    }
}
