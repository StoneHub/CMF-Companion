package dev.cmfopen.companion.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.cmfopen.companion.CompanionApp
import dev.cmfopen.companion.Prefs
import dev.cmfopen.companion.WatchSettings.Item
import dev.cmfopen.protocol.Payloads

// Watch settings whose encodings come from Gadgetbridge's CMF Watch Pro support. Each one is sent
// only once it is set here (see WatchSettings); "not set" rows show no selection.

private const val UNSET_HINT = "Settings you pick are sent now and on every connect. Ones you haven't picked stay as the watch has them."

/** A label and a row of chips; [selected] null means not set in Companion. */
@Composable
private fun <T> ChoiceRow(label: String, options: List<Pair<T, String>>, selected: T?, help: String? = null, onSelect: (T) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Text(label)
        if (help != null) Hint(help)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (value, text) ->
                FilterChip(selected = value == selected, onClick = { onSelect(value) }, label = { Text(text) })
            }
        }
    }
}

private val ON_OFF = listOf(true to "On", false to "Off")

private fun hhmm(min: Int) = "%02d:%02d".format(min / 60, min % 60)

/** "7:30" or "07:30" -> minutes after midnight, or null. */
private fun parseHhmm(s: String): Int? {
    val m = Regex("""^\s*(\d{1,2}):(\d{2})\s*$""").find(s) ?: return null
    val h = m.groupValues[1].toInt()
    val min = m.groupValues[2].toInt()
    return if (h in 0..23 && min in 0..59) h * 60 + min else null
}

@Composable
private fun NumberField(label: String, value: String, modifier: Modifier = Modifier, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { v -> onChange(v.filter { it.isDigit() }.take(6)) },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier,
    )
}

// -- health tab ------------------------------------------------------------------

@Composable
fun WatchHealthSettingsSections() {
    val app = CompanionApp.instance
    val prefs = app.prefs
    val settings = app.watch.settings
    val version by prefs.version.collectAsStateWithLifecycle()

    Section("Watch health monitoring") {
        if (version < 0) return@Section // recompose on settings changes
        Hint(UNSET_HINT)
        ChoiceRow("Heart rate (all day)", ON_OFF, prefs.heartRateMonitoring, "Smart monitoring in the background.") {
            prefs.heartRateMonitoring = it
            settings.push(Item.HEART_RATE)
        }
        ChoiceRow("Blood oxygen (all day)", ON_OFF, prefs.spo2Monitoring) {
            prefs.spo2Monitoring = it
            settings.push(Item.SPO2)
        }
        ChoiceRow("Stress", ON_OFF, prefs.stressMonitoring) {
            prefs.stressMonitoring = it
            settings.push(Item.STRESS)
        }
    }

    Section("Watch health alerts") {
        if (version < 0) return@Section
        val alerts = prefs.healthAlerts
        Hint("The four alerts are sent together. Once you pick one, any you haven't picked are sent as off.")
        fun update(change: (Payloads.HealthAlerts) -> Payloads.HealthAlerts) {
            prefs.healthAlerts = change(alerts ?: Payloads.HealthAlerts())
            settings.push(Item.HEALTH_ALERTS)
        }
        ChoiceRow("High heart rate", listOf(0 to "Off") + (100..150 step 10).map { it to "$it" }, alerts?.hrHigh) { v -> update { it.copy(hrHigh = v) } }
        ChoiceRow("High heart rate during activity", listOf(0 to "Off") + (155..205 step 10).map { it to "$it" }, alerts?.hrActiveHigh) { v -> update { it.copy(hrActiveHigh = v) } }
        ChoiceRow("Low heart rate", listOf(0 to "Off", 40 to "40", 45 to "45", 50 to "50"), alerts?.hrLow) { v -> update { it.copy(hrLow = v) } }
        ChoiceRow("Low blood oxygen (%)", listOf(0 to "Off", 80 to "80", 85 to "85", 90 to "90"), alerts?.spo2Low) { v -> update { it.copy(spo2Low = v) } }
    }

    Section("Watch reminders") {
        if (version < 0) return@Section
        ReminderEditor("Water reminder", prefs.waterReminder) {
            prefs.waterReminder = it
            settings.push(Item.WATER_REMINDER)
        }
        HorizontalDivider()
        ReminderEditor("Stand reminder", prefs.standReminder) {
            prefs.standReminder = it
            settings.push(Item.STAND_REMINDER)
        }
    }

    Section("Daily goals on the watch") {
        if (version < 0) return@Section
        GoalsEditor(prefs.goals) {
            prefs.goals = it
            settings.push(Item.GOALS)
        }
    }
}

