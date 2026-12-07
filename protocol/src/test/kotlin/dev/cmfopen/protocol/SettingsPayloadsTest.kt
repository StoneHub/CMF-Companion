package dev.cmfopen.protocol

import dev.cmfopen.protocol.Payloads.Alarm
import dev.cmfopen.protocol.Payloads.Days
import dev.cmfopen.protocol.Payloads.Goals
import dev.cmfopen.protocol.Payloads.HealthAlerts
import dev.cmfopen.protocol.Payloads.Reminder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * Byte-for-byte checks against the layouts in Gadgetbridge's CMF Watch Pro support
 * (CmfPreferences.java, CmfWatchProSupport.onSetAlarms). Expected bytes are written out by hand
 * from Gadgetbridge's ByteBuffer calls, not produced by the encoders under test.
 */
class SettingsPayloadsTest {
    private fun hex(b: ByteArray) = Bytes.hex(b)

    @Test fun monitoringIsTypeThenOnByte() {
        // onSetHeartRateMeasurementInterval / setSpo2MonitoringInterval / setStressMonitoringInterval
        assertEquals("0101", hex(Payloads.monitoring(Payloads.Monitor.HEART_RATE, true)))
        assertEquals("0100", hex(Payloads.monitoring(Payloads.Monitor.HEART_RATE, false)))
        assertEquals("0201", hex(Payloads.monitoring(Payloads.Monitor.SPO2, true)))
        assertEquals("0400", hex(Payloads.monitoring(Payloads.Monitor.STRESS, false)))
    }

    @Test fun healthAlertsAllOffIsOneZeroByte() {
        assertEquals("00", hex(Payloads.healthAlerts(HealthAlerts())))
    }

    @Test fun healthAlertsAreNineBytesWithFfForOffHighThresholds() {
        // 01, low, high (FF if 0), active high (FF if 0), spo2, 00 00 00 00
        assertEquals("012dffaf5a00000000", hex(Payloads.healthAlerts(HealthAlerts(hrLow = 45, hrActiveHigh = 175, spo2Low = 90))))
        assertEquals("010078ff0000000000", hex(Payloads.healthAlerts(HealthAlerts(hrHigh = 120))))
    }

    @Test fun reminderWithQuietWindow() {
        // on, interval u16, start u32 s, end u32 s: 90 min, 12:30-14:00
        val r = Reminder(enabled = true, intervalMin = 90, quiet = true, quietStartMin = 12 * 60 + 30, quietEndMin = 14 * 60)
        assertEquals("01" + "005a" + "0000afc8" + "0000c4e0", hex(Payloads.reminder(r)))
    }

    @Test fun reminderQuietTimesAreZeroUnlessReminderAndQuietAreOn() {
        assertEquals("01" + "002d" + "00000000" + "00000000", hex(Payloads.reminder(Reminder(true, 45, quiet = false))))
        assertEquals("00" + "003c" + "00000000" + "00000000", hex(Payloads.reminder(Reminder(false, 60, quiet = true))))
    }

    @Test fun reminderIntervalIsLimitedTo180Minutes() {
        assertEquals(11, Payloads.reminder(Reminder(true, 0)).size)
        assertEquals("01" + "00b4" + "00000000" + "00000000", hex(Payloads.reminder(Reminder(true, 180))))
        assertFailsWith<IllegalArgumentException> { Payloads.reminder(Reminder(true, 181)) }
        assertFailsWith<IllegalArgumentException> { Payloads.reminder(Reminder(true, -1)) }
    }

    @Test fun wristRaiseAndTimeFormatAreOneByte() {
        assertEquals("01", hex(Payloads.wakeOnWristRaise(true)))
        assertEquals("00", hex(Payloads.wakeOnWristRaise(false)))
        // 24h -> 00, 12h -> 01
        assertEquals("00", hex(Payloads.timeFormat(twelveHour = false)))
        assertEquals("01", hex(Payloads.timeFormat(twelveHour = true)))
    }

    @Test fun goalsLayout() {
        // 00 00, steps u16, 00 00, distance u16, calories u16
        assertEquals("0000" + "1f40" + "0000" + "1388" + "012c", hex(Payloads.goals(Goals(steps = 8000, distanceM = 5000, calories = 300))))
        assertFailsWith<IllegalArgumentException> { Payloads.goals(Goals(0, 5000, 300)) }
        assertFailsWith<IllegalArgumentException> { Payloads.goals(Goals(70_000, 5000, 300)) }
    }

    @Test fun alarmsAreFortyByteRecords() {
        val weekdays = Days.MON or Days.TUE or Days.WED or Days.THU or Days.FRI
        val p = Payloads.alarms(listOf(Alarm(7, 30, true, weekdays, "Work"), Alarm(22, 0, false)))
        assertEquals(80, p.size)
        val zeros24 = "00".repeat(24)
        // time u32 s, index, on, repeat, FF, 24 x 00, label right-aligned in 8 bytes
        assertEquals("00006978" + "00" + "01" + "1f" + "ff" + zeros24 + "00000000" + "576f726b", hex(p.copyOfRange(0, 40)))
        assertEquals("00013560" + "01" + "00" + "00" + "ff" + zeros24 + "0000000000000000", hex(p.copyOfRange(40, 80)))
    }

    @Test fun alarmLabelsAreCutToEightBytes() {
        val p = Payloads.alarms(listOf(Alarm(6, 0, label = "Breakfast!")))
        assertEquals("427265616b666173", hex(p.copyOfRange(32, 40)))
    }

    @Test fun noAlarmsIsAnEmptyPayloadAndSixIsTooMany() {
        assertEquals("", hex(Payloads.alarms(emptyList())))
        assertFailsWith<IllegalArgumentException> { Payloads.alarms(List(6) { Alarm(6, it) }) }
        assertFailsWith<IllegalArgumentException> { Payloads.alarms(listOf(Alarm(24, 0))) }
    }
}
