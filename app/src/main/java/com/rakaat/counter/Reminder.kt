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
 * Daily reminders. READ is the original Quran-reading reminder (same preference keys as before, so nothing
 * saved is lost); the other kinds use their own keys. Each kind has its own alarm, channel text and switch.
 */
object Reminder {
    enum class Kind(
        val prefix: String, val reqCode: Int, val notifId: Int, val defHour: Int, val defMin: Int,
        val titleRes: Int, val textRes: Int, val nameRes: Int, val skipIfRead: Boolean
    ) {
        READ("rem", 4102, 4101, 20, 0, R.string.rem_title, R.string.rem_text, R.string.rem_card_title, true),
        ADHKAR_AM("remk_am", 4112, 4111, 6, 0, R.string.rem_am_title, R.string.rem_am_text, R.string.rem_am_name, false),
        ADHKAR_PM("remk_pm", 4122, 4121, 17, 0, R.string.rem_pm_title, R.string.rem_pm_text, R.string.rem_pm_name, false),
        TASBIH("remk_ts", 4132, 4131, 21, 0, R.string.rem_ts_title, R.string.rem_ts_text, R.string.rem_ts_name, false),
        VERSE("remk_verse", 4142, 4141, 8, 0, R.string.rem_verse_title, R.string.rem_verse_text, R.string.rem_verse_name, false),
        DUA("remk_dua", 4152, 4151, 19, 0, R.string.rem_dua_title, R.string.rem_dua_text, R.string.rem_dua_name, false),
        PERSONAL_DUA("remk_prayer", 4162, 4161, 10, 0, R.string.rem_personal_dua_title, R.string.rem_personal_dua_text, R.string.rem_personal_dua_name, false);

        // READ keeps its historical key names.
        val kOn get() = if (this == READ) "rem_on" else prefix + "_on"
        val kHour get() = if (this == READ) "rem_hour" else prefix + "_hour"
        val kMin get() = if (this == READ) "rem_min" else prefix + "_min"
        val kDays get() = if (this == READ) "rem_days" else prefix + "_days"
    }

    private const val CHANNEL = "quran_reminder"
    private const val ALL_DAYS = 127
    const val EXTRA_KIND = "reminder_kind"

    val dayOrder = listOf(7, 1, 2, 3, 4, 5, 6)
    val dayNames = mapOf(
        7 to "السبت", 1 to "الأحد", 2 to "الاثنين", 3 to "الثلاثاء", 4 to "الأربعاء", 5 to "الخميس", 6 to "الجمعة"
    )

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun enabled(ctx: Context, k: Kind = Kind.READ) = prefs(ctx).getBoolean(k.kOn, false)
    fun hour(ctx: Context, k: Kind = Kind.READ) = prefs(ctx).getInt(k.kHour, k.defHour)
    fun minute(ctx: Context, k: Kind = Kind.READ) = prefs(ctx).getInt(k.kMin, k.defMin)

    /** Bit (dayOfWeek - 1) is set when the reminder is on that day (Calendar.SUNDAY = 1 ... SATURDAY = 7). */
    fun days(ctx: Context, k: Kind = Kind.READ) = prefs(ctx).getInt(k.kDays, ALL_DAYS)

    /** "08:00 · كل يوم" */
    fun summary(ctx: Context, k: Kind): String {
        val m = days(ctx, k)
        val d = if ((m and ALL_DAYS) == ALL_DAYS) ctx.getString(R.string.rem_every_day)
        else if ((m and ALL_DAYS) == 0) "—"
        else dayOrder.filter { (m and (1 shl (it - 1))) != 0 }.joinToString("، ") { dayNames[it] ?: "" }
        return "%02d:%02d".format(java.util.Locale.US, hour(ctx, k), minute(ctx, k)) + " · " + d
    }

    fun save(ctx: Context, on: Boolean, hour: Int, minute: Int, days: Int, k: Kind = Kind.READ) {
        prefs(ctx).edit().putBoolean(k.kOn, on).putInt(k.kHour, hour).putInt(k.kMin, minute)
            .putInt(k.kDays, days).apply()
        schedule(ctx, k)
    }

