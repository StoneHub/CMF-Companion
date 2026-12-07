package dev.cmfopen.protocol

/**
 * Payload builders and parsers, byte-compatible with src/cmfkit/protocol/payloads.py.
 * Strings are UTF-8, byte-truncated to the field size and zero-padded, as the firmware reads them.
 */
object Payloads {
    val POLL = byteArrayOf(0xA5.toByte())

    const val NOTIFICATION_TITLE_MAX = 20
    const val NOTIFICATION_BODY_MAX = 128
    const val WEATHER_CITY_MAX = 32
    const val MUSIC_FIELD_MAX = 64
    const val CONTACT_NAME_MAX = 32
    const val CONTACT_PHONE_MAX = 25
    const val CONTACTS_MAX = 20

    /** Notification icon ids the firmware knows. Everything else shows the generic icon. */
    object Icons {
        const val WHATSAPP = 8
        const val TELEGRAM = 12
        const val INSTAGRAM = 18
        const val GMAIL = 27
        const val GENERIC = 0xFF
    }

    const val MUSIC_STOPPED = 0
    const val MUSIC_PAUSED = 1
    const val MUSIC_PLAYING = 2

    private fun nowS() = System.currentTimeMillis() / 1000

    fun timeSync(nowS: Long = nowS(), utcOffsetS: Int = java.util.TimeZone.getDefault().getOffset(nowS * 1000) / 1000): ByteArray =
        Bytes.concat(Bytes.u32be(nowS), Bytes.u32be(utcOffsetS * 1000))

    fun notification(title: String, body: String, icon: Int = Icons.GENERIC, whenS: Long = nowS()): ByteArray {
        val t = Bytes.clip(title, NOTIFICATION_TITLE_MAX)
        return Bytes.concat(
            byteArrayOf(icon.toByte(), 0), Bytes.u32be(whenS), byteArrayOf(t.size.toByte()), t,
            Bytes.clip(body, NOTIFICATION_BODY_MAX),
        )
    }

    data class Notification(val icon: Int, val title: String, val body: String)

    fun parseNotification(p: ByteArray): Notification {
        val tlen = p.u8(6)
        return Notification(p.u8(0), String(p, 7, tlen, Charsets.UTF_8), String(p, 7 + tlen, p.size - 7 - tlen, Charsets.UTF_8))
    }

    fun musicInfo(track: String, artist: String, state: Int = MUSIC_PLAYING, volume: Int = 8, volumeMax: Int = 16): ByteArray =
        Bytes.concat(byteArrayOf(state.toByte(), volume.toByte(), volumeMax.toByte()), Bytes.fixed(track, MUSIC_FIELD_MAX), Bytes.fixed(artist, MUSIC_FIELD_MAX))

    data class MusicInfo(val state: Int, val track: String, val artist: String)

    fun parseMusicInfo(p: ByteArray) = MusicInfo(p.u8(0), Bytes.str(p.copyOfRange(3, 67)), Bytes.str(p.copyOfRange(67, 131)))

    data class Contact(val name: String, val phone: String = "")

    fun contacts(entries: List<Contact>): ByteArray =
        Bytes.concat(*entries.take(CONTACTS_MAX).map { Bytes.concat(Bytes.fixed(it.name, CONTACT_NAME_MAX), Bytes.fixed(it.phone, CONTACT_PHONE_MAX)) }.toTypedArray())

    fun parseContacts(p: ByteArray): List<Contact> = (0..p.size - 57 step 57).map {
        Contact(Bytes.str(p.copyOfRange(it, it + 32)), Bytes.str(p.copyOfRange(it + 32, it + 57)))
    }

    private fun temp(c: Int) = ((c + 100).coerceIn(0, 255)).toByte()

