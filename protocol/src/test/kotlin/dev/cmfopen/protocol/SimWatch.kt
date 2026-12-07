package dev.cmfopen.protocol

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Minimal watch-side simulator for session tests (mirrors web/src/lib/transport/sim.ts). */
class SimWatch(private val scope: CoroutineScope = CoroutineScope(Dispatchers.Default)) : Transport {
    override val mtu = 247
    val secret = Crypto.random(16)
    val notifications = ArrayList<Payloads.Notification>()
    var music: Payloads.MusicInfo? = null
    val units = mutableMapOf<Op, String>()
    /** Last payload (hex) per settings opcode, exactly as the phone sent it. */
    val settings = mutableMapOf<Op, String>()
    /** Health switch type -> on, from HEALTH_SWITCH. */
    val monitoring = mutableMapOf<Int, Boolean>()
    /** Setting bodies (no leading 01) the watch reports when read, keyed by the set opcode. */
    val stored = mutableMapOf(
        Ops.HEALTH_PARAMS to Bytes.fromHex("00ffff00ff000000"),
        Ops.HR_INTERVAL to Bytes.concat(byteArrayOf(1), Bytes.u32le(300), ByteArray(4)),
        Ops.SLEEP_MONITORING to byteArrayOf(1),
        Ops.STAND_REMINDER to Payloads.reminder(Payloads.Reminder(false)).copyOfRange(1, 21),
        Ops.WATER_REMINDER to Payloads.reminder(Payloads.Reminder(false)).copyOfRange(1, 21),
        Ops.DND_SCHEDULE to Payloads.dndSchedule(Payloads.DndSchedule(false, false)).copyOfRange(1, 19),
        Ops.WORKOUT_DETECTION to byteArrayOf(0),
        Ops.CALL_REMINDER to byteArrayOf(1),
        Ops.QUICK_GESTURES to byteArrayOf(0),
        Ops.WAKE_ON_WRIST_RAISE to byteArrayOf(1),
        Ops.DND to byteArrayOf(0),
        Ops.ALARMS_SET to ByteArray(0),
    )
    /** Whether replies to settings reads keep the leading 01 (Nothing X's dispatcher strips it, so both must parse). */
    var replyLead = true
    /** Button id -> its 8-byte BUTTON_FUNCTION records, as last set. */
    val buttons = mutableMapOf<Int, ByteArray>()
    var timeSynced = false
    /** Mimic firmware 1.0.1.77: chatter with unmapped frames right after login. */
    var chatterOnLogin = true
    private var handler: ((Channel, ByteArray) -> Unit)? = null
    private var authkey: ByteArray? = null
    private var key: ByteArray? = null
    private val dec = FrameDecoder(plaintextCrcOnWire = true)
    /** Outgoing notifications, delivered one at a time in order, off the caller's thread (like BLE). */
    private val outbox = kotlinx.coroutines.channels.Channel<Pair<Channel, ByteArray>>(kotlinx.coroutines.channels.Channel.UNLIMITED)

    init {
        scope.launch { for ((ch, data) in outbox) handler?.invoke(ch, data) }
    }

    override fun setNotifyHandler(handler: (Channel, ByteArray) -> Unit) { this.handler = handler }

    /** Replies the simulator swallows instead of sending, to reproduce a stalled exchange. */
    val withhold = HashSet<Op>()
    /** Replies swallowed because of [withhold], in order. */
    val withheld = ArrayList<Op>()

    private fun reply(op: Op, payload: ByteArray = ByteArray(0), bare: Boolean = false) {
        if (op in withhold) { withheld += op; return }
        val k = key
        val frames = if (bare) listOf(Bytes.fromHex("f50000%04x00010001%04x".format(op.cmd1, op.cmd2)))
        else Frame.encode(op, payload, k, mtu, omitPlaintextCrc = true)
        frames.forEach { outbox.trySend(Channel.COMMAND to it) }
    }

    /** Recorded health messages served by the next fetch (then cleared, like the real watch). */
    val health = ArrayList<Message>()

    /** Send several messages strictly in order (separate [reply] calls may interleave). */
    private fun replyInOrder(messages: List<Message>) {
        val k = key
        val (held, sent) = messages.partition { it.op in withhold }
        withheld += held.map { it.op }
        val frames = sent.flatMap { Frame.encode(it.op, it.payload, k, mtu, omitPlaintextCrc = true) }
        frames.forEach { outbox.trySend(Channel.COMMAND to it) }
    }

    fun press(code: Int) = reply(Ops.MUSIC_BUTTON, byteArrayOf(code.toByte()))

    override suspend fun write(channel: Channel, data: ByteArray) {
        if (channel == Channel.SHELL) {
            val cmd = String(data).trim().removePrefix("AT").trim().uppercase()
            val out = if (cmd == "GETSECRET") "GETSECRET:${Bytes.hex(secret).uppercase()},OK" else "$cmd,ERROR"
            outbox.trySend(Channel.SHELL to out.toByteArray())
            return
        }
        dec.key = key
        for (msg in dec.feed(data)) dispatch(msg)
    }

    private fun setKey(k: ByteArray?) { key = k; dec.key = k }

