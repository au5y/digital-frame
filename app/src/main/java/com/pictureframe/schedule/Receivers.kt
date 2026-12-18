package com.pictureframe.schedule

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import androidx.core.content.getSystemService
import com.pictureframe.MainActivity
import com.pictureframe.container
import kotlinx.coroutines.launch

/** Fires at the scheduled "on" time: wakes the screen and brings the frame to the front. */
class WakeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val c = context.container
        c.appScope.launch {
            try {
                wakeScreen(context)
                launchFrame(context, wake = true)
                c.wakeScheduler.reschedule(c.settings.current())
            } finally {
                pending.finish()
            }
        }
    }
}

/** Re-arms the alarm after reboot/update and auto-starts the frame if enabled. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val pending = goAsync()
        val c = context.container
        c.appScope.launch {
            try {
                val s = c.settings.current()
                c.wakeScheduler.reschedule(s)
                if (action == Intent.ACTION_BOOT_COMPLETED && s.autoStartOnBoot && c.accounts.current.signedIn.value) {
                    launchFrame(context, wake = false)
                }
            } finally {
                pending.finish()
            }
        }
    }
}

@Suppress("DEPRECATION")
private fun wakeScreen(context: Context) {
    val pm = context.getSystemService<PowerManager>() ?: return
    pm.newWakeLock(
        PowerManager.FULL_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP or PowerManager.ON_AFTER_RELEASE,
        "PictureFrame:wake",
    ).acquire(10_000L)
}

/** Needs "Display over other apps" on Android 10+ to start from the background. */
private fun launchFrame(context: Context, wake: Boolean) {
    context.startActivity(
        Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            .putExtra(MainActivity.EXTRA_WAKE, wake)
    )
}