    /** Watch weather icon ids (from Gadgetbridge's field-tested CMF support). */
    object Weather {
        const val NONE = 0
        const val SUNNY = 1
        const val CLOUDY = 2
        const val OVERCAST = 3
        const val SHOWERS = 4
        const val SNOW = 5
        const val FOG = 6
        const val THUNDER = 9
        const val SLEET = 14
        const val HOT = 19
        const val COLD = 20
        const val WIND = 21
        const val NIGHT_MOON = 22
        const val NIGHT_STARS = 23
        const val NIGHT_CLOUDY = 24
        const val HAZE = 25
        const val SUN_CLOUD = 26
    }

    /**
     * One day of the forecast. [tempC] is "now" for today; the watch ignores it for later days.
     * [aqi] is the US AQI, [uv] the UV index, [windKmh] is not shown by the watch.
     */
    data class WeatherDay(
        val condition: Int,
        val tempC: Int,
        val highC: Int,
        val lowC: Int,
        val humidity: Int = 0,
        val aqi: Int = 0,
        val uv: Int = 0,
        val windKmh: Int = 0,
    )

    data class WeatherHour(val condition: Int, val tempC: Int)

    /** Sunrise and sunset for one day, as Unix seconds. */
    data class SunTimes(val riseS: Long, val setS: Long)

    /**
     * WEATHER_SET (FFFF:906B), 199 bytes, as the Watch Pro 2 / 3 Pro firmware reads it:
     *
     * * 7 days x 9 bytes: condition, temp, max, min, humidity %, AQI u16 BE, UV, wind (temps are C+100).
     *   Day 0 is today; days without data are `00 01 01 01 00 0000 00 00`.
     * * 24 hours x 2 bytes: temp, condition, starting with the current hour.
     * * city: UTF-8, at most 30 bytes, zero-padded to 32.
     * * 7 x (sunrise, sunset): Unix seconds, little-endian.
     *
     * Layout per Gadgetbridge's CMF support (field-tested); the earlier cmfkit guess had
     * min/max swapped, condition/temp swapped in the hourly records, and relative sun times.
     */
    fun weather(
        city: String,
        tempC: Int = 20,
        condition: Int = Weather.SUNNY,
        days: List<WeatherDay> = emptyList(),
        hours: List<WeatherHour> = emptyList(),
        sun: List<SunTimes> = emptyList(),
    ): ByteArray {
        val dayList = days.ifEmpty { listOf(WeatherDay(condition, tempC, tempC + 3, tempC - 3)) }
        val dayBytes = (0 until 7).map { i ->
            val d = dayList.getOrNull(i)
            if (d == null) byteArrayOf(0, 1, 1, 1, 0, 0, 0, 0, 0)
            else Bytes.concat(
                byteArrayOf(d.condition.toByte(), temp(d.tempC), temp(d.highC), temp(d.lowC), d.humidity.coerceIn(0, 100).toByte()),
                Bytes.u16be(d.aqi.coerceIn(0, 0xFFFF)),
                byteArrayOf(d.uv.coerceIn(0, 255).toByte(), d.windKmh.coerceIn(0, 255).toByte()),
            )
        }
        val now = WeatherHour(dayList[0].condition, dayList[0].tempC)
        val hourBytes = (0 until 24).map { i -> (hours.getOrNull(i) ?: now).let { byteArrayOf(temp(it.tempC), it.condition.toByte()) } }
        val sunBytes = (0 until 7).map { i ->
            val t = sun.getOrNull(i) ?: SunTimes(0, 0)
            Bytes.concat(Bytes.u32le(t.riseS), Bytes.u32le(t.setS))
        }
        val out = Bytes.concat(*dayBytes.toTypedArray(), *hourBytes.toTypedArray(), Bytes.fixed(String(Bytes.clip(city, 30), Charsets.UTF_8), WEATHER_CITY_MAX), *sunBytes.toTypedArray())
        check(out.size == 199) { "weather payload must be 199 bytes" }
        return out
    }

    /** Units shown on the watch (UNIT_LENGTH FFFF:9067 and UNIT_TEMPERATURE FFFF:9068). */
    fun units(imperial: Boolean) = byteArrayOf(1, if (imperial) 1 else 0)

