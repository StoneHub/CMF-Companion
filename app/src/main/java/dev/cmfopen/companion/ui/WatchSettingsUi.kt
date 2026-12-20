package dev.cmfopen.companion.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.cmfopen.companion.CompanionApp
import dev.cmfopen.companion.Prefs
import dev.cmfopen.companion.WatchManager.Phase
import dev.cmfopen.companion.WatchSettings
import dev.cmfopen.protocol.Payloads
import dev.cmfopen.protocol.Payloads.Action
import dev.cmfopen.protocol.Payloads.ButtonFunction
import dev.cmfopen.protocol.Payloads.Scene

// Watch settings, read from the watch and written only when changed (see WatchSettings). Layouts
// come from the Nothing X app; a null value means the watch didn't answer ("unknown").

// -- shared pieces -----------------------------------------------------------------

private val ON_OFF = listOf(true to "On", false to "Off")

private fun <T> withCurrent(options: List<Pair<T, String>>, current: T?, label: (T) -> String): List<Pair<T, String>> =
    if (current == null || options.any { it.first == current }) options else options + (current to label(current))

/**
 * One setting with a few choices. Two short choices sit on the label's line; more go underneath
 * as chips. [selected] null = unknown: nothing is lit, and a connected watch that didn't answer
 * is marked "Unknown" under the label.
 */
@Composable
private fun <T> ChoiceRow(label: String, options: List<Pair<T, String>>, selected: T?, enabled: Boolean, help: String? = null, onSelect: (T) -> Unit) {
    val note = help ?: "Unknown".takeIf { selected == null && enabled }
    if (options.size <= 2) {
        InlineChoice(label, options, selected, enabled, note, onSelect)
        return
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label)
        if (note != null) Hint(note)
        ChoiceChips(options, selected, enabled = enabled, onSelect = onSelect)
    }
}

/** A label with a drop-down for long option lists. */
@Composable
private fun <T> Picker(label: String, options: List<Pair<T, String>>, selected: T?, enabled: Boolean, onSelect: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Box {
            QuietButton(options.firstOrNull { it.first == selected }?.second ?: "Unknown", enabled = enabled) { open = true }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                options.forEach { (value, text) ->
                    DropdownMenuItem(text = { Text(text) }, onClick = {
                        open = false
                        onSelect(value)
                    })
                }
            }
        }
    }
}

private fun hhmm(min: Int) = "%02d:%02d".format(min / 60, min % 60)

/** "7:30" or "07:30" -> minutes after midnight, or null. */
private fun parseHhmm(s: String): Int? {
    val m = Regex("""^\s*(\d{1,2}):(\d{2})\s*$""").find(s) ?: return null
    val h = m.groupValues[1].toInt()
    val min = m.groupValues[2].toInt()
    return if (h in 0..23 && min in 0..59) h * 60 + min else null
}

@Composable
private fun NumberField(label: String, value: String, enabled: Boolean, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { v -> onChange(v.filter { it.isDigit() }.take(6)) },
        label = { Text(label) },
        singleLine = true,
        enabled = enabled,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun TimeFields(fromLabel: String, from: String, toLabel: String, to: String, enabled: Boolean, onFrom: (String) -> Unit, onTo: (String) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(from, onFrom, label = { Text(fromLabel) }, singleLine = true, enabled = enabled, modifier = Modifier.weight(1f))
        OutlinedTextField(to, onTo, label = { Text(toLabel) }, singleLine = true, enabled = enabled, modifier = Modifier.weight(1f))
    }
}

/** Connection state, read status and a Refresh button, shown at the top of a settings group. */
@Composable
private fun ReadStatus(st: WatchSettings.State, connected: Boolean, onRefresh: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Hint(
            when {
                !connected -> "Connect the watch to change these."
                st.reading -> "Reading from the watch"
                else -> "As the watch reports them. Unknown means it didn't answer; you can still set it."
            },
            Modifier.weight(1f),
        )
        LinkButton("Refresh", enabled = connected && !st.reading, onClick = onRefresh)
    }
    st.note?.let { Hint(it) }
}

