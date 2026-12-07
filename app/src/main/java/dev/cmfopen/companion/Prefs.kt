package dev.cmfopen.companion

import android.content.Context
import dev.cmfopen.protocol.Bytes
import dev.cmfopen.protocol.Payloads
import dev.cmfopen.protocol.WatchButton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/** App settings and per-watch auth keys, in app-private SharedPreferences. */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("companion", Context.MODE_PRIVATE)

    /** Bumped on every write so Compose screens can recompose. */
    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version.asStateFlow()

    private fun edit(block: android.content.SharedPreferences.Editor.() -> Unit) {
        sp.edit().apply(block).apply()
        _version.value++
    }

    var deviceAddress: String?
        get() = sp.getString("device_address", null)
        set(v) = edit { putString("device_address", v) }

    var deviceName: String?
        get() = sp.getString("device_name", null)
        set(v) = edit { putString("device_name", v) }

    fun authkey(address: String): ByteArray? = sp.getString("authkey_$address", null)?.let(Bytes::fromHex)
    fun setAuthkey(address: String, key: ByteArray?) = edit {
        if (key == null) remove("authkey_$address") else putString("authkey_$address", Bytes.hex(key))
    }

    /** Keep the connection alive in the background (foreground service). */
    var autoConnect: Boolean
        get() = sp.getBoolean("auto_connect", true)
        set(v) = edit { putBoolean("auto_connect", v) }

    // -- notifications ------------------------------------------------------

    var forwardNotifications: Boolean
        get() = sp.getBoolean("forward_notifications", true)
        set(v) = edit { putBoolean("forward_notifications", v) }

    /** true: only apps in [notifyApps] are forwarded. false: everything except [notifyApps]. */
    var notifyAllowlist: Boolean
        get() = sp.getBoolean("notify_allowlist", false)
        set(v) = edit { putBoolean("notify_allowlist", v) }

    var notifyApps: Set<String>
        get() = sp.getStringSet("notify_apps", DEFAULT_MUTED) ?: DEFAULT_MUTED
        set(v) = edit { putStringSet("notify_apps", v) }

    fun appForwarded(pkg: String) = if (notifyAllowlist) pkg in notifyApps else pkg !in notifyApps

    fun setAppForwarded(pkg: String, forwarded: Boolean) {
        val listed = if (notifyAllowlist) forwarded else !forwarded
        notifyApps = if (listed) notifyApps + pkg else notifyApps - pkg
    }

    /** Skip notifications while the phone screen is on and unlocked. */
    var skipWhenPhoneInUse: Boolean
        get() = sp.getBoolean("skip_in_use", false)
        set(v) = edit { putBoolean("skip_in_use", v) }

    // -- music -----------------------------------------------------------------

    var mirrorMedia: Boolean
        get() = sp.getBoolean("mirror_media", true)
        set(v) = edit { putBoolean("mirror_media", v) }

    /** Raw MUSIC_BUTTON code -> button, learned on the real watch. Defaults match the simulator. */
    var buttonCodes: Map<Int, WatchButton.Named>
        get() {
            val raw = sp.getString("button_codes", null) ?: return WatchButton.DEFAULT_CODES
            val o = JSONObject(raw)
            return o.keys().asSequence().mapNotNull { k ->
                WatchButton.Named.entries.firstOrNull { it.id == o.getString(k) }?.let { k.toInt() to it }
            }.toMap()
        }
        set(v) = edit { putString("button_codes", JSONObject(v.mapKeys { it.key.toString() }.mapValues { it.value.id }).toString()) }

    // -- weather ---------------------------------------------------------------

    var weatherEnabled: Boolean
        get() = sp.getBoolean("weather", true)
        set(v) = edit { putBoolean("weather", v) }

    /** City to use instead of the phone's location. Blank = use location. */
    var weatherCity: String
        get() = sp.getString("weather_city", "") ?: ""
        set(v) = edit { putString("weather_city", v.trim()) }

    // Existing installs used one setting for both units.
    private val legacyImperial: Boolean
        get() = sp.getBoolean("imperial", java.util.Locale.getDefault().country in setOf("US", "LR", "MM"))

    var useMiles: Boolean
        get() = sp.getBoolean("use_miles", legacyImperial)
        set(v) = edit { putBoolean("use_miles", v) }

    var useFahrenheit: Boolean
        get() = sp.getBoolean("use_fahrenheit", legacyImperial)
        set(v) = edit { putBoolean("use_fahrenheit", v) }

    // -- watch settings ------------------------------------------------------------
    // null = never set in Companion. Those are never sent, so the watch keeps its own value.

    private fun optBool(key: String): Boolean? = if (sp.contains(key)) sp.getBoolean(key, false) else null
    private fun setOptBool(key: String, v: Boolean?) = edit { if (v == null) remove(key) else putBoolean(key, v) }
    private fun optJson(key: String): String? = sp.getString(key, null)
    private fun setOptJson(key: String, v: String?) = edit { if (v == null) remove(key) else putString(key, v) }

    var heartRateMonitoring: Boolean?
        get() = optBool("watch_hr_monitoring")
        set(v) = setOptBool("watch_hr_monitoring", v)

    var spo2Monitoring: Boolean?
        get() = optBool("watch_spo2_monitoring")
        set(v) = setOptBool("watch_spo2_monitoring", v)

    var stressMonitoring: Boolean?
        get() = optBool("watch_stress_monitoring")
        set(v) = setOptBool("watch_stress_monitoring", v)

    var wakeOnWristRaise: Boolean?
        get() = optBool("watch_wrist_raise")
        set(v) = setOptBool("watch_wrist_raise", v)

    enum class TimeFormat { PHONE, H12, H24 }

    /** [TimeFormat.PHONE] follows the phone's 12/24-hour setting each time it is sent. */
    var timeFormat: TimeFormat?
        get() = optJson("watch_time_format")?.let { s -> TimeFormat.entries.firstOrNull { it.name == s } }
        set(v) = setOptJson("watch_time_format", v?.name)

    var healthAlerts: Payloads.HealthAlerts?
        get() = optJson("watch_health_alerts")?.let {
            val o = JSONObject(it)
            Payloads.HealthAlerts(o.optInt("low"), o.optInt("high"), o.optInt("activeHigh"), o.optInt("spo2Low"))
        }
        set(v) = setOptJson("watch_health_alerts", v?.let {
            JSONObject().put("low", it.hrLow).put("high", it.hrHigh).put("activeHigh", it.hrActiveHigh).put("spo2Low", it.spo2Low).toString()
        })

    var waterReminder: Payloads.Reminder?
        get() = optJson("watch_water_reminder")?.let(::reminderFrom)
        set(v) = setOptJson("watch_water_reminder", v?.let(::reminderJson))

    var standReminder: Payloads.Reminder?
        get() = optJson("watch_stand_reminder")?.let(::reminderFrom)
        set(v) = setOptJson("watch_stand_reminder", v?.let(::reminderJson))

    private fun reminderJson(r: Payloads.Reminder) = JSONObject()
        .put("on", r.enabled).put("interval", r.intervalMin).put("quiet", r.quiet)
        .put("quietStart", r.quietStartMin).put("quietEnd", r.quietEndMin).toString()

    private fun reminderFrom(s: String): Payloads.Reminder {
        val o = JSONObject(s)
        return Payloads.Reminder(o.optBoolean("on"), o.optInt("interval", 60), o.optBoolean("quiet"), o.optInt("quietStart", 12 * 60), o.optInt("quietEnd", 14 * 60))
    }

    var goals: Payloads.Goals?
        get() = optJson("watch_goals")?.let {
            val o = JSONObject(it)
            Payloads.Goals(o.optInt("steps"), o.optInt("distanceM"), o.optInt("calories"))
        }
        set(v) = setOptJson("watch_goals", v?.let { JSONObject().put("steps", it.steps).put("distanceM", it.distanceM).put("calories", it.calories).toString() })

    var alarms: List<Payloads.Alarm>?
        get() = optJson("watch_alarms")?.let {
            val a = JSONArray(it)
            (0 until a.length()).map { i ->
                val o = a.getJSONObject(i)
                Payloads.Alarm(o.optInt("hour"), o.optInt("minute"), o.optBoolean("on", true), o.optInt("days"), o.optString("label"))
            }
        }
        set(v) = setOptJson("watch_alarms", v?.let { list ->
            JSONArray(list.map { JSONObject().put("hour", it.hour).put("minute", it.minute).put("on", it.enabled).put("days", it.days).put("label", it.label) }).toString()
        })

    // -- contacts --------------------------------------------------------------

    /** Send starred contacts to the watch (needs READ_CONTACTS). */
    var contactsEnabled: Boolean
        get() = sp.getBoolean("contacts", false)
        set(v) = edit { putBoolean("contacts", v) }

    // -- watch apps ------------------------------------------------------------

    var activeApp: String?
        get() = sp.getString("active_app", null)
        set(v) = edit { putString("active_app", v) }

    fun appSettings(id: String): JSONObject = JSONObject(sp.getString("app_settings_$id", "{}") ?: "{}")
    fun setAppSettings(id: String, v: JSONObject) = edit { putString("app_settings_$id", v.toString()) }

    fun appStorage(id: String): JSONObject = JSONObject(sp.getString("app_storage_$id", "{}") ?: "{}")
    fun setAppStorage(id: String, v: JSONObject) = edit { putString("app_storage_$id", v.toString()) }

    companion object {
        /** Muted by default in block-list mode: system chatter that would buzz the wrist all day. */
        val DEFAULT_MUTED = setOf(
            "android", "com.android.systemui", "com.android.providers.downloads", "com.google.android.gms",
            "com.android.vending", "com.google.android.apps.photos", "com.nothing.smartcenter",
        )
    }
}
