package dev.cmfopen.protocol

/** A command-channel opcode: the (cmd1, cmd2) pair in every frame header. */
data class Op(val cmd1: Int, val cmd2: Int) {
    override fun toString() = "%04X:%04X".format(cmd1, cmd2)
}

/** Opcode table, mirroring src/cmfkit/protocol/opcodes.py and web/src/lib/protocol/opcodes.ts. */
object Ops {
    val TIME = Op(0xFFFF, 0x8004)
    val FIRMWARE_VERSION_GET = Op(0xFFFF, 0x8006)
    val FIRMWARE_VERSION_RET = Op(0xFFFF, 0x0006)
    val SERIAL_NUMBER_GET = Op(0x00DE, 0x0002)
    val SERIAL_NUMBER_RET = Op(0x00DE, 0x0001)
    val BATTERY = Op(0x005C, 0x0001)

    val AUTH_PAIR_REQUEST = Op(0xFFFF, 0x8047)
    val AUTH_PAIR_REPLY = Op(0xFFFF, 0x0048)
    val AUTH_PHONE_NAME = Op(0xFFFF, 0x8049)
    val AUTH_WATCH_MAC = Op(0xFFFF, 0x0049)
    val AUTH_NONCE_REQUEST = Op(0xFFFF, 0x804B)
    val AUTH_NONCE_REPLY = Op(0xFFFF, 0x004C)
    val AUTH_CONFIRM_REQUEST = Op(0xFFFF, 0x804D)
    val AUTH_CONFIRM_REPLY = Op(0xFFFF, 0x0004)
    val AUTH_FAILED = Op(0xFFFF, 0xA061)

    val APP_NOTIFICATION = Op(0x0065, 0x0001)
    /** Sent by the watch after each notification with an EMPTY body, even though it is not a plaintext op. */
    val APP_NOTIFICATION_ACK = Op(0x0065, 0x0003)
    val FIND_PHONE = Op(0x005B, 0x0001)
    val FIND_WATCH = Op(0x005D, 0x0001)
    val FIND_WATCH_ACK = Op(0x005D, 0x0003)

    val MUSIC_INFO_SET = Op(0xFFFF, 0x905C)
    val MUSIC_INFO_ACK = Op(0xFFFF, 0xA05C)
    val MUSIC_BUTTON = Op(0xFFFF, 0xA05D)

    val CONTACTS_SET = Op(0x00D5, 0x0001)
    val CONTACTS_ACK = Op(0x00D5, 0x0003)
    val WEATHER_SET = Op(0xFFFF, 0x906B)
    val UNIT_LENGTH = Op(0xFFFF, 0x9067)
    val UNIT_TEMPERATURE = Op(0xFFFF, 0x9068)

    val WF_INIT1_REQUEST = Op(0xFFFF, 0x8052)
    val WF_INIT1_REPLY = Op(0xFFFF, 0x0052)
    val WF_INIT2_PHOTO_REQUEST = Op(0xFFFF, 0x9063)
    val WF_INIT2_PHOTO_REPLY = Op(0xFFFF, 0xA063)
    val WF_INIT2_STRUCTURED_REQUEST = Op(0xFFFF, 0x9075)
    val WF_INIT2_STRUCTURED_REPLY = Op(0xFFFF, 0xA075)
    val WF_CHUNK_REQUEST = Op(0xFFFF, 0xA064)
    val WF_CHUNK_WRITE = Op(0xFFFF, 0x9064)
    val WF_FINISH_REQUEST = Op(0xFFFF, 0xA065)
    val WF_FINISH_ACK = Op(0xFFFF, 0x9065)

    val DIAL_COMMAND = Op(0xFFFF, 0x9055)
    val DIAL_COMMAND_REPLY = Op(0xFFFF, 0xA055)

    val FW_CHUNK_WRITE = Op(0xFFFF, 0x9042)

    // Seen on connect with firmware 1.0.1.77 but not yet understood. Tolerated, logged.
    val UNKNOWN_LANGUAGE = Op(0xFFFF, 0xA06B)
    val UNKNOWN_A06A = Op(0xFFFF, 0xA06A)