    fun canNotify(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun pending(ctx: Context, k: Kind): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, k.reqCode, Intent(ctx, ReminderReceiver::class.java).putExtra(EXTRA_KIND, k.name),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    fun scheduleAll(ctx: Context) = Kind.values().forEach { schedule(ctx, it) }

    /** Sets (or cancels) the next alarm. An inexact alarm is enough here, so no special permission is needed. */
    fun schedule(ctx: Context, k: Kind = Kind.READ) {
        val app = ctx.applicationContext
        val am = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.cancel(pending(app, k))
        if (!enabled(app, k)) return
        val mask = days(app, k)
        if ((mask and ALL_DAYS) == 0) return
        val now = System.currentTimeMillis()
        for (offset in 0..7) {
            val c = Calendar.getInstance()
            c.add(Calendar.DAY_OF_YEAR, offset)
            c.set(Calendar.HOUR_OF_DAY, hour(app, k)); c.set(Calendar.MINUTE, minute(app, k))
            c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0)
            val bit = 1 shl (c.get(Calendar.DAY_OF_WEEK) - 1)
            if (c.timeInMillis > now && (mask and bit) != 0) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, c.timeInMillis, pending(app, k))
                return
            }
        }
    }

    private fun todaySeed(): Int = ReadingDb.today()

    fun show(ctx: Context, k: Kind = Kind.READ) {
        if (!canNotify(ctx)) return
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, ctx.getString(R.string.rem_channel), NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
        var title = ctx.getString(k.titleRes)
        var body = ctx.getString(k.textRes)
        val openIntent = Intent(ctx, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        when (k) {
            Kind.VERSE -> {
                // Quran.isReady() is inexpensive; no synchronous import during BroadcastReceiver.
                if (Quran.isReady(ctx)) {
                    val global = Math.floorMod(todaySeed() * 31, Quran.EXPECTED_AYAT)
                    val (surah, index) = Quran.fromGlobal(ctx, global)
                    val ayah = Quran.ayah(ctx, surah, index)
                    if (ayah != null) {
                        val name = Quran.surah(ctx, surah)?.name.orEmpty()
                        body = ayah.text
                        title = "آية اليوم • $name ($index)"
                        openIntent.setClass(ctx, QuranReaderActivity::class.java)
                            .putExtra(QuranReaderActivity.EXTRA_SURAH, surah)
                            .putExtra(QuranReaderActivity.EXTRA_AYAH, index)
                    }
                }
            }
            Kind.DUA, Kind.PERSONAL_DUA -> {
                val items = Duas.list(ctx)
                if (items.isNotEmpty()) {
                    val offset = if (k == Kind.PERSONAL_DUA) 11 else 0
                    val chosen = items[Math.floorMod(todaySeed() + offset, items.size)]
                    body = chosen.title
                    openIntent.setClass(ctx, DuaActivity::class.java)
                        .putExtra(DuaActivity.EXTRA_ID, chosen.id)
                }
            }
            else -> Unit
        }
        val open = PendingIntent.getActivity(
            ctx, k.reqCode, openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        nm.notify(k.notifId, n)
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        // An alarm created by an older version has no extra: that one is the reading reminder.
        val kind = try {
            Reminder.Kind.valueOf(intent?.getStringExtra(Reminder.EXTRA_KIND) ?: Reminder.Kind.READ.name)
        } catch (e: Exception) { Reminder.Kind.READ }
        // The reading reminder stays quiet if the person has already read today.
        val alreadyRead = kind.skipIfRead &&
            try { ReadingDb.ayatOnDay(context, ReadingDb.today()) > 0 } catch (e: Exception) { false }
        if (Reminder.enabled(context, kind) && !alreadyRead) Reminder.show(context, kind)
        Reminder.schedule(context, kind)
    }
}

/** Re-creates the alarms after a reboot or a time / time-zone change. */
class ReminderBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        Reminder.scheduleAll(context)
        Adhan.schedule(context)
        PrayerNotification.refresh(context)
    }
}
