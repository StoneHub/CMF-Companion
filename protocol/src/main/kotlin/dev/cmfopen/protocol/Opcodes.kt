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
    // From Gadgetbridge (CMF Watch Pro), unverified on Watch 3 Pro. Gadgetbridge documents no
    // replies to any of these, so none are listed. Payloads are built in [Payloads].

    /** `<type> <on>`: type 01 heart rate (smart), 02 all-day SpO2, 04 stress. From Gadgetbridge (CMF Watch Pro), unverified on Watch 3 Pro. */
    val HEART_MONITORING_ENABLED_SET = Op(0x009B, 0x0001)
    /** Heart-rate and SpO2 alert thresholds, see [Payloads.healthAlerts]. From Gadgetbridge (CMF Watch Pro), unverified on Watch 3 Pro. */
    val HEART_MONITORING_ALERTS = Op(0xFFFF, 0x9059)
    /** Stand (inactivity) reminder, see [Payloads.reminder]. From Gadgetbridge (CMF Watch Pro), unverified on Watch 3 Pro. */
    val STANDING_REMINDER_SET = Op(0x0060, 0x0001)
    /** Water (hydration) reminder, see [Payloads.reminder]. From Gadgetbridge (CMF Watch Pro), unverified on Watch 3 Pro. */
    val WATER_REMINDER_SET = Op(0x0061, 0x0001)
    /** One byte, 01 on / 00 off. From Gadgetbridge (CMF Watch Pro), unverified on Watch 3 Pro. */
    val WAKE_ON_WRIST_RAISE = Op(0x0062, 0x0001)
    /** One byte, 00 24-hour / 01 12-hour. From Gadgetbridge (CMF Watch Pro), unverified on Watch 3 Pro. */
    val TIME_FORMAT = Op(0x005F, 0x0001)
    /** Daily goals, see [Payloads.goals]. From Gadgetbridge (CMF Watch Pro), unverified on Watch 3 Pro. */
    val GOALS_SET = Op(0x005E, 0x0001)
    /** The full alarm list, 40 bytes per alarm, see [Payloads.alarms]. From Gadgetbridge (CMF Watch Pro), unverified on Watch 3 Pro. */
    val ALARMS_SET = Op(0x0063, 0x0001)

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