    // -- watch settings ---------------------------------------------------------
    // From the Nothing X app's code for the D399 (Watch 3 Pro) at firmware 1.0.1.77, static analysis,
    // unverified on the wire. Where Gadgetbridge differs, Nothing X wins. FFFF:90xx settings take a
    // leading 01 to set and 00 to read; the watch answers on FFFF:A0xx. Payloads are in [Payloads].
    // Reply opcodes marked "inferred" follow the same pattern but are not named in the decompiled code.

    /** Health switch: set `<type> <on>` (type 1 heart rate, 2 SpO2, 3 sport, 4 stress). From Nothing X (D399, .77), unverified. Reply op inferred: this one or [HEALTH_SWITCH_GET]. */
    val HEALTH_SWITCH = Op(0x009B, 0x0001)
    /** Read one health switch: `<type>`. From Nothing X (D399, .77), unverified. */
    val HEALTH_SWITCH_GET = Op(0x009B, 0x0002)
    /** Heart-rate, SpO2 and stress alerts, see [Payloads.healthAlerts]. From Nothing X (D399, .77), unverified. */
    val HEALTH_PARAMS = Op(0xFFFF, 0x9059)
    val HEALTH_PARAMS_REPLY = Op(0xFFFF, 0xA059)
    /** Heart-rate measuring interval, see [Payloads.heartRateInterval]. From Nothing X (D399, .77), unverified. */
    val HR_INTERVAL = Op(0xFFFF, 0x908C)
    val HR_INTERVAL_REPLY = Op(0xFFFF, 0xA08C)
    /** Sleep monitoring switch. From Nothing X (D399, .77), unverified. */
    val SLEEP_MONITORING = Op(0xFFFF, 0x9096)
    val SLEEP_MONITORING_REPLY = Op(0xFFFF, 0xA096)
    /** Stand reminder, protocol V2 (used at .77), see [Payloads.reminder]. From Nothing X (D399, .77), unverified. */
    val STAND_REMINDER = Op(0xFFFF, 0x90E0)
    val STAND_REMINDER_REPLY = Op(0xFFFF, 0xA0E0)
    /** Water reminder, protocol V2 (used at .77), see [Payloads.reminder]. From Nothing X (D399, .77), unverified. Reply op inferred. */
    val WATER_REMINDER = Op(0xFFFF, 0x90E1)
    val WATER_REMINDER_REPLY = Op(0xFFFF, 0xA0E1)
    /** Older V1 reminders (what Gadgetbridge sends). Not used: Nothing X sends V2 to this watch. */
    val STAND_REMINDER_V1 = Op(0x0060, 0x0001)
    val WATER_REMINDER_V1 = Op(0x0061, 0x0001)
    /** Raise to wake: set `<on>`; the watch replies to [WAKE_ON_WRIST_RAISE_GET] on this same opcode. From Nothing X (D399, .77), unverified. */
    val WAKE_ON_WRIST_RAISE = Op(0x0062, 0x0001)
    val WAKE_ON_WRIST_RAISE_GET = Op(0x0062, 0x0002)
    /** One byte, 00 24-hour / 01 12-hour. No read. From Nothing X (D399, .77), unverified. */
    val TIME_FORMAT = Op(0x005F, 0x0001)
    /** Daily goals, 27 bytes, see [Payloads.goals]. No read known. From Nothing X (D399, .77), unverified. */
    val GOALS_SET = Op(0x005E, 0x0001)
    /** Sleep goal (`01 <goal LE16>`, unit uncertain). Named for the log only; not sent. From Nothing X (D399, .77). */
    val SLEEP_GOAL = Op(0xFFFF, 0x9074)
    val SLEEP_GOAL_REPLY = Op(0xFFFF, 0xA074)
    /** Do not disturb: set `<on>`, acked with [DND_ACK]; the watch replies to [DND_GET] on this same opcode. From Nothing X (D399, .77), unverified. */
    val DND = Op(0x0099, 0x0001)
    val DND_GET = Op(0x0099, 0x0002)
    val DND_ACK = Op(0x0099, 0x0003)
    /** Do-not-disturb schedule, see [Payloads.dndSchedule]. From Nothing X (D399, .77), unverified. */
    val DND_SCHEDULE = Op(0xFFFF, 0x90A2)
    val DND_SCHEDULE_REPLY = Op(0xFFFF, 0xA0A2)
    /** Workout auto-detection switch. From Nothing X (D399, .77), unverified. */
    val WORKOUT_DETECTION = Op(0xFFFF, 0x907A)
    val WORKOUT_DETECTION_REPLY = Op(0xFFFF, 0xA07A)
    /** Call reminder switch (vibrate for incoming calls). From Nothing X (D399, .77), unverified. Reply op inferred. */
    val CALL_REMINDER = Op(0xFFFF, 0x9066)
    val CALL_REMINDER_REPLY = Op(0xFFFF, 0xA066)
    /** The full alarm list, 41 bytes per alarm, see [Payloads.alarms]. From Nothing X (D399, .77), unverified. */
    val ALARMS_SET = Op(0x0063, 0x0001)
    /** Read the alarm list (`00`); the watch replies on this same opcode with the records. From Nothing X (D399, .77), unverified. */
    val ALARMS_GET = Op(0x0063, 0x0002)