@Composable
private fun connectedNow(): Boolean {
    val watchState by CompanionApp.instance.watch.state.collectAsStateWithLifecycle()
    return watchState.phase == Phase.CONNECTED
}

/** Reads the Display, Alarms and Controls settings whenever one of those screens meets a connected watch. */
@Composable
fun ReadWatchSettingsWhenConnected() {
    val settings = CompanionApp.instance.watch.settings
    val connected = connectedNow()
    LaunchedEffect(connected) { if (connected) settings.refreshWatch() }
}

// -- health screen ---------------------------------------------------------------

@Composable
fun WatchHealthSettingsSections() {
    val app = CompanionApp.instance
    val settings = app.watch.settings
    val st by settings.state.collectAsStateWithLifecycle()
    val connected = connectedNow()
    LaunchedEffect(connected) { if (connected) settings.refreshHealth() }
    val v = st.values

    Section("Monitoring on the watch") {
        ReadStatus(st, connected) { settings.refreshHealth() }
        ChoiceRow("Heart rate (all day)", ON_OFF, v.heartRate, connected) { settings.setHealthSwitch(Payloads.Monitor.HEART_RATE, it) }
        ChoiceRow(
            "Measure heart rate every",
            withCurrent(Payloads.HR_INTERVALS_MIN.map { it to "$it min" }, v.hrIntervalMin) { "$it min" },
            v.hrIntervalMin,
            connected,
        ) { settings.setHeartRateInterval(it) }
        ChoiceRow("Blood oxygen (all day)", ON_OFF, v.spo2, connected) { settings.setHealthSwitch(Payloads.Monitor.SPO2, it) }
        ChoiceRow("Stress (all day)", ON_OFF, v.stress, connected) { settings.setHealthSwitch(Payloads.Monitor.STRESS, it) }
        ChoiceRow("Sleep monitoring", ON_OFF, v.sleep, connected) { settings.setSleepMonitoring(it) }
    }

    Section("Alerts on the watch") {
        val a = v.alerts
        Hint("The alerts are sent together. If they couldn't be read, ones you haven't picked are sent as off.")
        fun set(change: (Payloads.HealthAlerts) -> Payloads.HealthAlerts) = settings.setAlerts(change(a ?: Payloads.HealthAlerts()))
        fun opts(values: List<Int>, current: Int?) = withCurrent(listOf(0 to "Off") + values.map { it to "$it" }, current) { "$it" }
        ChoiceRow("High heart rate", opts((100..150 step 10).toList(), a?.hrHigh), a?.hrHigh, connected) { x -> set { it.copy(hrHigh = x) } }
        ChoiceRow("High heart rate during activity", opts((155..205 step 10).toList(), a?.hrActiveHigh), a?.hrActiveHigh, connected) { x -> set { it.copy(hrActiveHigh = x) } }
        ChoiceRow("Low heart rate", opts(listOf(40, 45, 50), a?.hrLow), a?.hrLow, connected) { x -> set { it.copy(hrLow = x) } }
        ChoiceRow("Low blood oxygen (%)", opts(listOf(80, 85, 90), a?.spo2Low), a?.spo2Low, connected) { x -> set { it.copy(spo2Low = x) } }
        ChoiceRow("High stress", ON_OFF, a?.stress, connected) { x -> set { it.copy(stress = x) } }
    }

    Section("Reminders") {
        ReminderEditor("Water reminder", v.water, connected) { settings.setWaterReminder(it) }
        HorizontalDivider()
        ReminderEditor("Stand reminder", v.stand, connected) { settings.setStandReminder(it) }
    }

    Section("Daily goals") {
        GoalsEditor(app.prefs.goals, connected) { settings.setGoals(it) }
    }
}