    fun parseWeatherCity(p: ByteArray) = Bytes.str(p.copyOfRange(111, 143))

    // -- watch settings -----------------------------------------------------------
    // Layouts from the Nothing X app's code for the D399 (Watch 3 Pro) at firmware 1.0.1.77 (static
    // analysis, unverified on the wire); where Gadgetbridge differs, Nothing X wins. FFFF:90xx
    // settings lead with 01 to set and 00 to read. A reply may or may not still carry that leading
    // 01 (Nothing X's dispatcher strips it before parsing), so every parser accepts both.

    /** Read request for the FFFF:90xx settings and the 0062/0063/0099 gets. */
    val SETTING_GET = byteArrayOf(0)

    /** [p] without a leading 01 when it is one byte longer than [bodySize]. */
    private fun body(p: ByteArray, bodySize: Int): ByteArray =
        if (p.size == bodySize + 1 && p.u8(0) == 1) p.copyOfRange(1, p.size) else p

    /** A FFFF:90xx on/off setting: `01 <on>` (sleep monitoring, workout detection, call reminder, quick gestures). */
    fun switchSet(on: Boolean) = byteArrayOf(1, if (on) 1 else 0)

    /** An on/off reply, `<on>` or `01 <on>`: the last byte. Null if empty. */
    fun parseSwitch(p: ByteArray): Boolean? = if (p.isEmpty()) null else p.u8(p.size - 1) != 0

    /** Health switch types for HEALTH_SWITCH (009B). */
    object Monitor {
        const val HEART_RATE = 0x01
        const val SPO2 = 0x02
        const val SPORT = 0x03
        const val STRESS = 0x04
    }

    /** HEALTH_SWITCH (009B:0001): `<type> <on>`. */
    fun healthSwitch(type: Int, on: Boolean) = byteArrayOf(type.toByte(), if (on) 1 else 0)

    /** HEALTH_SWITCH_GET (009B:0002): `<type>`. */
    fun healthSwitchGet(type: Int) = byteArrayOf(type.toByte())

    /** Reply to [healthSwitchGet]: `<on>`, `<type> <on>` or `01 <type> <on>`. Null if it names another type. */
    fun parseHealthSwitch(p: ByteArray, type: Int): Boolean? = when {
        p.isEmpty() -> null
        p.size == 1 -> p.u8(0) != 0
        p.u8(p.size - 2) != type -> null
        else -> p.u8(p.size - 1) != 0
    }

    /**
     * Alerts. 0 means off for every threshold (on the wire, off is 0 for a low and FF for a high).
     * Nothing X offers the same values as before: low 40/45/50, high 100..150, active high 155..205,
     * SpO2 low 80/85/90.
     */
    data class HealthAlerts(
        val hrLow: Int = 0,
        val hrHigh: Int = 0,
        val hrActiveHigh: Int = 0,
        val spo2Low: Int = 0,
        val stress: Boolean = false,
    )

    private const val STRESS_ALERT_ON = 0x50

    /**
     * HEALTH_PARAMS (FFFF:9059), always 9 bytes, even with every alert off:
     * `01`, HR low, HR high (FF = off), HR active high (FF = off), SpO2 low, stress (50 on / FF off), `00 00 00`.
     */
    fun healthAlerts(a: HealthAlerts): ByteArray {
        fun high(v: Int) = (if (v == 0) 0xFF else v).toByte()
        return byteArrayOf(
            1, a.hrLow.toByte(), high(a.hrHigh), high(a.hrActiveHigh), a.spo2Low.toByte(),
            (if (a.stress) STRESS_ALERT_ON else 0xFF).toByte(), 0, 0, 0,
        )
    }

    /** HEALTH_PARAMS_REPLY (FFFF:A059): the 9-byte set layout, with or without its leading 01. */
    fun parseHealthAlerts(p: ByteArray): HealthAlerts? {
        val b = body(p, 8)
        if (b.size < 5) return null
        fun high(i: Int) = b.u8(i).let { if (it == 0xFF) 0 else it }
        val stress = b.u8(4)
        return HealthAlerts(b.u8(0), high(1), high(2), b.u8(3), stress != 0xFF && stress != 0)
    }

