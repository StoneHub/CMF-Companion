package dev.cmfopen.companion

import android.content.Context
import android.text.format.DateFormat
import dev.cmfopen.protocol.Payloads
import dev.cmfopen.protocol.Payloads.ButtonFunction
import dev.cmfopen.protocol.Session
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Watch settings, with the watch as the source of truth (layouts from Nothing X for the D399 at
 * firmware 1.0.1.77, unverified on the wire). Settings are read from the watch when a settings
 * screen is shown, and written only when the user changes one while connected. Nothing is sent on
 * connect. A value that couldn't be read stays null ("unknown") and can still be set.
 *
 * Time format and goals have no known read: they are sent only when changed, and [Prefs] keeps
 * what was last sent so the screen can show it.
 */
class WatchSettings(private val context: Context, private val prefs: Prefs, private val watch: WatchManager) {
    /** What the watch last reported (or what was last written to it). null = unknown. */
    data class Values(
        val heartRate: Boolean? = null,
        val hrIntervalMin: Int? = null,
        val spo2: Boolean? = null,
        val stress: Boolean? = null,
        val sleep: Boolean? = null,
        val alerts: Payloads.HealthAlerts? = null,
        val stand: Payloads.Reminder? = null,
        val water: Payloads.Reminder? = null,
        val wristRaise: Boolean? = null,
        val dnd: Boolean? = null,
        val dndSchedule: Payloads.DndSchedule? = null,
        val workoutDetection: Boolean? = null,
        val callReminder: Boolean? = null,
        val alarms: List<Payloads.Alarm>? = null,
        val crown: List<ButtonFunction>? = null,
        val quickGestures: Boolean? = null,
        val rotate: List<ButtonFunction>? = null,
        val shake: List<ButtonFunction>? = null,
    )

    data class State(val values: Values = Values(), val reading: Boolean = false, val note: String? = null)

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    /** One exchange at a time: several settings share a reply opcode (e.g. the health switches). */
    private val lock = Mutex()

    private fun update(f: (Values) -> Values) = _state.update { it.copy(values = f(it.values)) }

    /** Read [what] from the watch; null (logged) if it doesn't answer or the reply doesn't parse. */
    private suspend fun <T> readOne(s: Session, what: String, block: suspend (Session) -> T?): T? = try {
        block(s).also { if (it == null) DebugLog.warn("read $what: reply didn't parse") }
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        DebugLog.warn("read $what: ${e.message}")
        null
    }

    private fun read(group: String, block: suspend (Session) -> Unit) {
        if (!watch.connected) return
        watch.scope.launch {
            lock.withLock {
                _state.update { it.copy(reading = true, note = null) }
                watch.withSession("read $group settings", block)
                _state.update { it.copy(reading = false) }
            }
        }
    }

    fun refreshHealth() = read("health") { s ->
        update { it.copy(heartRate = null, hrIntervalMin = null, spo2 = null, stress = null, sleep = null, alerts = null, stand = null, water = null) }
        val hr = readOne(s, "heart rate switch") { it.healthSwitch(Payloads.Monitor.HEART_RATE) }
        val interval = readOne(s, "heart rate interval") { it.heartRateInterval() }
        val spo2 = readOne(s, "SpO2 switch") { it.healthSwitch(Payloads.Monitor.SPO2) }
        val stress = readOne(s, "stress switch") { it.healthSwitch(Payloads.Monitor.STRESS) }
        val sleep = readOne(s, "sleep monitoring") { it.sleepMonitoring() }
        update { it.copy(heartRate = hr, hrIntervalMin = interval, spo2 = spo2, stress = stress, sleep = sleep) }
        val alerts = readOne(s, "health alerts") { it.healthAlerts() }
        val stand = readOne(s, "stand reminder") { it.standReminder() }
        val water = readOne(s, "water reminder") { it.waterReminder() }
        update { it.copy(alerts = alerts, stand = stand, water = water) }
    }

    fun refreshWatch() = read("watch") { s ->
        update { it.copy(wristRaise = null, dnd = null, dndSchedule = null, workoutDetection = null, callReminder = null, alarms = null, crown = null, quickGestures = null, rotate = null, shake = null) }
        val wrist = readOne(s, "raise to wake") { it.wakeOnWristRaise() }
        val dnd = readOne(s, "do not disturb") { it.dnd() }
        val sched = readOne(s, "DND schedule") { it.dndSchedule() }
        val workout = readOne(s, "workout detection") { it.workoutDetection() }
        val call = readOne(s, "call reminder") { it.callReminder() }
        update { it.copy(wristRaise = wrist, dnd = dnd, dndSchedule = sched, workoutDetection = workout, callReminder = call) }
        val alarms = readOne(s, "alarms") { it.alarms() }
        update { it.copy(alarms = alarms) }
        val crown = readOne(s, "crown shortcut") { it.buttonFunctions(Payloads.Button.CROWN).ifEmpty { null } }
        val gestures = readOne(s, "quick gestures") { it.quickGestures() }
        val rotate = readOne(s, "rotate gesture") { it.buttonFunctions(Payloads.Button.ROTATE_WRIST).ifEmpty { null } }
        val shake = readOne(s, "shake gesture") { it.buttonFunctions(Payloads.Button.SHAKE).ifEmpty { null } }
        update { it.copy(crown = crown, quickGestures = gestures, rotate = rotate, shake = shake) }
    }

