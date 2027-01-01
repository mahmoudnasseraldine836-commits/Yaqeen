package com.rakaat.counter

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Xml
import android.widget.RemoteViews
import org.xmlpull.v1.XmlPullParser
import java.time.LocalDate
import java.util.Random

/** Uses the original bundled Quran XML; no database or bitmap is required by the widget. */
class QuranWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        refreshAll(context, goAsync())
    }
    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            Intent.ACTION_DATE_CHANGED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED -> refreshAll(context, goAsync())
        }
    }
    companion object {
        private data class Entry(val surah: Int, val name: String, val ayah: Int, val text: String)
        private fun daily(ctx: Context): Entry {
            val choices = ArrayList<Entry>()
            ctx.assets.open(Quran.ASSET).use { input ->
                val parser = Xml.newPullParser()
                parser.setInput(input, "UTF-8")
                var surah = 0
                var name = ""
                while (parser.eventType != XmlPullParser.END_DOCUMENT) {
                    if (parser.eventType == XmlPullParser.START_TAG) {
                        if (parser.name == "sura") {
                            surah = parser.getAttributeValue(null, "index").toInt()
                            name = parser.getAttributeValue(null, "name")
                        } else if (parser.name == "aya") {
                            val text = parser.getAttributeValue(null, "text")
                            val ayah = parser.getAttributeValue(null, "index").toInt()
                            if (surah in 1..114 && text.isNotBlank() && text.length <= 100) choices.add(Entry(surah, name, ayah, text))
                        }
                    }
                    parser.next()
                }
            }
            require(choices.isNotEmpty())
            return choices[Random(LocalDate.now().toEpochDay()).nextInt(choices.size)]
        }
        fun refreshAll(context: Context, pending: android.content.BroadcastReceiver.PendingResult? = null) {
            val app = context.applicationContext
            val manager = AppWidgetManager.getInstance(app)
            val ids = manager.getAppWidgetIds(ComponentName(app, QuranWidgetProvider::class.java))
            if (ids.isEmpty()) { pending?.finish(); return }
            Thread {
                try {
                    val entry = daily(app)
                    val views = RemoteViews(app.packageName, WidgetAppearance.current(app).quranLayout)
                    if (PixelUi.isEnabled(app)) {
                        views.setInt(R.id.qwRoot, "setBackgroundResource", WidgetAppearance.pixelSurface(app))
                        views.setInt(R.id.qwBadge, "setBackgroundResource", WidgetAppearance.pixelIcon(app))
                    }
                    // RemoteViews cannot switch typefaces, so each font has its own TextView; show the chosen one.
                    val hafs = AppSettings.fontFace(app) == AppSettings.FACE_HAFS
                    views.setTextViewText(R.id.qwText, entry.text)
                    views.setTextViewText(R.id.qwTextHafs, entry.text)
                    views.setViewVisibility(R.id.qwText, if (hafs) android.view.View.GONE else android.view.View.VISIBLE)
                    views.setViewVisibility(R.id.qwTextHafs, if (hafs) android.view.View.VISIBLE else android.view.View.GONE)
                    views.setTextViewText(R.id.qwRef, app.getString(R.string.ayah_ref, entry.name, Quran.toArabicDigits(entry.ayah)))
                    val open = PendingIntent.getActivity(app, 2, Intent(app, QuranReaderActivity::class.java)
                        .putExtra(QuranReaderActivity.EXTRA_SURAH, entry.surah)
                        .putExtra(QuranReaderActivity.EXTRA_AYAH, entry.ayah), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                    views.setOnClickPendingIntent(R.id.qwRoot, open)
                    for (id in ids) manager.updateAppWidget(id, views)
                } catch (e: Exception) {
                    android.util.Log.e("QuranWidget", "Unable to load daily verse", e)
                    val views = RemoteViews(app.packageName, WidgetAppearance.current(app).quranLayout)
                    if (PixelUi.isEnabled(app)) {
                        views.setInt(R.id.qwRoot, "setBackgroundResource", WidgetAppearance.pixelSurface(app))
                        views.setInt(R.id.qwBadge, "setBackgroundResource", WidgetAppearance.pixelIcon(app))
                    }
                    views.setTextViewText(R.id.qwText, app.getString(R.string.widget_open_quran))
                    views.setViewVisibility(R.id.qwText, android.view.View.VISIBLE)
                    views.setViewVisibility(R.id.qwTextHafs, android.view.View.GONE)
                    val open = PendingIntent.getActivity(app, 3, Intent(app, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                    views.setOnClickPendingIntent(R.id.qwRoot, open)
                    for (id in ids) manager.updateAppWidget(id, views)
                } finally { pending?.finish() }
            }.start()
        }
    }
}