@Composable
private fun ReminderEditor(title: String, current: Payloads.Reminder?, connected: Boolean, onSave: (Payloads.Reminder) -> Unit) {
    val start = current ?: Payloads.Reminder(enabled = false)
    var on by remember(current) { mutableStateOf(current?.enabled) }
    var interval by remember(current) { mutableStateOf(start.intervalMin.toString()) }
    var quiet by remember(current) { mutableStateOf(start.quiet) }
    var quietStart by remember(current) { mutableStateOf(hhmm(start.quietStartMin)) }
    var quietEnd by remember(current) { mutableStateOf(hhmm(start.quietEndMin)) }
    var activeStart by remember(current) { mutableStateOf(hhmm(start.activeStartMin)) }
    var activeEnd by remember(current) { mutableStateOf(hhmm(start.activeEndMin)) }
    var error by remember(current) { mutableStateOf<String?>(null) }

    ChoiceRow(title, ON_OFF, on, connected) { on = it }
    NumberField("Every (minutes, up to $REMINDER_MAX_MIN)", interval, connected) { interval = it }
    TimeFields("Active from", activeStart, "Until", activeEnd, connected, { activeStart = it }, { activeEnd = it })
    ToggleRow("Lunch break", quiet, "No reminders between these times.") { quiet = it }
    if (quiet) TimeFields("From (HH:MM)", quietStart, "To (HH:MM)", quietEnd, connected, { quietStart = it }, { quietEnd = it })
    QuietButton("Send ${title.lowercase()}", enabled = connected) {
        val enabled = on
        val min = interval.toIntOrNull()
        val times = listOf(quietStart, quietEnd, activeStart, activeEnd).map(::parseHhmm)
        error = when {
            enabled == null -> "Pick On or Off first."
            min == null || min !in 1..REMINDER_MAX_MIN -> "Minutes must be 1 to $REMINDER_MAX_MIN."
            times.any { it == null } -> "Times must look like 08:00."
            else -> null
        }
        if (error == null && enabled != null && min != null) {
            onSave(Payloads.Reminder(enabled, min, quiet, times[0]!!, times[1]!!, times[2]!!, times[3]!!))
        }
    }
    error?.let { Hint(it) }
}

/** Gadgetbridge's limit for the older reminder protocol; Nothing X's own limit isn't known. */
private const val REMINDER_MAX_MIN = 180

@Composable
private fun GoalsEditor(current: Payloads.Goals?, connected: Boolean, onSave: (Payloads.Goals) -> Unit) {
    var steps by remember(current) { mutableStateOf(current?.steps?.toString() ?: "") }
    var distance by remember(current) { mutableStateOf(current?.distanceM?.toString() ?: "") }
    var calories by remember(current) { mutableStateOf(current?.calories?.toString() ?: "") }
    var active by remember(current) { mutableStateOf(current?.activeMinutes?.toString() ?: "30") }
    var error by remember(current) { mutableStateOf<String?>(null) }

    Hint(
        if (current == null) "The watch can't report its goals. Nothing has been sent from Companion yet."
        else "The watch can't report its goals; these are what Companion last sent.",
    )
    NumberField("Steps", steps, connected) { steps = it }
    NumberField("Distance (metres)", distance, connected) { distance = it }
    NumberField("Calories (kcal)", calories, connected) { calories = it }
    NumberField("Active minutes", active, connected) { active = it }
    QuietButton("Send goals", enabled = connected) {
        val g = listOf(steps, distance, calories, active).map { it.toIntOrNull() }
        if (g.any { it == null || it <= 0 }) {
            error = "Each goal must be more than 0."
        } else {
            error = null
            onSave(Payloads.Goals(g[0]!!, g[1]!!, g[2]!!, g[3]!!, standHours = current?.standHours ?: 12))
        }
    }
    error?.let { Hint(it) }
}

// -- display screen --------------------------------------------------------------

