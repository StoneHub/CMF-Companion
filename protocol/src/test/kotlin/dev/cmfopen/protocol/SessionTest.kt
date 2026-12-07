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

    /** Pair a session with a simulator whose setting replies do or don't keep the leading 01. */
    private suspend fun paired(replyLead: Boolean): Pair<SimWatch, Session> {
        val sim = SimWatch().apply { this.replyLead = replyLead }
        val session = Session(sim, timeoutMs = 2_000)
        session.pair()
        return sim to session
    }

    private fun bothReplyForms(block: suspend (SimWatch, Session) -> Unit) = runBlocking {
        for (lead in listOf(true, false)) {
            val (sim, session) = paired(lead)
            block(sim, session)
        }
    }

    @Test fun healthSwitchesRoundTripByType() = bothReplyForms { sim, s ->
        s.setHealthSwitch(Payloads.Monitor.HEART_RATE, true)
        s.setHealthSwitch(Payloads.Monitor.SPO2, false)
        s.setHealthSwitch(Payloads.Monitor.STRESS, true)
        assertEquals(mapOf(Payloads.Monitor.HEART_RATE to true, Payloads.Monitor.SPO2 to false, Payloads.Monitor.STRESS to true), sim.monitoring)
        assertEquals(true, s.healthSwitch(Payloads.Monitor.HEART_RATE))
        assertEquals(false, s.healthSwitch(Payloads.Monitor.SPO2))
        assertEquals(true, s.healthSwitch(Payloads.Monitor.STRESS))
    }

    @Test fun healthParamsRoundTrip() = bothReplyForms { sim, s ->
        assertEquals(Payloads.HealthAlerts(), s.healthAlerts())
        val a = Payloads.HealthAlerts(hrLow = 40, hrHigh = 130, spo2Low = 85, stress = true)
        s.setHealthAlerts(a)
        assertEquals("01" + "28" + "82" + "ff" + "55" + "50" + "000000", sim.settings[Ops.HEALTH_PARAMS])
        assertEquals(a, s.healthAlerts())
    }

    @Test fun remindersV2RoundTrip() = bothReplyForms { sim, s ->
        assertEquals(Payloads.Reminder(false), s.standReminder())
        val stand = Payloads.Reminder(true, 45, quiet = true, activeStartMin = 9 * 60, activeEndMin = 18 * 60)
        val water = Payloads.Reminder(true, 120)
        s.setStandReminder(stand)
        s.setWaterReminder(water)
        assertEquals(Bytes.hex(Payloads.reminder(stand)), sim.settings[Ops.STAND_REMINDER])
        assertEquals(stand, s.standReminder())
        assertEquals(water, s.waterReminder())
        // Nothing goes to Gadgetbridge's V1 opcodes.
        assertTrue(Ops.STAND_REMINDER_V1 !in sim.settings && Ops.WATER_REMINDER_V1 !in sim.settings)
    }

    @Test fun alarmsRoundTrip() = bothReplyForms { sim, s ->
        assertEquals(emptyList(), s.alarms())
        val alarms = listOf(
            Payloads.Alarm(6, 45, days = Payloads.Days.EVERY_DAY, label = "Gym", snooze = true, snoozeMin = 5),
            Payloads.Alarm(9, 0, enabled = false, days = Payloads.Days.SAT or Payloads.Days.SUN),
        )
        s.setAlarms(alarms)
        assertEquals(82, sim.settings.getValue(Ops.ALARMS_SET).length / 2)
        assertEquals(alarms, s.alarms())
        s.setAlarms(emptyList())
        assertEquals("00", sim.settings[Ops.ALARMS_SET])
        assertEquals(emptyList(), s.alarms())
    }

    @Test fun dndAndScheduleRoundTrip() = bothReplyForms { sim, s ->
        val acks = ArrayList<Op>()
        s.onMessage { synchronized(acks) { acks += it.op } }
        assertEquals(false, s.dnd())
        s.setDnd(true)
        assertEquals(true, s.dnd())
        assertTrue(synchronized(acks) { Ops.DND_ACK in acks })
        val sched = Payloads.DndSchedule(alwaysOn = true, scheduled = true, startMin = 23 * 60, endMin = 6 * 60 + 30)
        s.setDndSchedule(sched)
        assertEquals("01" + "01" + "01" + "17000000" + "00000000" + "06000000" + "1e000000", sim.settings[Ops.DND_SCHEDULE])
        assertEquals(sched, s.dndSchedule())
    }

    @Test fun simpleSwitchesAndIntervalRoundTrip() = bothReplyForms { sim, s ->
        assertEquals(5, s.heartRateInterval())
        s.setHeartRateInterval(10)
        assertEquals("0101" + "58020000" + "00000000", sim.settings[Ops.HR_INTERVAL])
        assertEquals(10, s.heartRateInterval())
        s.setSleepMonitoring(false)
        assertEquals(false, s.sleepMonitoring())
        s.setWorkoutDetection(true)
        assertEquals(true, s.workoutDetection())
        s.setCallReminder(false)
        assertEquals(false, s.callReminder())
        s.setQuickGestures(true)
        assertEquals(true, s.quickGestures())
        s.setWakeOnWristRaise(false)
        assertEquals("00", sim.settings[Ops.WAKE_ON_WRIST_RAISE])
        assertEquals(false, s.wakeOnWristRaise())
    }

    @Test fun writeOnlySettingsUseNothingXLayouts() = bothReplyForms { sim, s ->
        s.setTimeFormat(twelveHour = true)
        s.setGoals(Payloads.Goals(10_000, 8_000, 500))
        assertEquals("01", sim.settings[Ops.TIME_FORMAT])
        assertEquals("00002710" + "00001f40" + "000001f4" + "000005a0" + "0000001e" + "0c" + "010101010101", sim.settings[Ops.GOALS_SET])
        assertEquals(87, s.battery().level)
    }

    @Test fun unansweredSettingsReadTimesOutQuickly() = runBlocking {
        val sim = SimWatch()
        val s = Session(sim, timeoutMs = 500)
        s.pair()
        sim.withhold += Ops.HEALTH_PARAMS_REPLY
        val e = assertFailsWith<java.util.concurrent.TimeoutException> { s.healthAlerts() }
        assertEquals("no HEALTH_PARAMS_REPLY reply to HEALTH_PARAMS", e.message)
        // The next read still works.
        assertEquals(true, s.callReminder())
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
