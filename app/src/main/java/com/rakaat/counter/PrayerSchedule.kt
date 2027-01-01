package com.rakaat.counter

import android.content.Context
import android.content.SharedPreferences
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * Loads the user's location and calculation settings and turns them into the list of times for a day.
 * Used by both the Home page and the home-screen widget, so they always agree.
 */
object PrayerSchedule {

    const val PREFS = "settings"
    const val DEFAULT_LAT = 33.8938   // Beirut
    const val DEFAULT_LNG = 35.5018

    /** Index in the method list: 0 Leva, 1 Tehran, 2 Lebanon, 3 custom. */
    const val METHOD_LEBANON = 2
    const val METHOD_CUSTOM = 3
    const val DEFAULT_METHOD = METHOD_LEBANON

    /** Order: Fajr, sunrise, Dhuhr, sunset, Maghrib, Isha, midnight. */
    const val EV_COUNT = 7
    const val IDX_MIDNIGHT = 6

    val NAME_RES = intArrayOf(
        R.string.t_fajr, R.string.t_sunrise, R.string.t_dhuhr, R.string.t_sunset,
        R.string.t_maghrib, R.string.t_isha, R.string.t_midnight
    )

    class Ev(val index: Int, val nameRes: Int, val minutes: Int?)

    class Next(val index: Int, val nameRes: Int, val minutes: Int, val targetMillis: Long)

    class Settings(
        val lat: Double,
        val lng: Double,
        val hasLocation: Boolean,
        val place: String?,
        val method: Int,
        val config: CalcConfig,
        val adj: IntArray
    )

    fun prefs(ctx: Context): SharedPreferences =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun presetConfig(method: Int, midnightFromSunrise: Boolean): CalcConfig {
        val m = CalcMethod.values()[method.coerceIn(0, CalcMethod.values().size - 1)]
        // The Lebanese calendar's midnight is 45 minutes before the middle of sunset→sunrise
        // (equal to Dhuhr + 11:15 in all 18 rows checked). The midnight toggle does not apply to it.
        if (method == METHOD_LEBANON) {
            return CalcConfig(m.fajrAngle, m.maghribAngle, m.ishaAngle, true, -45)
        }
        return CalcConfig(m.fajrAngle, m.maghribAngle, m.ishaAngle, midnightFromSunrise)
    }

    fun load(ctx: Context): Settings {
        val p = prefs(ctx)
        val has = p.contains("lat") && p.contains("lng")
        val lat = if (has) p.getString("lat", null)?.toDoubleOrNull() ?: DEFAULT_LAT else DEFAULT_LAT
        val lng = if (has) p.getString("lng", null)?.toDoubleOrNull() ?: DEFAULT_LNG else DEFAULT_LNG
        val method = p.getInt("method", DEFAULT_METHOD)
        val midnightFromSunrise = p.getInt("midnight_mode", 0) == 1

        val config = if (method == METHOD_CUSTOM) {
            CalcConfig(
                p.getString("c_fajr", null)?.toDoubleOrNull() ?: 18.0,
                p.getString("c_maghrib", null)?.toDoubleOrNull() ?: 4.3,
                p.getString("c_isha", null)?.toDoubleOrNull() ?: 14.0,
                midnightFromSunrise,
                p.getInt("c_mid_shift", 0)
            )
        } else {
            presetConfig(method, midnightFromSunrise)
        }

        val adj = IntArray(EV_COUNT) { p.getInt("adj_$it", 0) }
        return Settings(lat, lng, has, p.getString("place", null), method, config, adj)
    }

    fun eventsFor(s: Settings, day: Calendar): List<Ev> {
        val noon = day.clone() as Calendar
        noon.set(Calendar.HOUR_OF_DAY, 12)
        noon.set(Calendar.MINUTE, 0)
        val tz = TimeZone.getDefault().getOffset(noon.timeInMillis) / 3_600_000.0

        val t = PrayerCalc.compute(
            day.get(Calendar.YEAR), day.get(Calendar.MONTH) + 1, day.get(Calendar.DAY_OF_MONTH),
            s.lat, s.lng, tz, s.config
        )
        val raw = listOf(t.fajr, t.sunrise, t.dhuhr, t.sunset, t.maghrib, t.isha, t.midnight)
        return raw.mapIndexed { i, v ->
            Ev(i, NAME_RES[i], PrayerCalc.minutes(v)?.let { it + s.adj[i] })
        }
    }

    fun startOfDay(day: Calendar): Long {
        val c = day.clone() as Calendar
        c.set(Calendar.HOUR_OF_DAY, 0)
        c.set(Calendar.MINUTE, 0)
        c.set(Calendar.SECOND, 0)
        c.set(Calendar.MILLISECOND, 0)
        return c.timeInMillis
    }

    /** The next time that is still ahead (midnight is not counted); tomorrow's Fajr if today is over. */
    fun next(s: Settings, now: Calendar): Next? {
        val dayStart = startOfDay(now)
        val nowMs = now.timeInMillis
        for (e in eventsFor(s, now)) {
            if (e.index == IDX_MIDNIGHT) continue
            val m = e.minutes ?: continue
            val target = dayStart + m * 60_000L
            if (target > nowMs) return Next(e.index, e.nameRes, m, target)
        }
        val tomorrow = (now.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, 1) }
        val fajr = eventsFor(s, tomorrow)[0]
        val m = fajr.minutes ?: return null
        return Next(0, fajr.nameRes, m, startOfDay(tomorrow) + m * 60_000L)
    }

    fun format(ctx: Context, minutes: Int?): String {
        if (minutes == null) return "--:--"
        val m = ((minutes % 1440) + 1440) % 1440
        val h24 = m / 60
        val h12 = if (h24 % 12 == 0) 12 else h24 % 12
        val suffix = ctx.getString(if (h24 < 12) R.string.am else R.string.pm)
        return String.format(Locale.US, "%d:%02d %s", h12, m % 60, suffix)
    }
}