@Composable
fun WatchDisplaySettingsSection() {
    val app = CompanionApp.instance
    val prefs = app.prefs
    val settings = app.watch.settings
    val st by settings.state.collectAsStateWithLifecycle()
    val version by prefs.version.collectAsStateWithLifecycle()
    val connected = connectedNow()
    val v = st.values

    Section("Watch") {
        ReadStatus(st, connected) { settings.refreshWatch() }
        ChoiceRow("Raise wrist to wake", ON_OFF, v.wristRaise, connected) { settings.setWristRaise(it) }
        ChoiceRow("Workout auto-detection", ON_OFF, v.workoutDetection, connected) { settings.setWorkoutDetection(it) }
        ChoiceRow("Vibrate for incoming calls", ON_OFF, v.callReminder, connected) { settings.setCallReminder(it) }
        HorizontalDivider()
        val phone = if (settings.phoneUses24Hour()) "24h" else "12h"
        ChoiceRow(
            "Time format",
            listOf(Prefs.TimeFormat.PHONE to "Phone ($phone)", Prefs.TimeFormat.H12 to "12-hour", Prefs.TimeFormat.H24 to "24-hour"),
            if (version >= 0) prefs.timeFormat else null,
            connected,
            help = "The watch can't report this; the choice shown is what Companion last sent.",
        ) { settings.setTimeFormat(it) }
    }
    Section("Do not disturb") {
        ChoiceRow("Do not disturb", ON_OFF, v.dnd, connected) { settings.setDnd(it) }
        HorizontalDivider()
        DndScheduleEditor(v.dndSchedule, v.dnd, connected) { settings.setDndSchedule(it) }
    }
}

@Composable
private fun DndScheduleEditor(current: Payloads.DndSchedule?, dndOn: Boolean?, connected: Boolean, onSave: (Payloads.DndSchedule) -> Unit) {
    val start = current ?: Payloads.DndSchedule(alwaysOn = dndOn ?: false, scheduled = false)
    var scheduled by remember(current) { mutableStateOf(current?.scheduled) }
    var from by remember(current) { mutableStateOf(hhmm(start.startMin)) }
    var to by remember(current) { mutableStateOf(hhmm(start.endMin)) }
    var error by remember(current) { mutableStateOf<String?>(null) }

    ChoiceRow("On a schedule", ON_OFF, scheduled, connected) { scheduled = it }
    TimeFields("From (HH:MM)", from, "To (HH:MM)", to, connected, { from = it }, { to = it })
    QuietButton("Send schedule", enabled = connected) {
        val s = scheduled
        val a = parseHhmm(from)
        val b = parseHhmm(to)
        error = when {
            s == null -> "Pick On or Off first."
            a == null || b == null -> "Times must look like 22:00."
            else -> null
        }
        if (error == null && s != null && a != null && b != null) {
            onSave(Payloads.DndSchedule(alwaysOn = current?.alwaysOn ?: dndOn ?: false, scheduled = s, startMin = a, endMin = b))
        }
    }
    error?.let { Hint(it) }
}

private val DAYS = listOf(
    Payloads.Days.MON to "M", Payloads.Days.TUE to "T", Payloads.Days.WED to "W", Payloads.Days.THU to "T",
    Payloads.Days.FRI to "F", Payloads.Days.SAT to "S", Payloads.Days.SUN to "S",
)

/** Editable copy of one alarm; the time and snooze are text until sent. */
private class AlarmDraft(a: Payloads.Alarm) {
    var time by mutableStateOf(hhmm(a.hour * 60 + a.minute))
    var enabled by mutableStateOf(a.enabled)
    var days by mutableIntStateOf(a.days)
    var label by mutableStateOf(a.label)
    var snooze by mutableStateOf(a.snooze)
    var snoozeMin by mutableStateOf(a.snoozeMin.toString())
}

