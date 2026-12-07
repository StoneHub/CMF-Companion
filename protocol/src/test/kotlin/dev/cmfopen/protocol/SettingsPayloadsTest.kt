package dev.cmfopen.protocol

import dev.cmfopen.protocol.Payloads.Alarm
import dev.cmfopen.protocol.Payloads.Days
import dev.cmfopen.protocol.Payloads.DndSchedule
import dev.cmfopen.protocol.Payloads.Goals
import dev.cmfopen.protocol.Payloads.HealthAlerts
import dev.cmfopen.protocol.Payloads.Reminder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/**
 * Byte-for-byte checks against the layouts Nothing X sends to the D399 at firmware 1.0.1.77
 * (scratchpad nx/settings_layouts.md). Expected bytes are written out by hand from that document,
 * not produced by the encoders under test. Replies are parsed with and without the leading 01.
 */
class SettingsPayloadsTest {
    private fun hex(b: ByteArray) = Bytes.hex(b)
    private fun bytes(s: String) = Bytes.fromHex(s)

    @Test fun healthSwitchIsTypeThenOn() {
        assertEquals("0101", hex(Payloads.healthSwitch(Payloads.Monitor.HEART_RATE, true)))
        assertEquals("0200", hex(Payloads.healthSwitch(Payloads.Monitor.SPO2, false)))
        assertEquals("04", hex(Payloads.healthSwitchGet(Payloads.Monitor.STRESS)))
    }

    @Test fun healthSwitchReplyParsesWithOrWithoutTypeAndLead() {
        assertEquals(true, Payloads.parseHealthSwitch(bytes("0401"), Payloads.Monitor.STRESS))
        assertEquals(false, Payloads.parseHealthSwitch(bytes("010400"), Payloads.Monitor.STRESS))
        assertEquals(true, Payloads.parseHealthSwitch(bytes("01"), Payloads.Monitor.STRESS))
        assertNull(Payloads.parseHealthSwitch(bytes("0201"), Payloads.Monitor.STRESS))
        assertNull(Payloads.parseHealthSwitch(ByteArray(0), Payloads.Monitor.STRESS))
    }

    @Test fun healthAlertsAreAlwaysTheFullRecord() {
        // 01, low (0 = off), high (FF = off), active high (FF = off), spo2 low, stress (FF off), 00 00 00
        assertEquals("01" + "00" + "ff" + "ff" + "00" + "ff" + "000000", hex(Payloads.healthAlerts(HealthAlerts())))
        val a = HealthAlerts(hrLow = 45, hrHigh = 120, hrActiveHigh = 175, spo2Low = 90, stress = true)
        assertEquals("01" + "2d" + "78" + "af" + "5a" + "50" + "000000", hex(Payloads.healthAlerts(a)))
    }

    @Test fun healthAlertsReplyParsesWithOrWithoutLead() {
        val a = HealthAlerts(hrLow = 45, hrHigh = 120, hrActiveHigh = 175, spo2Low = 90, stress = true)
        assertEquals(a, Payloads.parseHealthAlerts(bytes("012d78af5a50000000")))
        assertEquals(a, Payloads.parseHealthAlerts(bytes("2d78af5a50000000")))
        assertEquals(HealthAlerts(), Payloads.parseHealthAlerts(bytes("0100ffff00ff000000")))
        assertEquals(HealthAlerts(), Payloads.parseHealthAlerts(bytes("00ffff00ff000000")))
        assertNull(Payloads.parseHealthAlerts(bytes("01")))
    }

    @Test fun heartRateIntervalIsSecondsLittleEndian() {
        // 01 01, seconds LE32, 00 00 00 00
        assertEquals("0101" + "2c010000" + "00000000", hex(Payloads.heartRateInterval(5)))
        assertEquals("0001", hex(Payloads.HR_INTERVAL_GET))
        assertEquals(5, Payloads.parseHeartRateInterval(bytes("01" + "01" + "2c010000" + "00000000")))
        assertEquals(5, Payloads.parseHeartRateInterval(bytes("01" + "2c010000" + "00000000")))
        assertEquals(10, Payloads.parseHeartRateInterval(bytes("01" + "58020000" + "00000000")))
        assertNull(Payloads.parseHeartRateInterval(bytes("0100")))
    }

    @Test fun switchesAreLeadThenOn() {
        assertEquals("0101", hex(Payloads.switchSet(true)))
        assertEquals("0100", hex(Payloads.switchSet(false)))
        assertEquals("00", hex(Payloads.SETTING_GET))
        assertEquals(true, Payloads.parseSwitch(bytes("01")))
        assertEquals(false, Payloads.parseSwitch(bytes("0100")))
        assertEquals(true, Payloads.parseSwitch(bytes("0101")))
        assertNull(Payloads.parseSwitch(ByteArray(0)))
    }

    private val reminder = Reminder(true, 90, quiet = true, quietStartMin = 12 * 60 + 30, quietEndMin = 14 * 60, activeStartMin = 8 * 60, activeEndMin = 20 * 60)
    // 01, on, quiet, interval LE16, quiet start LE32, quiet end LE32, active start LE32, active end LE32 (seconds)
    private val reminderHex = "01" + "01" + "01" + "5a00" + "c8af0000" + "e0c40000" + "80700000" + "40190100"

