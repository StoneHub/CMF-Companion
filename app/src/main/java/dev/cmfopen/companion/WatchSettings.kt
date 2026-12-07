package dev.cmfopen.companion

import android.content.Context
import android.text.format.DateFormat
import dev.cmfopen.protocol.Session
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Watch settings Companion can set (encodings from Gadgetbridge's CMF Watch Pro support, unverified
 * on the Watch 3 Pro). A setting is sent only after the user sets it here: right away, and again on
 * every connect. Settings never touched in Companion are never sent, so the watch keeps its own.
 *
 * Alarms are the exception: they are sent only when saved, never on connect, because the wearer can
 * change them on the watch and nothing reads them back, so a resend would undo those changes.
 */
class WatchSettings(private val context: Context, private val prefs: Prefs, private val watch: WatchManager) {
    enum class Item { HEART_RATE, SPO2, STRESS, HEALTH_ALERTS, WATER_REMINDER, STAND_REMINDER, WRIST_RAISE, TIME_FORMAT, GOALS, ALARMS }

    /** One write at a time, in order, like the unit writes. */
    private val writes = Mutex()

    /** Re-send everything the user has set, except alarms. Called on connect. */
    fun pushStored() = launch(Item.entries - Item.ALARMS)

    /** Send one setting now (after the user changes it). Kept for the next connect if not connected. */
    fun push(item: Item) = launch(listOf(item))

    private fun launch(items: List<Item>) {
        watch.scope.launch {
            writes.withLock {
                for (item in items) {
                    val sent = watch.withSession("setting ${item.name.lowercase()}") { send(it, item) } ?: false
                    // The watch doesn't acknowledge these; leave a gap so a burst on connect doesn't overrun it.
                    if (sent) delay(GAP_MS)
                }
            }
        }
    }

    /** True if something was sent (the user has set this item). */
    private suspend fun send(s: Session, item: Item): Boolean {
        when (item) {
            Item.HEART_RATE -> s.setHeartRateMonitoring(prefs.heartRateMonitoring ?: return false)
            Item.SPO2 -> s.setSpo2Monitoring(prefs.spo2Monitoring ?: return false)
            Item.STRESS -> s.setStressMonitoring(prefs.stressMonitoring ?: return false)
            Item.HEALTH_ALERTS -> s.setHealthAlerts(prefs.healthAlerts ?: return false)
            Item.WATER_REMINDER -> s.setWaterReminder(prefs.waterReminder ?: return false)
            Item.STAND_REMINDER -> s.setStandReminder(prefs.standReminder ?: return false)
            Item.WRIST_RAISE -> s.setWakeOnWristRaise(prefs.wakeOnWristRaise ?: return false)
            Item.TIME_FORMAT -> s.setTimeFormat(twelveHour = twelveHour(prefs.timeFormat ?: return false))
            Item.GOALS -> s.setGoals(prefs.goals ?: return false)
            Item.ALARMS -> s.setAlarms(prefs.alarms ?: return false)
        }
        return true
    }

    fun phoneUses24Hour(): Boolean = DateFormat.is24HourFormat(context)

    private fun twelveHour(f: Prefs.TimeFormat) = when (f) {
        Prefs.TimeFormat.PHONE -> !phoneUses24Hour()
        Prefs.TimeFormat.H12 -> true
        Prefs.TimeFormat.H24 -> false
    }

    private companion object {
        const val GAP_MS = 150L
    }
}