    /** Heart-rate measuring intervals Nothing X offers, in minutes. */
    val HR_INTERVALS_MIN = listOf(1, 3, 5, 10)

    /** HR_INTERVAL (FFFF:908C), 10 bytes: `01 01` (set, heart rate), seconds LE32, `00 00 00 00`. */
    fun heartRateInterval(minutes: Int): ByteArray {
        require(minutes > 0) { "interval must be positive" }
        return Bytes.concat(byteArrayOf(1, 1), Bytes.u32le(minutes * 60), ByteArray(4))
    }

    /** HR_INTERVAL read: `00 01` (heart rate). */
    val HR_INTERVAL_GET = byteArrayOf(0, 1)

    /** HR_INTERVAL_REPLY (FFFF:A08C): `[01] 01 <seconds LE32> ...` -> minutes, or null. */
    fun parseHeartRateInterval(p: ByteArray): Int? {
        val b = body(p, 9)
        if (b.size < 5 || b.u8(0) != 1) return null
        return (Bytes.readU32le(b, 1) / 60).toInt()
    }

    /**
     * A stand or water reminder. Times are minutes after midnight. [quiet] is Nothing X's "lunch DND"
     * (default 12:00-14:00); the active window is when reminders run at all (default 08:00-20:00).
     */
    data class Reminder(
        val enabled: Boolean,
        val intervalMin: Int = 60,
        val quiet: Boolean = false,
        val quietStartMin: Int = 12 * 60,
        val quietEndMin: Int = 14 * 60,
        val activeStartMin: Int = 8 * 60,
        val activeEndMin: Int = 20 * 60,
    )

    /**
     * STAND_REMINDER (FFFF:90E0) and WATER_REMINDER (FFFF:90E1), protocol V2, 21 bytes little-endian:
     * `01`, on, quiet on, interval minutes LE16, quiet start LE32, quiet end LE32, active start LE32,
     * active end LE32 (times in seconds after midnight).
     */
    fun reminder(r: Reminder): ByteArray {
        require(r.intervalMin in 0..0xFFFF) { "bad reminder interval" }
        return Bytes.concat(
            byteArrayOf(1, if (r.enabled) 1 else 0, if (r.quiet) 1 else 0),
            Bytes.u16le(r.intervalMin),
            Bytes.u32le(r.quietStartMin * 60), Bytes.u32le(r.quietEndMin * 60),
            Bytes.u32le(r.activeStartMin * 60), Bytes.u32le(r.activeEndMin * 60),
        )
    }

    /** STAND/WATER_REMINDER_REPLY: the 20-byte body (offsets 0, 1, 2, 4, 8, 12, 16), with or without a leading 01. */
    fun parseReminder(p: ByteArray): Reminder? {
        val b = body(p, 20)
        if (b.size < 20) return null
        fun min(at: Int) = (Bytes.readU32le(b, at) / 60).toInt()
        return Reminder(b.u8(0) != 0, Bytes.readU16le(b, 2), b.u8(1) != 0, min(4), min(8), min(12), min(16))
    }

    /** WAKE_ON_WRIST_RAISE (0062:0001) and DND (0099:0001): one byte. */
    fun onOff(on: Boolean) = byteArrayOf(if (on) 1 else 0)

    /** TIME_FORMAT (005F:0001): one byte, 00 = 24-hour, 01 = 12-hour. */
    fun timeFormat(twelveHour: Boolean) = byteArrayOf(if (twelveHour) 1 else 0)

    /** Daily goals. Nothing X's defaults: 4000 steps, 200 kcal, 30 active minutes, 12 stand hours. */
    data class Goals(val steps: Int, val distanceM: Int, val calories: Int, val activeMinutes: Int = 30, val standHours: Int = 12)

