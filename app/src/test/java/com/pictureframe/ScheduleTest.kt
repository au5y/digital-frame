package com.pictureframe

import com.pictureframe.data.settings.FrameSettings
import com.pictureframe.schedule.Schedule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class ScheduleTest {
    // 2026-12-16 is a Wednesday, 2026-12-19 a Saturday.
    private val s = FrameSettings(scheduleEnabled = true, onMinutes = 7 * 60, offMinutes = 23 * 60)

    @Test fun disabledIsNeverOff() {
        assertFalse(Schedule.isOff(s.copy(scheduleEnabled = false), LocalDateTime.of(2026, 12, 16, 3, 0)))
        assertNull(Schedule.nextWake(s.copy(scheduleEnabled = false)))
    }

    @Test fun offOvernightOnDuringDay() {
        assertTrue(Schedule.isOff(s, LocalDateTime.of(2026, 12, 16, 3, 0)))
        assertTrue(Schedule.isOff(s, LocalDateTime.of(2026, 12, 16, 23, 30)))
        assertFalse(Schedule.isOff(s, LocalDateTime.of(2026, 12, 16, 7, 0)))
        assertFalse(Schedule.isOff(s, LocalDateTime.of(2026, 12, 16, 22, 59)))
    }

    @Test fun nextWakeIsNextMorning() {
        assertEquals(LocalDateTime.of(2026, 12, 17, 7, 0), Schedule.nextWake(s, LocalDateTime.of(2026, 12, 16, 23, 30)))
        assertEquals(LocalDateTime.of(2026, 12, 16, 7, 0), Schedule.nextWake(s, LocalDateTime.of(2026, 12, 16, 2, 0)))
    }

    @Test fun offWindowWithinDay() {
        val nap = s.copy(onMinutes = 14 * 60, offMinutes = 9 * 60) // off 09:00-14:00
        assertTrue(Schedule.isOff(nap, LocalDateTime.of(2026, 12, 16, 10, 0)))
        assertFalse(Schedule.isOff(nap, LocalDateTime.of(2026, 12, 16, 20, 0)))
    }

    @Test fun weekendHours() {
        val w = s.copy(weekendScheduleEnabled = true, weekendOnMinutes = 9 * 60, weekendOffMinutes = 24 * 60 - 1)
        assertTrue(Schedule.isOff(w, LocalDateTime.of(2026, 12, 19, 8, 0)))   // Sat 8am, wakes at 9
        assertFalse(Schedule.isOff(w, LocalDateTime.of(2026, 12, 18, 8, 0)))  // Fri 8am
        assertEquals(LocalDateTime.of(2026, 12, 19, 9, 0), Schedule.nextWake(w, LocalDateTime.of(2026, 12, 19, 1, 0)))
    }

    @Test fun formatsTimes() {
        assertEquals("7:05 AM", Schedule.formatMinutes(7 * 60 + 5, false))
        assertEquals("12:00 PM", Schedule.formatMinutes(12 * 60, false))
        assertEquals("12:30 AM", Schedule.formatMinutes(30, false))
        assertEquals("23:00", Schedule.formatMinutes(23 * 60, true))
    }
}
