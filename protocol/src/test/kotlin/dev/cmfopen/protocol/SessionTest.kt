package dev.cmfopen.protocol

import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class SessionTest {
    @Test fun pairsThenReconnectsWithTheStoredKey() = runBlocking {
        val sim = SimWatch()
        val first = Session(sim, timeoutMs = 2_000)
        var prompted = false
        val key = first.pair(onPrompt = { prompted = true })
        assertTrue(prompted)
        assertTrue(sim.timeSynced)
        assertEquals("1.0.1.77", first.firmwareVersion())
        assertEquals(Payloads.Battery(87, false), first.battery())

        sim.disconnect()
        val again = Session(sim, timeoutMs = 2_000)
        again.login(key)
        assertEquals(87, again.battery().level)
    }

    @Test fun distanceAndTemperatureCanUseDifferentUnits() = runBlocking {
        val sim = SimWatch()
        val session = Session(sim)
        session.pair()
        session.setUnits(miles = true, fahrenheit = false)
        assertEquals(mapOf(Ops.UNIT_LENGTH to "0101", Ops.UNIT_TEMPERATURE to "0100"), sim.units)
        session.setUnits(miles = false, fahrenheit = true)
        assertEquals(mapOf(Ops.UNIT_LENGTH to "0100", Ops.UNIT_TEMPERATURE to "0101"), sim.units)
    }

    @Test fun healthMonitoringSwitchesReachTheWatchByType() = runBlocking {
        val sim = SimWatch()
        val session = Session(sim)
        session.pair()
        session.setHeartRateMonitoring(true)
        session.setSpo2Monitoring(false)
        session.setStressMonitoring(true)
        assertEquals(mapOf(Payloads.Monitor.HEART_RATE to true, Payloads.Monitor.SPO2 to false, Payloads.Monitor.STRESS to true), sim.monitoring)
        session.setHeartRateMonitoring(false)
        assertEquals(false, sim.monitoring[Payloads.Monitor.HEART_RATE])
    }

    @Test fun settingsWritesSurviveEncryptionAndKeepTheSessionUsable() = runBlocking {
        val sim = SimWatch()
        val session = Session(sim, timeoutMs = 2_000)
        session.pair()
        session.setHealthAlerts(Payloads.HealthAlerts(hrLow = 40, hrHigh = 130, spo2Low = 85))
        session.setWaterReminder(Payloads.Reminder(true, 60, quiet = true, quietStartMin = 22 * 60, quietEndMin = 7 * 60))
        session.setStandReminder(Payloads.Reminder(false, 30))
        session.setWakeOnWristRaise(true)
        session.setTimeFormat(twelveHour = true)
        session.setGoals(Payloads.Goals(10_000, 8_000, 500))
        session.setAlarms(listOf(Payloads.Alarm(6, 45, days = Payloads.Days.EVERY_DAY)))
        assertEquals(
            mapOf(
                Ops.HEART_MONITORING_ALERTS to "01" + "28" + "82" + "ff" + "55" + "00000000",
                Ops.WATER_REMINDER_SET to "01003c" + "00013560" + "00006270",
                Ops.STANDING_REMINDER_SET to "00001e" + "00000000" + "00000000",
                Ops.WAKE_ON_WRIST_RAISE to "01",
                Ops.TIME_FORMAT to "01",
                Ops.GOALS_SET to "00002710" + "00001f40" + "01f4",
                Ops.ALARMS_SET to "00005eec" + "00017fff" +"00".repeat(24) + "00".repeat(8),
            ),
            sim.settings,
        )
        // The watch still answers a request after the writes.
        assertEquals(87, session.battery().level)
    }

    @Test fun crownShortcutRoundTrips() = runBlocking {
        val sim = SimWatch()
        val session = Session(sim)
        session.pair()
        val crown = listOf(
            Payloads.ButtonFunction(Payloads.Button.CROWN, Payloads.Scene.NORMAL, Payloads.Action.STOPWATCH),
            Payloads.ButtonFunction(Payloads.Button.CROWN, Payloads.Scene.CALL, Payloads.Action.REJECT_CALL),
            Payloads.ButtonFunction(Payloads.Button.CROWN, Payloads.Scene.MUSIC, Payloads.Action.NEXT),
        )
        session.setButtonFunctions(crown)
        assertEquals("12000d000000000012010200000000001202030000000000", Bytes.hex(sim.buttons.getValue(Payloads.Button.CROWN)))
        assertEquals(crown, session.buttonFunctions(Payloads.Button.CROWN))
    }

    @Test fun notificationsSurviveTheEmptyAckAndUnknownChatter() = runBlocking {
        val sim = SimWatch()
        val s = Session(sim, timeoutMs = 2_000)
        val unsolicited = ArrayList<Message>()
        s.onMessage { synchronized(unsolicited) { unsolicited += it } }
        s.pair()
        repeat(3) { s.notify("Text from Sam", "See you at 6 — bring the charger") }
        // A request after the acks proves the decoder is still in sync.
        assertEquals(87, s.battery().level)
        delay(100)
        assertEquals(3, sim.notifications.size)
        assertEquals("Text from Sam", sim.notifications[0].title)
        val ops = synchronized(unsolicited) { unsolicited.map { it.op }.toSet() }
        assertTrue(Ops.APP_NOTIFICATION_ACK in ops && Ops.UNKNOWN_LANGUAGE in ops, "got $ops")
    }

    @Test fun watchButtonsArriveAsUnsolicitedMessages() = runBlocking {
        val sim = SimWatch()
        val s = Session(sim, timeoutMs = 2_000)
        val pressed = ArrayList<WatchButton>()
        s.onMessage { m -> WatchButton.from(m)?.let { synchronized(pressed) { pressed += it } } }
        s.pair()
        sim.press(3)
        sim.press(0x42)
        delay(200)
        assertEquals(listOf("next", "raw:42"), synchronized(pressed) { pressed.map { it.id } })
    }

    /**
     * Stall diagnostic (issue #8). Pairs with the simulator, then withholds the reply to one
     * request and prints the session trace, the last step sent and the reply it was waiting for.
     * If an earlier step breaks, the trace ends at that step instead. See README "Debugging a stall".
     */
    @Test fun stalledExchangeShowsTheLastStepAndTheReplyItExpected() = runBlocking {
        val sim = SimWatch()
        val trace = ArrayList<String>()
        val s = Session(sim, timeoutMs = 500, log = { dir, text -> synchronized(trace) { trace += "$dir $text" } })
        try {
            s.pair()
            assertEquals(87, s.battery().level) // control: the same session answers a normal request
            sim.withhold += Ops.FIRMWARE_VERSION_RET
            val stall = assertFailsWith<java.util.concurrent.TimeoutException> { s.firmwareVersion() }
            println("stall: ${stall.message}")
            val lastSent = synchronized(trace) { trace.last { it.startsWith("->") } }
            assertTrue(lastSent.startsWith("-> FIRMWARE_VERSION_GET"), lastSent)
            assertEquals("no FIRMWARE_VERSION_RET reply to FIRMWARE_VERSION_GET", stall.message)
            assertEquals(listOf(Ops.FIRMWARE_VERSION_RET), sim.withheld)
        } finally {
            synchronized(trace) {
                println("-- session trace --")
                trace.forEach { println("  $it") }
                println("last step sent: ${trace.lastOrNull { it.startsWith("->") }}")
                println("withheld by sim: ${sim.withheld.map(Ops::nameOf)}")
            }
        }
    }

    @Test fun wrongSecretFailsCleanly() = runBlocking {
        val s = Session(SimWatch(), timeoutMs = 1_000)
        assertFailsWith<Exception> { s.pair(secret = ByteArray(16)) }
        Unit
    }
}