    private fun dispatch(m: Message) {
        val p = m.payload
        when (m.op) {
            Ops.AUTH_PAIR_REQUEST -> {
                val rnd1 = p.copyOfRange(0, 16)
                if (!p.copyOfRange(16, 48).contentEquals(Crypto.sign(rnd1, secret))) return reply(Ops.AUTH_FAILED)
                val rnd2 = Crypto.random(16)
                reply(Ops.AUTH_PAIR_REPLY, Bytes.concat(rnd2, Crypto.sign(rnd2, secret)))
                authkey = Crypto.deriveAuthkey(rnd1, rnd2, secret)
                setKey(authkey)
            }
            Ops.AUTH_PHONE_NAME -> reply(Ops.AUTH_WATCH_MAC, Bytes.fromHex("D0C0FFEE5485"))
            Ops.AUTH_NONCE_REQUEST -> {
                val ak = authkey ?: return reply(Ops.AUTH_FAILED)
                val nonce = Crypto.random(16)
                reply(Ops.AUTH_NONCE_REPLY, nonce)
                setKey(Crypto.deriveSessionKey(nonce, ak))
            }
            Ops.AUTH_CONFIRM_REQUEST -> {
                reply(Ops.AUTH_CONFIRM_REPLY, byteArrayOf(1))
                if (chatterOnLogin) {
                    reply(Ops.UNKNOWN_LANGUAGE, "en".toByteArray())
                    reply(Ops.UNKNOWN_A06A, byteArrayOf(0))
                }
            }
            Ops.UNIT_LENGTH, Ops.UNIT_TEMPERATURE -> units[m.op] = Bytes.hex(p)
            Ops.HEALTH_SWITCH -> {
                settings[m.op] = Bytes.hex(p)
                monitoring[p.u8(0)] = p.u8(1) == 1
            }
            Ops.HEALTH_SWITCH_GET -> settingReply(Ops.HEALTH_SWITCH, byteArrayOf(p[0], if (monitoring[p.u8(0)] == true) 1 else 0))
            in V2_REPLIES -> {
                if (p.firstOrNull()?.toInt() == 1) {
                    settings[m.op] = Bytes.hex(p)
                    stored[m.op] = p.copyOfRange(1, p.size)
                } else settingReply(V2_REPLIES.getValue(m.op), stored.getValue(m.op))
            }
            Ops.WAKE_ON_WRIST_RAISE, Ops.ALARMS_SET -> {
                settings[m.op] = Bytes.hex(p)
                stored[m.op] = if (m.op == Ops.ALARMS_SET && p.size == 1) ByteArray(0) else p
            }
            Ops.WAKE_ON_WRIST_RAISE_GET -> settingReply(Ops.WAKE_ON_WRIST_RAISE, stored.getValue(Ops.WAKE_ON_WRIST_RAISE))
            Ops.ALARMS_GET -> settingReply(Ops.ALARMS_GET, stored.getValue(Ops.ALARMS_SET))
            Ops.DND -> {
                settings[m.op] = Bytes.hex(p)
                stored[m.op] = p
                reply(Ops.DND_ACK)
            }
            Ops.DND_GET -> settingReply(Ops.DND, stored.getValue(Ops.DND))
            Ops.TIME_FORMAT, Ops.GOALS_SET -> settings[m.op] = Bytes.hex(p)
            Ops.TIME -> timeSynced = true
            Ops.FIRMWARE_VERSION_GET -> reply(Ops.FIRMWARE_VERSION_RET, byteArrayOf(1, 0, 1, 77))
            Ops.BATTERY -> if (timeSynced) reply(Ops.BATTERY, byteArrayOf(87, 0))
            Ops.APP_NOTIFICATION -> {
                notifications += Payloads.parseNotification(p)
                reply(Ops.APP_NOTIFICATION_ACK, bare = true)
            }
            HealthOps.FETCH_START -> reply(HealthOps.FETCH_STATUS, byteArrayOf(1))
            HealthOps.FETCH_CONTINUE -> {
                val out = listOf(Message(HealthOps.FETCH_SINCE, Bytes.concat(Bytes.u32le(1_764_000_000), ByteArray(4)))) +
                    health + Message(HealthOps.FETCH_STATUS, byteArrayOf(2))
                health.clear()
                replyInOrder(out)
            }
            Ops.BUTTON_FUNCTION -> when (p.firstOrNull()?.toInt()) {
                1 -> {
                    buttons[p[1].toInt() and 0xFF] = p.copyOfRange(1, p.size)
                    reply(Ops.BUTTON_FUNCTION_REPLY, byteArrayOf(1))
                }
                0 -> reply(Ops.BUTTON_FUNCTION_REPLY, byteArrayOf(1) + (buttons[p[1].toInt() and 0xFF] ?: ByteArray(0)))
            }
            Ops.MUSIC_INFO_SET -> {
                music = Payloads.parseMusicInfo(p)
                reply(Ops.MUSIC_INFO_ACK)
            }
        }
    }

    private fun settingReply(op: Op, body: ByteArray) = reply(op, if (replyLead) byteArrayOf(1) + body else body)

    /** FFFF:90xx settings (01 = set, 00 = read) and the opcode each read is answered on. */
    private val V2_REPLIES = mapOf(
        Ops.HEALTH_PARAMS to Ops.HEALTH_PARAMS_REPLY,
        Ops.HR_INTERVAL to Ops.HR_INTERVAL_REPLY,
        Ops.SLEEP_MONITORING to Ops.SLEEP_MONITORING_REPLY,
        Ops.STAND_REMINDER to Ops.STAND_REMINDER_REPLY,
        Ops.WATER_REMINDER to Ops.WATER_REMINDER_REPLY,
        Ops.DND_SCHEDULE to Ops.DND_SCHEDULE_REPLY,
        Ops.WORKOUT_DETECTION to Ops.WORKOUT_DETECTION_REPLY,
        Ops.CALL_REMINDER to Ops.CALL_REMINDER_REPLY,
        Ops.QUICK_GESTURES to Ops.QUICK_GESTURES_REPLY,
    )

    /** Forget the session key, as a real watch does on disconnect. */
    fun disconnect() { setKey(authkey) }
}
