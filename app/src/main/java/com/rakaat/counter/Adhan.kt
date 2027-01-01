package com.rakaat.counter

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import java.util.Calendar

/**
 * A notification at prayer time (text only: the app has no adhan recording). Times come from the same
 * PrayerSchedule the Home page uses, so they always agree with it. Off by default, one switch per prayer.
 * The alarm is inexact (no special permission), so Android may deliver it a little late in battery saver.
 */
object Adhan {
    /** Prayer indexes in PrayerSchedule: Fajr 0, Dhuhr 2, Maghrib 4, Isha 5. */
    val PRAYERS = intArrayOf(0, 2, 4, 5)

    private const val CHANNEL_VIBRATE = "adhan_alert_vibrate_v2"
    private const val CHANNEL_SILENT = "adhan_alert_novibrate_v2"
    private const val REQ = 4201
    private const val NOTIF_BASE = 4210
    const val EXTRA_IDX = "adhan_idx"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun enabled(ctx: Context, idx: Int) = prefs(ctx).getBoolean("adhan_$idx", false)
    fun anyEnabled(ctx: Context) = PRAYERS.any { enabled(ctx, it) }

    fun setEnabled(ctx: Context, idx: Int, on: Boolean) {
        prefs(ctx).edit().putBoolean("adhan_$idx", on).apply()
        schedule(ctx)
    }

    private fun pending(ctx: Context, idx: Int): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, REQ, Intent(ctx, AdhanReceiver::class.java).putExtra(EXTRA_IDX, idx),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    /** Cancels the old alarm and sets one for the next enabled prayer time. */
    fun schedule(ctx: Context) {
        val app = ctx.applicationContext
        val am = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.cancel(pending(app, 0))
        if (!anyEnabled(app)) return
        try {
            val s = PrayerSchedule.load(app)
            val now = System.currentTimeMillis()
            for (offset in 0..2) {
                val day = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, offset) }
                val start = PrayerSchedule.startOfDay(day)
                val ev = PrayerSchedule.eventsFor(s, day)
                var best: Pair<Long, Int>? = null
                for (i in PRAYERS) {
                    if (!enabled(app, i)) continue
                    val m = ev.getOrNull(i)?.minutes ?: continue
                    val t = start + m * 60_000L
                    if (t > now && (best == null || t < best.first)) best = t to i
                }
                if (best != null) {
                    val pi=pending(app,best.second)
                    try {
                        if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,best.first,pi)
                        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,best.first,pi)
                    } catch (_: SecurityException) { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,best.first,pi) }
                    return
                }
            }
        } catch (e: Exception) {
            // A failed calculation must never crash the app; the alarm is simply not set.
        }
    }

    fun show(ctx: Context, idx: Int) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val doVibrate = HapticSettings.enabled(ctx, "adhan")
        val channel = if (doVibrate) CHANNEL_VIBRATE else CHANNEL_SILENT
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(
                NotificationChannel(channel, ctx.getString(R.string.adhan_channel) +
                    (if (doVibrate) " – باهتزاز" else " – دون اهتزاز"), NotificationManager.IMPORTANCE_HIGH).apply {
                    enableVibration(doVibrate)
                    if (!doVibrate) vibrationPattern = longArrayOf(0L)
                }
            )
        }
        val open = PendingIntent.getActivity(
            ctx, REQ, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val name = ctx.getString(PrayerSchedule.NAME_RES[idx])
        val n = NotificationCompat.Builder(ctx, channel)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(ctx.getString(R.string.adhan_title, name))
            .setContentText(ctx.getString(R.string.adhan_text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        nm.notify(NOTIF_BASE + idx, n)
    }
}

class AdhanReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val idx = intent?.getIntExtra(Adhan.EXTRA_IDX, -1) ?: -1
        if (idx in Adhan.PRAYERS && Adhan.enabled(context, idx)) Adhan.show(context, idx)
        Adhan.schedule(context)
        PrayerNotification.refresh(context)
    }
}