    @Test fun reminderV2Layout() {
        assertEquals(reminderHex, hex(Payloads.reminder(reminder)))
        assertEquals(21, Payloads.reminder(Reminder(false)).size)
        // Defaults: off, 60 min, lunch quiet 12:00-14:00 (off), active 08:00-20:00
        assertEquals("01" + "00" + "00" + "3c00" + "c0a80000" + "e0c40000" + "80700000" + "40190100", hex(Payloads.reminder(Reminder(false))))
    }

    @Test fun reminderReplyParsesWithOrWithoutLead() {
        assertEquals(reminder, Payloads.parseReminder(bytes(reminderHex)))
        assertEquals(reminder, Payloads.parseReminder(bytes(reminderHex.substring(2))))
        assertNull(Payloads.parseReminder(bytes("0101")))
    }

    @Test fun wristRaiseDndAndTimeFormatAreOneByte() {
        assertEquals("01", hex(Payloads.onOff(true)))
        assertEquals("00", hex(Payloads.onOff(false)))
        assertEquals("00", hex(Payloads.timeFormat(twelveHour = false)))
        assertEquals("01", hex(Payloads.timeFormat(twelveHour = true)))
    }

    @Test fun goalsAre27Bytes() {
        // steps, distance m, calories, 1440, active minutes (all BE32), stand hours u8, six 01 flags
        val p = Payloads.goals(Goals(steps = 8000, distanceM = 5000, calories = 300, activeMinutes = 45))
        assertEquals("00001f40" + "00001388" + "0000012c" + "000005a0" + "0000002d" + "0c" + "010101010101", hex(p))
        assertFailsWith<IllegalArgumentException> { Payloads.goals(Goals(0, 5000, 300)) }
        assertFailsWith<IllegalArgumentException> { Payloads.goals(Goals(8000, 5000, 300, activeMinutes = 0)) }
    }

    @Test fun dndScheduleHoursAndMinutesAreSeparateFields() {
        // 01, always on, scheduled, start hour, start minute, end hour, end minute (LE32 each)
        val s = DndSchedule(alwaysOn = false, scheduled = true, startMin = 22 * 60 + 30, endMin = 7 * 60 + 15)
        val h = "01" + "00" + "01" + "16000000" + "1e000000" + "07000000" + "0f000000"
        assertEquals(h, hex(Payloads.dndSchedule(s)))
        assertEquals(s, Payloads.parseDndSchedule(bytes(h)))
        assertEquals(s, Payloads.parseDndSchedule(bytes(h.substring(2))))
        assertNull(Payloads.parseDndSchedule(bytes("0100")))
    }

    private val weekdays = Days.MON or Days.TUE or Days.WED or Days.THU or Days.FRI
    private val twoAlarms = listOf(Alarm(7, 30, true, weekdays, "Work", snooze = true, snoozeMin = 10), Alarm(22, 0, false))
    // time BE32, index, on, repeat (Monday = bit 0), snooze, label 32 bytes left-aligned, snooze minutes
    private val twoAlarmsHex =
        "00006978" + "00" + "01" + "1f" + "01" + "576f726b" + "00".repeat(28) + "0a" +
            "00013560" + "01" + "00" + "00" + "00" + "00".repeat(32) + "00"

    @Test fun alarmsAreFortyOneByteRecords() {
        val p = Payloads.alarms(twoAlarms)
        assertEquals(82, p.size)
        assertEquals(twoAlarmsHex, hex(p))
        assertEquals("1f", hex(byteArrayOf(Payloads.alarms(listOf(Alarm(6, 0, days = weekdays)))[6])))
        assertEquals(Days.SUN, 1 shl 6)
    }

    @Test fun noAlarmsIsOneZeroByte() {
        assertEquals("00", hex(Payloads.alarms(emptyList())))
    }

    @Test fun alarmLabelsAreCutTo30CharactersInA32ByteField() {
        val p = Payloads.alarms(listOf(Alarm(6, 0, label = "A".repeat(35))))
        assertEquals(41, p.size)
        assertEquals("41".repeat(30) + "0000", hex(p.copyOfRange(8, 40)))
    }

    @Test fun alarmLimitsAreChecked() {
        Payloads.alarms(List(Payloads.ALARMS_MAX) { Alarm(6, it) })
        assertFailsWith<IllegalArgumentException> { Payloads.alarms(List(Payloads.ALARMS_MAX + 1) { Alarm(6, it) }) }
        assertFailsWith<IllegalArgumentException> { Payloads.alarms(listOf(Alarm(24, 0))) }
    }

    @Test fun alarmReplyParsesWithOrWithoutALeadingByte() {
        assertEquals(twoAlarms, Payloads.parseAlarms(bytes(twoAlarmsHex)))
        assertEquals(twoAlarms, Payloads.parseAlarms(bytes("01$twoAlarmsHex")))
        assertEquals(emptyList(), Payloads.parseAlarms(bytes("00")))
        assertEquals(emptyList(), Payloads.parseAlarms(bytes("01")))
        assertEquals(emptyList(), Payloads.parseAlarms(ByteArray(0)))
    }
}