@Composable
fun WatchAlarmsSection() {
    val settings = CompanionApp.instance.watch.settings
    val st by settings.state.collectAsStateWithLifecycle()
    val connected = connectedNow()
    val current = st.values.alarms
    val drafts = remember(current) { mutableStateListOf<AlarmDraft>().apply { addAll((current ?: emptyList()).map(::AlarmDraft)) } }
    var note by remember(current) { mutableStateOf<String?>(null) }

    Section("Alarms") {
        Hint(
            when {
                st.reading -> "Reading alarms from the watch"
                current == null -> "Couldn't read the watch's alarms. Sending replaces every alarm on it."
                else -> "The watch's alarms. Send replaces the whole list."
            },
        )
        drafts.forEachIndexed { i, d ->
            if (i > 0) HorizontalDivider()
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(d.time, { d.time = it }, label = { Text("Time (HH:MM)") }, singleLine = true, modifier = Modifier.weight(1f))
                Switch(checked = d.enabled, onCheckedChange = { d.enabled = it })
                LinkButton("Remove") { drafts.removeAt(i) }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                DAYS.forEach { (bit, text) ->
                    Chip(text, selected = (d.days and bit) != 0, role = Role.Checkbox) { d.days = d.days xor bit }
                }
            }
            Hint(if (d.days == Payloads.Days.ONCE) "No days picked: rings once." else "Repeats on the days picked.")
            OutlinedTextField(
                d.label,
                { d.label = it.take(Payloads.ALARM_LABEL_CHARS) },
                label = { Text("Label") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            ToggleRow("Snooze", d.snooze) { d.snooze = it }
            if (d.snooze) NumberField("Snooze minutes", d.snoozeMin, true) { d.snoozeMin = it }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QuietButton("Add alarm", enabled = drafts.size < Payloads.ALARMS_MAX) { drafts += AlarmDraft(Payloads.Alarm(7, 0)) }
            QuietButton("Send alarms", enabled = connected) {
                val times = drafts.map { parseHhmm(it.time) }
                val snoozes = drafts.map { if (it.snooze) it.snoozeMin.toIntOrNull() else 10 }
                note = when {
                    times.any { it == null } -> "Each time must look like 07:30."
                    snoozes.any { it == null || it !in 1..60 } -> "Snooze minutes must be 1 to 60."
                    else -> null
                }
                if (note != null) return@QuietButton
                settings.setAlarms(drafts.mapIndexed { i, d ->
                    val m = times[i]!!
                    Payloads.Alarm(m / 60, m % 60, d.enabled, d.days, d.label.trim(), d.snooze, snoozes[i]!!)
                })
            }
        }
        if (!connected) Hint("Connect the watch to send alarms.")
        note?.let { Hint(it) }
    }
}

// -- buttons and gestures ------------------------------------------------------------

private val ACTION_LABELS = mapOf(
    Action.NONE to "Nothing", Action.AI_RECORDING to "AI recording", Action.CHATGPT to "ChatGPT",
    Action.VOICE_ASSISTANT to "Voice assistant", Action.WEATHER to "Weather", Action.START_SPORT to "Start a workout",
    Action.START_RECORD_TIME to "Start stopwatch", Action.HEART_RATE to "Heart rate", Action.STRESS to "Stress",
    Action.SPO2 to "Blood oxygen", Action.CALCULATOR to "Calculator", Action.CAMERA to "Phone camera",
    Action.PLAY_NEWS to "Essential News", Action.STOPWATCH to "Open stopwatch", Action.AI_COACH to "AI coach",
    Action.MUSIC to "Music", Action.MESSAGES to "Messages", Action.EXERCISE_LIST to "Workout list",
    Action.CALL_NONE to "Nothing", Action.ANSWER_OR_HANG_UP to "Answer / hang up", Action.REJECT_CALL to "Reject call",
    Action.IGNORE_CALL to "Ignore call", Action.MUSIC_NONE to "Nothing", Action.PLAY_PAUSE to "Play / pause",
    Action.PREVIOUS to "Previous track", Action.NEXT to "Next track", Action.VOLUME_UP to "Volume up",
    Action.VOLUME_DOWN to "Volume down", Action.EXERCISE_NONE to "Nothing", Action.EXERCISE_ACTION to "Workout action",
    Action.CAMERA_NONE to "Nothing", Action.TAKE_PHOTO to "Take photo",
)

private fun actionLabel(a: Int) = ACTION_LABELS[a] ?: "Action %X".format(a)

// Start a workout needs a sport id from the watch's sport list, which Companion doesn't read yet,
// so it is left out of the choices (but shown if the watch already uses it).
private val CROWN_NORMAL = listOf(
    Action.NONE, Action.AI_RECORDING, Action.CHATGPT, Action.VOICE_ASSISTANT, Action.WEATHER, Action.START_RECORD_TIME,
    Action.HEART_RATE, Action.STRESS, Action.SPO2, Action.CALCULATOR, Action.CAMERA, Action.PLAY_NEWS, Action.STOPWATCH,
    Action.AI_COACH, Action.MUSIC,
)
private val CALL_ACTIONS = listOf(Action.CALL_NONE, Action.ANSWER_OR_HANG_UP, Action.REJECT_CALL)
private val MUSIC_ACTIONS = listOf(Action.MUSIC_NONE, Action.PLAY_PAUSE, Action.PREVIOUS, Action.NEXT, Action.VOLUME_UP, Action.VOLUME_DOWN)

/** CrownShortcutType targets per scene. */
private val CROWN_SCENES = listOf(
    Triple(Scene.NORMAL, "On the watch face", CROWN_NORMAL),
    Triple(Scene.CALL, "During a call", CALL_ACTIONS),
    Triple(Scene.MUSIC, "While music plays", MUSIC_ACTIONS),
)

/** QuickGesturesType targets per scene. */
private val GESTURE_SCENES = listOf(
    Triple(Scene.NORMAL, "Normally", CROWN_NORMAL + listOf(Action.MESSAGES, Action.EXERCISE_LIST)),
    Triple(Scene.CALL, "During a call", CALL_ACTIONS + Action.IGNORE_CALL),
    Triple(Scene.MUSIC, "While music plays", MUSIC_ACTIONS),
    Triple(Scene.EXERCISE, "During a workout", listOf(Action.EXERCISE_NONE, Action.EXERCISE_ACTION)),
    Triple(Scene.CAMERA, "In the camera", listOf(Action.CAMERA_NONE, Action.TAKE_PHOTO)),
)

/**
 * One record per scene for [button], with [scene] set to [action]. Other scenes keep what the watch
 * reported (with their parameter), or "nothing" if unknown. Nothing X always sends every scene.
 */
private fun buttonRecords(button: Int, scenes: List<Scene>, current: List<ButtonFunction>?, scene: Scene, action: Int): List<ButtonFunction> =
    scenes.map { sc ->
        val old = current?.firstOrNull { it.scene == sc }
        val a = if (sc == scene) action else old?.action ?: sc.base
        ButtonFunction(button, sc, a, if (old != null && old.action == a) old.param else 0)
    }

@Composable
private fun ButtonPickers(
    button: Int,
    scenes: List<Triple<Scene, String, List<Int>>>,
    current: List<ButtonFunction>?,
    enabled: Boolean,
    onSet: (List<ButtonFunction>) -> Unit,
) {
    scenes.forEach { (scene, label, actions) ->
        val now = current?.firstOrNull { it.scene == scene }?.action
        Picker(label, withCurrent(actions.map { it to actionLabel(it) }, now, ::actionLabel), now, enabled) { a ->
            onSet(buttonRecords(button, scenes.map { it.first }, current, scene, a))
        }
    }
}

@Composable
fun ButtonsAndGesturesSection() {
    val settings = CompanionApp.instance.watch.settings
    val st by settings.state.collectAsStateWithLifecycle()
    val connected = connectedNow()
    val v = st.values

    if (!connected) Hint("Connect the watch to change these.")
    Section("Double-press the crown") {
        if (v.crown == null) Hint("Unknown: the watch didn't report its crown shortcut. Changing one sets all three.")
        ButtonPickers(Payloads.Button.CROWN, CROWN_SCENES, v.crown, connected) { settings.setButton(it) }
    }
    Section("Wrist gestures") {
        ChoiceRow("Quick gestures", ON_OFF, v.quickGestures, connected) { settings.setQuickGestures(it) }
    }
    Section("Rotate your wrist") {
        if (v.rotate == null) Hint("Unknown: changing one sets all five.")
        ButtonPickers(Payloads.Button.ROTATE_WRIST, GESTURE_SCENES, v.rotate, connected) { settings.setButton(it) }
    }
    Section("Shake your wrist") {
        if (v.shake == null) Hint("Unknown: changing one sets all five.")
        ButtonPickers(Payloads.Button.SHAKE, GESTURE_SCENES, v.shake, connected) { settings.setButton(it) }
    }
}