@Composable
private fun ReminderEditor(title: String, current: Payloads.Reminder?, onSave: (Payloads.Reminder) -> Unit) {
    val start = current ?: Payloads.Reminder(enabled = false)
    var on by remember(current) { mutableStateOf(current?.enabled) }
    var interval by remember(current) { mutableStateOf(start.intervalMin.toString()) }
    var quiet by remember(current) { mutableStateOf(start.quiet) }
    var quietStart by remember(current) { mutableStateOf(hhmm(start.quietStartMin)) }
    var quietEnd by remember(current) { mutableStateOf(hhmm(start.quietEndMin)) }
    var error by remember(current) { mutableStateOf<String?>(null) }

    ChoiceRow(title, ON_OFF, on) { on = it }
    NumberField("Every (minutes, up to ${Payloads.REMINDER_INTERVAL_MAX})", interval, Modifier.fillMaxWidth()) { interval = it }
    ToggleRow("Quiet hours", quiet, "No reminders between these times.") { quiet = it }
    if (quiet) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(quietStart, { quietStart = it }, label = { Text("From (HH:MM)") }, singleLine = true, modifier = Modifier.weight(1f))
            OutlinedTextField(quietEnd, { quietEnd = it }, label = { Text("To (HH:MM)") }, singleLine = true, modifier = Modifier.weight(1f))
        }
    }
    OutlinedButton(onClick = {
        val enabled = on
        val min = interval.toIntOrNull()
        val qs = parseHhmm(quietStart)
        val qe = parseHhmm(quietEnd)
        error = when {
            enabled == null -> "Pick On or Off first."
            min == null || min !in 0..Payloads.REMINDER_INTERVAL_MAX -> "Minutes must be 0 to ${Payloads.REMINDER_INTERVAL_MAX}."
            quiet && (qs == null || qe == null) -> "Quiet hours must look like 22:00."
            else -> null
        }
        if (error == null && enabled != null && min != null) {
            onSave(Payloads.Reminder(enabled, min, quiet, qs ?: start.quietStartMin, qe ?: start.quietEndMin))
        }
    }) { Text("Send ${title.lowercase()}") }
    error?.let { Hint(it) }
}

@Composable
private fun GoalsEditor(current: Payloads.Goals?, onSave: (Payloads.Goals) -> Unit) {
    var steps by remember(current) { mutableStateOf(current?.steps?.toString() ?: "") }
    var distance by remember(current) { mutableStateOf(current?.distanceM?.toString() ?: "") }
    var calories by remember(current) { mutableStateOf(current?.calories?.toString() ?: "") }
    var error by remember(current) { mutableStateOf<String?>(null) }

    if (current == null) Hint("Not set from Companion; the watch keeps its own goals.")
    NumberField("Steps", steps, Modifier.fillMaxWidth()) { steps = it }
    NumberField("Distance (metres)", distance, Modifier.fillMaxWidth()) { distance = it }
    NumberField("Calories (kcal)", calories, Modifier.fillMaxWidth()) { calories = it }
    OutlinedButton(onClick = {
        val g = listOf(steps, distance, calories).map { it.toIntOrNull() }
        if (g.any { it == null || it !in 1..Payloads.GOAL_MAX }) {
            error = "Each goal must be 1 to ${Payloads.GOAL_MAX}."
        } else {
            error = null
            onSave(Payloads.Goals(g[0]!!, g[1]!!, g[2]!!))
        }
    }) { Text("Send goals") }
    error?.let { Hint(it) }
}