    /**
     * GOALS_SET (005E:0001), 27 bytes big-endian: steps u32, distance metres u32, calories u32,
     * 1440 u32 (minutes per day), active minutes u32, stand hours u8, then six goal-enabled flags,
     * all 01 as Nothing X sends them (which flag is which goal is not known).
     */
    fun goals(g: Goals): ByteArray {
        for ((name, v) in listOf("steps" to g.steps, "distance" to g.distanceM, "calories" to g.calories, "active minutes" to g.activeMinutes)) {
            require(v > 0) { "$name goal must be positive" }
        }
        require(g.standHours in 1..24) { "stand hours must be 1..24" }
        return Bytes.concat(
            Bytes.u32be(g.steps), Bytes.u32be(g.distanceM), Bytes.u32be(g.calories), Bytes.u32be(MINUTES_PER_DAY),
            Bytes.u32be(g.activeMinutes), byteArrayOf(g.standHours.toByte()), ByteArray(6) { 1 },
        )
    }

    private const val MINUTES_PER_DAY = 1440

    /** Do-not-disturb schedule; times are minutes after midnight. */
    data class DndSchedule(val alwaysOn: Boolean, val scheduled: Boolean, val startMin: Int = 22 * 60, val endMin: Int = 7 * 60)

    /**
     * DND_SCHEDULE (FFFF:90A2), 19 bytes: `01`, always on, scheduled, start hour LE32, start minute
     * LE32, end hour LE32, end minute LE32 (hours and minutes really are separate 32-bit fields).
     */
    fun dndSchedule(s: DndSchedule) = Bytes.concat(
        byteArrayOf(1, if (s.alwaysOn) 1 else 0, if (s.scheduled) 1 else 0),
        Bytes.u32le(s.startMin / 60), Bytes.u32le(s.startMin % 60), Bytes.u32le(s.endMin / 60), Bytes.u32le(s.endMin % 60),
    )

    /** DND_SCHEDULE_REPLY (FFFF:A0A2): the 18-byte body, with or without a leading 01. */
    fun parseDndSchedule(p: ByteArray): DndSchedule? {
        val b = body(p, 18)
        if (b.size < 18) return null
        fun v(at: Int) = Bytes.readU32le(b, at).toInt()
        return DndSchedule(b.u8(0) != 0, b.u8(1) != 0, v(2) * 60 + v(6), v(10) * 60 + v(14))
    }

    /** Repeat-day bits for [Alarm.days]: Monday is bit 0. 0 = once. */
    object Days {
        const val MON = 1
        const val TUE = 2
        const val WED = 4
        const val THU = 8
        const val FRI = 16
        const val SAT = 32
        const val SUN = 64
        const val ONCE = 0
        const val EVERY_DAY = 0x7F
    }

    data class Alarm(
        val hour: Int,
        val minute: Int,
        val enabled: Boolean = true,
        val days: Int = Days.ONCE,
        val label: String = "",
        val snooze: Boolean = false,
        val snoozeMin: Int = 10,
    )

    /** No limit found in Nothing X; ten is a conservative cap. */
    const val ALARMS_MAX = 10
    const val ALARM_LABEL_CHARS = 30
    private const val ALARM_LABEL_BYTES = 32
    private const val ALARM_RECORD = 41

    /**
     * ALARMS_SET (0063:0001): the whole list, 41 bytes per alarm (generation 3), big-endian:
     * time u32 (seconds after midnight), index u8, on u8, repeat days u8, snooze u8, label (UTF-8,
     * cut to 30 characters, left-aligned, zero-padded to 32 bytes), snooze minutes u8 (0 if no snooze).
     * An empty list is the single byte `00`.
     */
    fun alarms(list: List<Alarm>): ByteArray {
        require(list.size <= ALARMS_MAX) { "at most $ALARMS_MAX alarms" }
        if (list.isEmpty()) return byteArrayOf(0)
        return Bytes.concat(*list.mapIndexed { i, a ->
            require(a.hour in 0..23 && a.minute in 0..59) { "bad alarm time ${a.hour}:${a.minute}" }
            require(a.snoozeMin in 0..255) { "bad snooze minutes" }
            Bytes.concat(
                Bytes.u32be(a.hour * 3600 + a.minute * 60),
                byteArrayOf(i.toByte(), if (a.enabled) 1 else 0, (a.days and Days.EVERY_DAY).toByte(), if (a.snooze) 1 else 0),
                Bytes.fixed(a.label.take(ALARM_LABEL_CHARS), ALARM_LABEL_BYTES),
                byteArrayOf((if (a.snooze) a.snoozeMin else 0).toByte()),
            )
        }.toTypedArray())
    }

