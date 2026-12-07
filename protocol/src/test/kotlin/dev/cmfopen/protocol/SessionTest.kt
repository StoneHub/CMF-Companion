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