    /**
     * Button and gesture functions (crown double-press, wrist-rotate and shake gestures). From the
     * Nothing X app's own code (`_trySendSetCrownShortcut`, `_trySendSetQuickGestures`), unverified on
     * the wire. Set is `01` + records, get is `00 <button>`; the watch answers with [BUTTON_FUNCTION_REPLY].
     * See [Payloads.buttonFunctionsSet].
     */
    val BUTTON_FUNCTION = Op(0xFFFF, 0x9092)
    val BUTTON_FUNCTION_REPLY = Op(0xFFFF, 0xA092)
    /** Quick gestures master switch: `01 <on>` sets, `00` reads; reply [QUICK_GESTURES_REPLY]. From Nothing X's code, unverified. */
    val QUICK_GESTURES = Op(0xFFFF, 0x90C5)
    val QUICK_GESTURES_REPLY = Op(0xFFFF, 0xA0C5)

    /** Watch's replies to UNIT_LENGTH / UNIT_TEMPERATURE (payload 00), seen on a Watch 3 Pro. */
    val UNIT_LENGTH_ACK = Op(0xFFFF, 0xA067)
    val UNIT_TEMPERATURE_ACK = Op(0xFFFF, 0xA068)

    /** Sent by the watch (payload 5a) when its music card opens; it appears to want fresh music info. Inferred, not documented. */
    val MUSIC_CARD_OPEN = Op(0xFFFF, 0xA090)

    /**
     * Essential News (Watch 3 Pro, firmware 1.0.1.77, worked out 2026-11-26). Opening it sends
     * NEWS_SYNC_REQUEST 01 once a second until the phone answers NEWS_SYNC_REPLY 01; the watch then
     * sends NEWS_SYNC_REQUEST a5 and wants an empty NEWS_SYNC_REPLY. It then shows its player and
     * opens A2DP to the phone, so phone audio plays through the watch speaker.
     * NEWS_CONTROL is 01 <ctl> <on>: ctl 01 play (on=01) / pause (00), ctl 03 crown up (01) / down (00).
     * On pause the watch drops A2DP. How the phone confirms state and volume is not known yet.
     */
    val NEWS_SYNC_REQUEST = Op(0xFFFF, 0xA0D5)
    val NEWS_SYNC_REPLY = Op(0xFFFF, 0x90D5)
    val NEWS_CONTROL = Op(0xFFFF, 0xA0D6)

    /** Opcodes that are never AES-encrypted, even after a key is established. */
    val PLAINTEXT: Set<Op> = setOf(AUTH_PAIR_REQUEST, AUTH_PAIR_REPLY, WF_CHUNK_WRITE, FW_CHUNK_WRITE, Op(0xFFFF, 0x905F))

    private val names: Map<Op, String> by lazy {
        Ops::class.java.declaredFields
            .filter { it.type == Op::class.java }
            .associate { f -> f.isAccessible = true; (f.get(this) as Op) to f.name }
    }

    fun nameOf(op: Op): String = names[op] ?: HealthOps.nameOf(op) ?: op.toString()
}
