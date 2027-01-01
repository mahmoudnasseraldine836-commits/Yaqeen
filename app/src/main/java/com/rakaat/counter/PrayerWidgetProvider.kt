package com.rakaat.counter

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.widget.RemoteViews
import java.util.Calendar

/** Home-screen widget: today's prayer times in a richer card style. */
class PrayerWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        for (id in appWidgetIds) update(context, manager, id)
        scheduleNextRefresh(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_REFRESH,
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED -> refreshAll(context)
        }
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarmManager.cancel(refreshIntent(context))
    }

    companion object {
        const val ACTION_REFRESH = "com.rakaat.counter.WIDGET_REFRESH"

        // Fajr, sunrise, Dhuhr, sunset, Maghrib.
        private val COLUMN_EVENTS = intArrayOf(0, 1, 2, 3, 4)
        private val COLUMN_IDS = intArrayOf(R.id.wCol0, R.id.wCol1, R.id.wCol2, R.id.wCol3, R.id.wCol4)
        private val NAME_IDS = intArrayOf(R.id.wName0, R.id.wName1, R.id.wName2, R.id.wName3, R.id.wName4)
        private val TIME_IDS = intArrayOf(R.id.wTime0, R.id.wTime1, R.id.wTime2, R.id.wTime3, R.id.wTime4)

        fun refreshAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, PrayerWidgetProvider::class.java))
            if (ids.isEmpty()) return
            for (id in ids) update(context, manager, id)
            scheduleNextRefresh(context)
        }

        private fun update(context: Context, manager: AppWidgetManager, widgetId: Int) {
            try {
                updateInner(context, manager, widgetId)
            } catch (t: Throwable) {
                val v = RemoteViews(context.packageName, WidgetAppearance.current(context).prayerLayout)
                v.setTextViewText(R.id.wNextName, "Error: " + t.javaClass.simpleName)
                v.setTextViewText(R.id.wNextTime, t.message ?: "")
                manager.updateAppWidget(widgetId, v)
            }
        }

        private fun updateInner(context: Context, manager: AppWidgetManager, widgetId: Int) {
            val palette = WidgetAppearance.current(context)
            val views = RemoteViews(context.packageName, palette.prayerLayout)
            val settings = PrayerSchedule.load(context)
            val now = Calendar.getInstance()
            val events = PrayerSchedule.eventsFor(settings, now)
            val next = PrayerSchedule.next(settings, now)

            if (PixelUi.isEnabled(context)) {
                views.setInt(R.id.wRoot, "setBackgroundResource", WidgetAppearance.pixelSurface(context))
                views.setInt(R.id.wHijri, "setBackgroundResource", WidgetAppearance.pixelChip(context))
                views.setInt(R.id.wHeaderIcon, "setBackgroundResource", WidgetAppearance.pixelIcon(context))
            }

            views.setTextViewText(R.id.wTitle, "مواقيت الصلاة اليوم")
            views.setTextViewText(R.id.wHijri, HijriCalendar.label(context))

            if (next != null) {
                views.setTextViewText(R.id.wNextName, context.getString(R.string.next_time) + ": " + context.getString(next.nameRes))
                views.setTextViewText(
                    R.id.wNextTime,
                    context.getString(R.string.next_at) + " " + PrayerSchedule.format(context, next.minutes)
                )
                val remaining = next.targetMillis - System.currentTimeMillis()
                views.setChronometerCountDown(R.id.wChrono, true)
                views.setChronometer(R.id.wChrono, SystemClock.elapsedRealtime() + remaining, null, true)
            } else {
                views.setTextViewText(R.id.wNextName, "—")
                views.setTextViewText(R.id.wNextTime, "")
                views.setChronometer(R.id.wChrono, SystemClock.elapsedRealtime(), null, false)
            }

            for (i in COLUMN_EVENTS.indices) {
                val ev = events[COLUMN_EVENTS[i]]
                views.setTextViewText(NAME_IDS[i], context.getString(ev.nameRes))
                views.setTextViewText(TIME_IDS[i], PrayerSchedule.format(context, ev.minutes))
                val highlighted = next != null && next.index == ev.index
                views.setTextColor(NAME_IDS[i], if (highlighted) palette.accent else palette.muted)
                views.setTextColor(TIME_IDS[i], if (highlighted) palette.accent else palette.text)
            }



            val open = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.wRoot, open)

            manager.updateAppWidget(widgetId, views)
        }

        private fun refreshIntent(context: Context): PendingIntent {
            val intent = Intent(context, PrayerWidgetProvider::class.java).setAction(ACTION_REFRESH)
            return PendingIntent.getBroadcast(
                context,
                1,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        private fun scheduleNextRefresh(context: Context) {
            try {
                val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
                val next = PrayerSchedule.next(PrayerSchedule.load(context), Calendar.getInstance())
                val midnight = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, 1); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
                val triggerAt = minOf(next?.targetMillis ?: midnight, midnight) + 3_000L
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC, triggerAt, refreshIntent(context))
            } catch (_: Exception) {
            }
        }
    }
}