// -- watch tab -------------------------------------------------------------------

@Composable
fun WatchDisplaySettingsSection() {
    val app = CompanionApp.instance
    val prefs = app.prefs
    val settings = app.watch.settings
    val version by prefs.version.collectAsStateWithLifecycle()

    Section("Watch settings") {
        if (version < 0) return@Section
        Hint(UNSET_HINT)
        ChoiceRow("Raise wrist to wake", ON_OFF, prefs.wakeOnWristRaise) {
            prefs.wakeOnWristRaise = it
            settings.push(Item.WRIST_RAISE)
        }
        val phone = if (settings.phoneUses24Hour()) "24-hour" else "12-hour"
        ChoiceRow(
            "Time format",
            listOf(Prefs.TimeFormat.PHONE to "Same as phone ($phone)", Prefs.TimeFormat.H12 to "12-hour", Prefs.TimeFormat.H24 to "24-hour"),
            prefs.timeFormat,
        ) {
            prefs.timeFormat = it
            settings.push(Item.TIME_FORMAT)
        }
    }
}

private val DAYS = listOf(
    Payloads.Days.MON to "M", Payloads.Days.TUE to "T", Payloads.Days.WED to "W", Payloads.Days.THU to "T",
    Payloads.Days.FRI to "F", Payloads.Days.SAT to "S", Payloads.Days.SUN to "S",
)

/** Editable copy of one alarm; the time is text until it is sent. */
private class AlarmDraft(a: Payloads.Alarm) {
    var time by mutableStateOf(hhmm(a.hour * 60 + a.minute))
    var enabled by mutableStateOf(a.enabled)
    var days by mutableIntStateOf(a.days)
    var label by mutableStateOf(a.label)
}

@Composable
fun WatchAlarmsSection() {
    val app = CompanionApp.instance
    val prefs = app.prefs
    val settings = app.watch.settings
    val drafts = remember { mutableStateListOf<AlarmDraft>().apply { addAll((prefs.alarms ?: emptyList()).map(::AlarmDraft)) } }
    var note by remember { mutableStateOf<String?>(null) }

    Section("Alarms") {
        Hint(
            "Sending replaces every alarm on the watch, including ones set on the watch itself. " +
                "Alarms are only sent when you tap Send, never on connect.",
        )
        drafts.forEachIndexed { i, d ->
            if (i > 0) HorizontalDivider()
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(d.time, { d.time = it }, label = { Text("Time (HH:MM)") }, singleLine = true, modifier = Modifier.weight(1f))
                Switch(checked = d.enabled, onCheckedChange = { d.enabled = it })
                TextButton(onClick = { drafts.removeAt(i) }) { Text("Remove") }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                DAYS.forEach { (bit, text) ->
                    FilterChip(selected = (d.days and bit) != 0, onClick = { d.days = d.days xor bit }, label = { Text(text) })
                }
            }
            Hint(if (d.days == Payloads.Days.ONCE) "No days picked: rings once." else "Repeats on the days picked.")
            OutlinedTextField(
                d.label,
                { d.label = it.take(Payloads.ALARM_LABEL_MAX) },
                label = { Text("Label (up to ${Payloads.ALARM_LABEL_MAX} letters)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(enabled = drafts.size < Payloads.ALARMS_MAX, onClick = {
                drafts += AlarmDraft(Payloads.Alarm(7, 0))
            }) { Text("Add alarm") }
            OutlinedButton(onClick = {
                val parsed = drafts.map { parseHhmm(it.time) }
                if (parsed.any { it == null }) {
                    note = "Each time must look like 07:30."
                    return@OutlinedButton
                }
                val list = drafts.mapIndexed { i, d ->
                    val m = parsed[i]!!
                    Payloads.Alarm(m / 60, m % 60, d.enabled, d.days, d.label.trim())
                }
                prefs.alarms = list
                settings.push(Item.ALARMS)
                note = if (app.watch.connected) "Sending ${list.size} alarm(s)." else "Saved. Connect the watch and tap Send again."
            }) { Text("Send alarms") }
        }
        note?.let { Hint(it) }
    }
}
