package com.rakaat.counter

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.os.Handler
import android.os.Looper
import androidx.appcompat.app.AppCompatDelegate

class RakaatApp : Application() {
    private val widgetHandler = Handler(Looper.getMainLooper())
    private val redrawWidgets = Runnable {
        PrayerWidgetProvider.refreshAll(this)
        QuranWidgetProvider.refreshAll(this)
    }
    private var lastSystemNight = 0
    private fun refreshWidgetsSoon() {
        widgetHandler.removeCallbacks(redrawWidgets)
        widgetHandler.postDelayed(redrawWidgets, 100L)
    }
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val night = newConfig.uiMode and Configuration.UI_MODE_NIGHT_MASK
        if (night != lastSystemNight) {
            lastSystemNight = night
            refreshWidgetsSoon()
        }
    }

    private val scheduleListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key in setOf("theme_index", "night_mode", "oled_mode", "pixel_mode", "quran_font_face")) refreshWidgetsSoon()
        if (key != null && (key in listOf("lat", "lng", "method", "midnight_mode", "place") || key.startsWith("adj_") || key.startsWith("c_"))) {
            Adhan.schedule(this)
            PrayerNotification.refresh(this)
        }
    }
    override fun onCreate() {
        super.onCreate()
        // Rescue users who enabled Pixel Art on the previous crash-prone build.
        PixelUi.migrateFromUnsafeVersion(this)
        PixelUi.armLaunchGuard(this)
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: android.app.Activity, savedInstanceState: android.os.Bundle?) {}
            override fun onActivityStarted(activity: android.app.Activity) {}
            override fun onActivityResumed(activity: android.app.Activity) {
                try {
                    PixelUi.apply(activity)
                    PixelUi.clearLaunchGuardAfterFirstDraw(activity)
                } catch (t: Throwable) {
                    android.util.Log.e("YaqeenPixel", "Unable to start Pixel Art", t)
                    PixelUi.setEnabled(activity, false)
                }
            }
            override fun onActivityPaused(activity: android.app.Activity) {}
            override fun onActivityStopped(activity: android.app.Activity) {}
            override fun onActivitySaveInstanceState(activity: android.app.Activity, outState: android.os.Bundle) {}
            override fun onActivityDestroyed(activity: android.app.Activity) {}
        })
        // Apply the saved dark / light choice before any screen is shown.
        val prefs = getSharedPreferences("settings", Context.MODE_PRIVATE)
        AppCompatDelegate.setDefaultNightMode(
            prefs.getInt("night_mode", AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
        )
        // Location / method may have changed since the last alarm was set.
        Adhan.schedule(this)
        PrayerNotification.refresh(this)
        // Alarms are lost after a force-stop or some app updates; re-arm the daily reminders on every launch.
        try { Reminder.scheduleAll(this) } catch (t: Throwable) { android.util.Log.w("Yaqeen", "Reminders not scheduled", t) }
        prefs.registerOnSharedPreferenceChangeListener(scheduleListener)
        lastSystemNight = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        refreshWidgetsSoon()
    }
}
