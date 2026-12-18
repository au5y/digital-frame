package com.pictureframe.schedule

import com.pictureframe.data.settings.FrameSettings
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime

/** Screen on/off hours. Each day has an "on" and an "off" event; the latest past event wins. */
object Schedule {

    private data class Event(val at: LocalDateTime, val on: Boolean)

    fun isOff(s: FrameSettings, now: LocalDateTime = LocalDateTime.now()): Boolean {
        if (!active(s)) return false
        val last = events(s, now.toLocalDate().minusDays(1), 2).lastOrNull { !it.at.isAfter(now) }
        return last != null && !last.on
    }

    fun nextWake(s: FrameSettings, now: LocalDateTime = LocalDateTime.now()): LocalDateTime? =
        if (!active(s)) null else events(s, now.toLocalDate(), 3).firstOrNull { it.on && it.at.isAfter(now) }?.at

    fun nextSleep(s: FrameSettings, now: LocalDateTime = LocalDateTime.now()): LocalDateTime? =
        if (!active(s)) null else events(s, now.toLocalDate(), 3).firstOrNull { !it.on && it.at.isAfter(now) }?.at

    private fun active(s: FrameSettings) =
        s.scheduleEnabled && (s.onMinutes != s.offMinutes || s.weekendScheduleEnabled)

    private fun events(s: FrameSettings, from: LocalDate, days: Int): List<Event> =
        (0 until days).flatMap { d ->
            val day = from.plusDays(d.toLong())
            val weekend = day.dayOfWeek == DayOfWeek.SATURDAY || day.dayOfWeek == DayOfWeek.SUNDAY
            val (on, off) = if (weekend && s.weekendScheduleEnabled) s.weekendOnMinutes to s.weekendOffMinutes
            else s.onMinutes to s.offMinutes
            if (on == off) emptyList()
            else listOf(
                Event(day.atStartOfDay().plusMinutes(on.toLong()), true),
                Event(day.atStartOfDay().plusMinutes(off.toLong()), false),
            )
        }.sortedBy { it.at }

    fun formatMinutes(minutes: Int, use24h: Boolean): String {
        val h = minutes / 60
        val m = minutes % 60
        return if (use24h) "%02d:%02d".format(h, m)
        else "%d:%02d %s".format(if (h % 12 == 0) 12 else h % 12, m, if (h < 12) "AM" else "PM")
    }
}