    /** Reply to ALARMS_GET (0063:0002): 41-byte records, with or without one leading byte. Empty or `00` = no alarms. */
    fun parseAlarms(p: ByteArray): List<Alarm> {
        val b = if (p.size % ALARM_RECORD == 1) p.copyOfRange(1, p.size) else p
        return (0..b.size - ALARM_RECORD step ALARM_RECORD).map { at ->
            val t = Bytes.readU32be(b, at).toInt()
            val snooze = b.u8(at + 7) != 0
            Alarm(
                t / 3600, t / 60 % 60, b.u8(at + 5) != 0, b.u8(at + 6), Bytes.str(b.copyOfRange(at + 8, at + 40)),
                snooze, if (snooze) b.u8(at + 40) else 10,
            )
        }
    }

    // -- button functions (crown shortcut, quick gestures) --------------------------
    // From the Nothing X app's code (CrownShortcutType / QuickGesturesType enums), unverified on the wire.

    object Button {
        const val CROWN = 0x12
        const val ROTATE_WRIST = 0x31
        const val SHAKE = 0x34
    }

    /** What the watch is doing when the button is used. Action ids in a scene start at [base]. */
    enum class Scene(val id: Int, val base: Int) {
        NORMAL(0, 0x000), CALL(1, 0x064), MUSIC(2, 0x0C8), EXERCISE(3, 0x12C), CAMERA(4, 0x190);
        companion object { fun of(id: Int) = entries.firstOrNull { it.id == id } }
    }

    /** Action ids as Nothing X numbers them (scene base + offset). */
    object Action {
        const val NONE = 0x00
        const val AI_RECORDING = 0x01
        const val CHATGPT = 0x02
        const val VOICE_ASSISTANT = 0x03
        const val WEATHER = 0x04
        const val START_SPORT = 0x05
        const val START_RECORD_TIME = 0x06
        const val HEART_RATE = 0x07
        const val STRESS = 0x08
        const val SPO2 = 0x09
        const val CALCULATOR = 0x0A
        const val CAMERA = 0x0B
        const val PLAY_NEWS = 0x0C
        const val STOPWATCH = 0x0D
        const val AI_COACH = 0x0E
        const val MUSIC = 0x0F
        const val MESSAGES = 0x10
        const val EXERCISE_LIST = 0x12
        const val CALL_NONE = 0x64
        const val ANSWER_OR_HANG_UP = 0x65
        const val REJECT_CALL = 0x66
        const val IGNORE_CALL = 0x67
        const val MUSIC_NONE = 0xC8
        const val PLAY_PAUSE = 0xC9
        const val PREVIOUS = 0xCA
        const val NEXT = 0xCB
        const val VOLUME_UP = 0xCC
        const val VOLUME_DOWN = 0xCD
        const val EXERCISE_NONE = 0x12C
        const val EXERCISE_ACTION = 0x12D
        const val CAMERA_NONE = 0x190
        const val TAKE_PHOTO = 0x191
    }

    /** One button's function in one scene. [action] is an [Action] id; [param] is the sport id for START_SPORT. */
    data class ButtonFunction(val button: Int, val scene: Scene, val action: Int, val param: Long = 0)

