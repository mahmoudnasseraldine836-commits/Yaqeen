package com.rakaat.counter

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import java.util.Calendar

/** Optional silent, ongoing daily schedule; the compact state highlights the next actual prayer.
 * The countdown is shown by Android's chronometer (where supported) as well as in summary text.
 */
object PrayerNotification {
    private const val ID = 4290
    private const val CHANNEL = "prayer_schedule_v1"
    private const val REFRESH_MS = 30L * 60_000L
    // Sunrise and sunset are schedule events, but they are not prayers.
    private val prayerIndices = listOf(0, 2, 4, 5)

    private fun prefs(c: Context) = c.getSharedPreferences("settings", Context.MODE_PRIVATE)
    fun enabled(c: Context) = prefs(c).getBoolean("prayer_notification", false)
    fun setEnabled(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean("prayer_notification", on).apply()
        refresh(c)
    }

    private fun pending(c: Context) = PendingIntent.getBroadcast(
        c, ID, Intent(c, PrayerNotificationReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun nextPrayer(s: PrayerSchedule.Settings, now: Calendar): PrayerSchedule.Next? {
        for (offset in 0..1) {
            val day = (now.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, offset) }
            val start = PrayerSchedule.startOfDay(day)
            val events = PrayerSchedule.eventsFor(s, day)
            val choices = prayerIndices.mapNotNull { i ->
                val item = events.getOrNull(i) ?: return@mapNotNull null
                val minutes = item.minutes ?: return@mapNotNull null
                val time = start + minutes * 60_000L
                if (time > now.timeInMillis) PrayerSchedule.Next(i, item.nameRes, minutes, time)
                else null
            }
            if (choices.isNotEmpty()) return choices.minByOrNull { it.targetMillis }
        }
        return null
    }

    private fun remaining(target: Long, now: Long): String {
        val minutes = ((target - now).coerceAtLeast(0L) + 59_999L) / 60_000L
        if (minutes < 60) return "متبقي $minutes دقيقة"
        val hours = minutes / 60
        val rest = minutes % 60
        return if (rest == 0L) "متبقي $hours ساعة" else "متبقي $hours س و $rest د"
    }

    fun refresh(c: Context) {
        val ctx = c.applicationContext
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = pending(ctx)
        am.cancel(pi)
        if (!enabled(ctx) || !Reminder.canNotify(ctx)) {
            nm.cancel(ID)
            return
        }
        try {
            val now = Calendar.getInstance()
            val settings = PrayerSchedule.load(ctx)
            val events = PrayerSchedule.eventsFor(settings, now)
            val lines = events.map {
                ctx.getString(it.nameRes) + "  " + PrayerSchedule.format(ctx, it.minutes)
            }
            val next = nextPrayer(settings, now)
            val summary = next?.let {
                "الصلاة القادمة: ${ctx.getString(it.nameRes)} • ${PrayerSchedule.format(ctx, it.minutes)} • ${remaining(it.targetMillis, now.timeInMillis)}"
            } ?: "مواقيت الصلاة اليوم"

            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "مواقيت الصلاة", NotificationManager.IMPORTANCE_LOW).apply {
                    setSound(null, null)
                    enableVibration(false)
                }
            )
            val open = PendingIntent.getActivity(
                ctx, ID, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val style = NotificationCompat.InboxStyle().setBigContentTitle("مواقيت الصلاة اليوم")
            lines.forEach { style.addLine(it) }
            val builder = NotificationCompat.Builder(ctx, CHANNEL)
                .setSmallIcon(R.drawable.ic_notify)
                .setContentTitle("يقين • مواقيت الصلاة")
                .setContentText(summary)
                .setStyle(style)
                .setContentIntent(open)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
            if (next != null) {
                // Android can update this clock without the app waking each minute.
                builder.setWhen(next.targetMillis)
                    .setShowWhen(true)
                    .setUsesChronometer(true)
                    .setChronometerCountDown(true)
            } else builder.setShowWhen(false)
            nm.notify(ID, builder.build())

            val midnight = (now.clone() as Calendar).apply {
                add(Calendar.DAY_OF_MONTH, 1)
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 1)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            val transition = (next?.targetMillis ?: midnight) + 1000L
            val refreshAt = minOf(midnight, transition, now.timeInMillis + REFRESH_MS)
            // Android may defer this alarm on battery-saving devices; the chronometer still counts down.
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, refreshAt, pi)
        } catch (_: Exception) {
            // An unavailable calculation or OEM notification issue must not crash the app.
        }
    }
}

class PrayerNotificationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) { PrayerNotification.refresh(context) }
}
