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
    // Byte layouts ported from Gadgetbridge's CMF Watch Pro support (CmfPreferences.java and
    // CmfWatchProSupport.onSetAlarms). Unverified on the Watch 3 Pro.

    /** Monitor types for HEART_MONITORING_ENABLED_SET (009B:0001). */
    object Monitor {
        /** Gadgetbridge calls this "smart" heart-rate monitoring (its only non-off interval). */
        const val HEART_RATE = 0x01
        const val SPO2 = 0x02
        const val STRESS = 0x04
    }

    /** HEART_MONITORING_ENABLED_SET (009B:0001): `<type> <on>`. */
    fun monitoring(type: Int, on: Boolean) = byteArrayOf(type.toByte(), if (on) 1 else 0)

    /**
     * Alert thresholds in bpm / %. 0 turns that alert off. Gadgetbridge offers low 40/45/50,
     * high 100..150, active high 155..205 and SpO2 low 80/85/90.
     */
    data class HealthAlerts(val hrLow: Int = 0, val hrHigh: Int = 0, val hrActiveHigh: Int = 0, val spo2Low: Int = 0) {
        val anyOn get() = hrLow != 0 || hrHigh != 0 || hrActiveHigh != 0 || spo2Low != 0
    }

    /**
     * HEART_MONITORING_ALERTS (FFFF:9059). All alerts off is the single byte `00`. Otherwise 9 bytes:
     * `01`, HR low, HR high (FF = off), HR active high (FF = off), SpO2 low, then 4 bytes Gadgetbridge
     * sends as 00 without knowing what they are.
     */
    fun healthAlerts(a: HealthAlerts): ByteArray {
        if (!a.anyOn) return byteArrayOf(0)
        fun orOff(v: Int) = (if (v != 0) v else 0xFF).toByte()
        return byteArrayOf(1, a.hrLow.toByte(), orOff(a.hrHigh), orOff(a.hrActiveHigh), a.spo2Low.toByte(), 0, 0, 0, 0)
    }

    /**
     * A water or stand reminder. [intervalMin] must be 0..180 (Gadgetbridge refuses anything else).
     * The quiet window is local minutes after midnight; Gadgetbridge defaults it to 12:00-14:00.
     */
    data class Reminder(
        val enabled: Boolean,
        val intervalMin: Int = 60,
        val quiet: Boolean = false,
        val quietStartMin: Int = 12 * 60,
        val quietEndMin: Int = 14 * 60,
    )

    const val REMINDER_INTERVAL_MAX = 180

    /**
     * WATER_REMINDER_SET (0061:0001) and STANDING_REMINDER_SET (0060:0001), 11 bytes big-endian:
     * on u8, interval minutes u16, quiet start u32, quiet end u32 (seconds after midnight). The quiet
     * times are 0 unless the reminder and its quiet window are both on.
     */
    fun reminder(r: Reminder): ByteArray {
        require(r.intervalMin in 0..REMINDER_INTERVAL_MAX) { "reminder interval must be 0..$REMINDER_INTERVAL_MAX minutes" }
        val withQuiet = r.enabled && r.quiet
        return Bytes.concat(
            byteArrayOf(if (r.enabled) 1 else 0),
            Bytes.u16be(r.intervalMin),
            Bytes.u32be(if (withQuiet) r.quietStartMin * 60 else 0),
            Bytes.u32be(if (withQuiet) r.quietEndMin * 60 else 0),
        )
    }

    /** WAKE_ON_WRIST_RAISE (0062:0001): one byte. */
    fun wakeOnWristRaise(on: Boolean) = byteArrayOf(if (on) 1 else 0)

    /** TIME_FORMAT (005F:0001): one byte, 00 = 24-hour, 01 = 12-hour. */
    fun timeFormat(twelveHour: Boolean) = byteArrayOf(if (twelveHour) 1 else 0)

    data class Goals(val steps: Int, val distanceM: Int, val calories: Int)

    /** Gadgetbridge writes each goal as a 16-bit field, so this is the largest any goal can be. */
    const val GOAL_MAX = 0xFFFF

    /**
     * GOALS_SET (005E:0001), 10 bytes big-endian: `00 00`, steps u16, `00 00`, distance metres u16,
     * calories u16. Gadgetbridge marks the `00 00` pairs as unknown and refuses goals of 0.
     */
    fun goals(g: Goals): ByteArray {
        for ((name, v) in listOf("steps" to g.steps, "distance" to g.distanceM, "calories" to g.calories)) {
            require(v in 1..GOAL_MAX) { "$name goal must be 1..$GOAL_MAX" }
        }
        return Bytes.concat(byteArrayOf(0, 0), Bytes.u16be(g.steps), byteArrayOf(0, 0), Bytes.u16be(g.distanceM), Bytes.u16be(g.calories))
    }

    /** Repeat-day bits for [Alarm.days] (Gadgetbridge's Alarm constants). 0 = once. */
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

    data class Alarm(val hour: Int, val minute: Int, val enabled: Boolean = true, val days: Int = Days.ONCE, val label: String = "")

    /** Gadgetbridge's slot count and label limit for the CMF Watch Pro. */
    const val ALARMS_MAX = 5
    const val ALARM_LABEL_MAX = 8

    /**
     * ALARMS_SET (0063:0001): the whole list, 40 bytes per alarm, big-endian:
     * time u32 (seconds after midnight), index u8, on u8, repeat days u8, `FF`, 24 zero bytes, then the
     * label (UTF-8, at most 8 bytes) right-aligned in 8 bytes with zero padding in front. Gadgetbridge
     * marks the `FF` and the 24 zero bytes as unknown, and notes labels don't show on the watch.
     * An empty list sends an empty payload, which is how Gadgetbridge clears all alarms.
     */
    fun alarms(list: List<Alarm>): ByteArray {
        require(list.size <= ALARMS_MAX) { "at most $ALARMS_MAX alarms" }
        return Bytes.concat(*list.mapIndexed { i, a ->
            require(a.hour in 0..23 && a.minute in 0..59) { "bad alarm time ${a.hour}:${a.minute}" }
            val label = Bytes.clip(a.label, ALARM_LABEL_MAX)
            Bytes.concat(
                Bytes.u32be(a.hour * 3600 + a.minute * 60),
                byteArrayOf(i.toByte(), if (a.enabled) 1 else 0, (a.days and Days.EVERY_DAY).toByte(), 0xFF.toByte()),
                ByteArray(24),
                ByteArray(ALARM_LABEL_MAX - label.size),
                label,
            )
        }.toTypedArray())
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