    /**
     * Write one setting, if connected. [apply] records the new value locally once it's sent (the
     * watch doesn't confirm most writes; Refresh reads it back).
     */
    private fun write(what: String, apply: (Values) -> Values = { it }, block: suspend (Session) -> Unit) {
        if (!watch.connected) {
            _state.update { it.copy(note = "Connect the watch to change settings.") }
            return
        }
        watch.scope.launch {
            lock.withLock {
                val ok = watch.withSession("set $what") { block(it); true } ?: false
                if (ok) update(apply)
                _state.update { it.copy(note = if (ok) null else "Couldn't set $what (see Settings > Log).") }
            }
        }
    }

    fun setHealthSwitch(type: Int, on: Boolean) = write("health switch $type", {
        when (type) {
            Payloads.Monitor.HEART_RATE -> it.copy(heartRate = on)
            Payloads.Monitor.SPO2 -> it.copy(spo2 = on)
            Payloads.Monitor.STRESS -> it.copy(stress = on)
            else -> it
        }
    }) { it.setHealthSwitch(type, on) }

    fun setHeartRateInterval(min: Int) = write("heart rate interval", { it.copy(hrIntervalMin = min) }) { it.setHeartRateInterval(min) }
    fun setSleepMonitoring(on: Boolean) = write("sleep monitoring", { it.copy(sleep = on) }) { it.setSleepMonitoring(on) }
    fun setAlerts(a: Payloads.HealthAlerts) = write("health alerts", { it.copy(alerts = a) }) { it.setHealthAlerts(a) }
    fun setStandReminder(r: Payloads.Reminder) = write("stand reminder", { it.copy(stand = r) }) { it.setStandReminder(r) }
    fun setWaterReminder(r: Payloads.Reminder) = write("water reminder", { it.copy(water = r) }) { it.setWaterReminder(r) }
    fun setWristRaise(on: Boolean) = write("raise to wake", { it.copy(wristRaise = on) }) { it.setWakeOnWristRaise(on) }
    fun setDnd(on: Boolean) = write("do not disturb", { it.copy(dnd = on) }) { it.setDnd(on) }
    fun setDndSchedule(sch: Payloads.DndSchedule) = write("DND schedule", { it.copy(dndSchedule = sch) }) { it.setDndSchedule(sch) }
    fun setWorkoutDetection(on: Boolean) = write("workout detection", { it.copy(workoutDetection = on) }) { it.setWorkoutDetection(on) }
    fun setCallReminder(on: Boolean) = write("call reminder", { it.copy(callReminder = on) }) { it.setCallReminder(on) }
    fun setQuickGestures(on: Boolean) = write("quick gestures", { it.copy(quickGestures = on) }) { it.setQuickGestures(on) }
    fun setAlarms(list: List<Payloads.Alarm>) = write("alarms", { it.copy(alarms = list) }) { it.setAlarms(list) }

    /** Write all of one button's scene records. The watch's reply is optional: a missing one is logged, not an error. */
    fun setButton(records: List<ButtonFunction>) {
        val button = records.firstOrNull()?.button ?: return
        write("button ${"%02x".format(button)}", { v ->
            when (button) {
                Payloads.Button.CROWN -> v.copy(crown = records)
                Payloads.Button.ROTATE_WRIST -> v.copy(rotate = records)
                Payloads.Button.SHAKE -> v.copy(shake = records)
                else -> v
            }
        }) { s ->
            try {
                s.setButtonFunctions(records)
            } catch (e: java.util.concurrent.TimeoutException) {
                DebugLog.warn("button functions sent; the watch didn't confirm (${e.message})")
            }
        }
    }

    // -- write-only settings (no known read) -----------------------------------------------

    fun setTimeFormat(f: Prefs.TimeFormat) = write("time format") {
        it.setTimeFormat(twelveHour = twelveHour(f))
        prefs.timeFormat = f
    }

    fun setGoals(g: Payloads.Goals) = write("goals") {
        it.setGoals(g)
        prefs.goals = g
    }

    fun phoneUses24Hour(): Boolean = DateFormat.is24HourFormat(context)

    private fun twelveHour(f: Prefs.TimeFormat) = when (f) {
        Prefs.TimeFormat.PHONE -> !phoneUses24Hour()
        Prefs.TimeFormat.H12 -> true
        Prefs.TimeFormat.H24 -> false
    }
}