    /** 8-byte record: button u8, scene u8, action offset within the scene u16 LE, param u32 LE. */
    private fun buttonRecord(f: ButtonFunction): ByteArray {
        val offset = f.action - f.scene.base
        require(offset in 0..0xFFFF) { "action ${f.action} is not in scene ${f.scene}" }
        return Bytes.concat(byteArrayOf(f.button.toByte(), f.scene.id.toByte(), offset.toByte(), (offset ushr 8).toByte()), Bytes.u32le(f.param))
    }

    /** BUTTON_FUNCTION set: `01` then one record per scene (the crown sends 3, each gesture 5). */
    fun buttonFunctionsSet(functions: List<ButtonFunction>) = Bytes.concat(byteArrayOf(1), *functions.map(::buttonRecord).toTypedArray())

    /** BUTTON_FUNCTION get for one button. */
    fun buttonFunctionsGet(button: Int) = byteArrayOf(0, button.toByte())

    /** BUTTON_FUNCTION_REPLY to a get: `01` then records. Anything else (e.g. a 1-byte set ack) gives an empty list. */
    fun parseButtonFunctions(p: ByteArray): List<ButtonFunction> {
        if (p.size < 9 || p.u8(0) != 1) return emptyList()
        return (1..p.size - 8 step 8).mapNotNull { at ->
            val scene = Scene.of(p.u8(at + 1)) ?: return@mapNotNull null
            val offset = p.u8(at + 2) or (p.u8(at + 3) shl 8)
            val param = (0..3).sumOf { (p.u8(at + 4 + it).toLong()) shl (8 * it) }
            ButtonFunction(p.u8(at), scene, scene.base + offset, param)
        }
    }

    data class Battery(val level: Int, val charging: Boolean)

    fun parseBattery(p: ByteArray) = Battery(p.u8(0), p.size > 1 && p[1].toInt() != 0)

    fun parseSerial(p: ByteArray) = String(p, 1, p.u8(0), Charsets.US_ASCII)

    fun parseFirmwareVersion(p: ByteArray) =
        if (p.size >= 4) (0 until 4).joinToString(".") { p.u8(it).toString() } else Bytes.hex(p)

    fun photoDialInit(size: Int, style: Int = 0, x: Int = 56, y: Int = 77, color565: Int = 0xFFFF): ByteArray = Bytes.concat(
        byteArrayOf(1), Bytes.u32be(size), byteArrayOf(-1, -1, -1, -1, 1, 1, 1),
        Bytes.u16be(style), Bytes.u16be(x), Bytes.u16be(y), Bytes.u16be(color565), ByteArray(8) { -1 },
    )

    fun structuredDialInit(size: Int, oldDialId: Long): ByteArray =
        Bytes.concat(byteArrayOf(1), Bytes.u32be(size), Bytes.u32be(oldDialId), byteArrayOf(1))

    data class ChunkRequest(val offset: Int, val length: Int)

    fun chunkRequest(p: ByteArray) = ChunkRequest(Bytes.readU32be(p, 0).toInt(), Bytes.readU32be(p, 4).toInt())

    fun buildChunkRequest(offset: Int, length: Int, progress: Int = 0) =
        Bytes.concat(Bytes.u32be(offset), Bytes.u32be(length), byteArrayOf(progress.toByte()))

    const val DIAL_CMD_LIST = 0x01
    const val DIAL_CMD_DELETE = 0x02

    fun dialList() = byteArrayOf(DIAL_CMD_LIST.toByte())
    fun dialDelete(id: Long) = Bytes.concat(byteArrayOf(DIAL_CMD_DELETE.toByte()), Bytes.u32be(id))

    data class Dial(val id: Long, val type: Int, val active: Boolean)

    fun parseDialList(p: ByteArray): List<Dial> {
        if (p.size < 2) return emptyList()
        val out = ArrayList<Dial>()
        var off = 2
        repeat(p.u8(1)) {
            if (off + 6 > p.size) return out
            out += Dial(Bytes.readU32be(p, off), p.u8(off + 4), p.u8(off + 5) == 1)
            off += 6
        }
        return out
    }
}
