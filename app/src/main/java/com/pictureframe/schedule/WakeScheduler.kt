package com.pictureframe.schedule

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.getSystemService
import com.pictureframe.data.settings.FrameSettings
import java.time.LocalDateTime
import java.time.ZoneId

/** Sets an exact alarm for the next "screen on" time. */
class WakeScheduler(private val context: Context) {

    fun reschedule(s: FrameSettings) {
        val am = context.getSystemService<AlarmManager>() ?: return
        val pi = PendingIntent.getBroadcast(
            context, 1, Intent(context, WakeReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        am.cancel(pi)
        val next = Schedule.nextWake(s, LocalDateTime.now().plusSeconds(30)) ?: return
        val at = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }
}
