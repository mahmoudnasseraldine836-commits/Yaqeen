package com.rakaat.counter

import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.tan

/**
 * Shia (Ja'fari) calculation methods, parameters as documented by praytimes.org.
 * Maghrib is when the sun is [maghribAngle] degrees below the horizon
 * (the redness in the east has gone), not at sunset.
 */
enum class CalcMethod(
    val fajrAngle: Double,
    val maghribAngle: Double,
    val ishaAngle: Double
) {
    LEVA(16.0, 4.0, 14.0),      // Leva Research Institute, Qom
    TEHRAN(17.7, 4.5, 14.0),    // Institute of Geophysics, University of Tehran
    // Fitted to the Lebanese Shia calendar (Jam'iyyat al-Ma'arij) for 6 cities on 27 Oct, 2 Nov and 7 Nov 2026:
    // Fajr 16.0° (exact in 18/18), Maghrib 4.5° (within 1 minute in 18/18). See PrayerSchedule.presetConfig for midnight.
    LEBANON(16.0, 4.5, 14.0)
}

/** The angles actually used for a calculation (a preset or the user's custom values). */
class CalcConfig(
    val fajrAngle: Double,
    val maghribAngle: Double,
    val ishaAngle: Double,
    /** false: midnight = middle of sunset→Fajr. true: middle of sunset→sunrise. */
    val midnightFromSunrise: Boolean,
    /** Minutes added to the midnight time (negative = earlier). */
    val midnightShiftMin: Int = 0
)

/** All values are local clock hours (e.g. 5.5 = 05:30). NaN when the sun never reaches the angle. */
class DayTimes(
    val fajr: Double,
    val sunrise: Double,
    val dhuhr: Double,
    val sunset: Double,
    val maghrib: Double,
    val isha: Double,
    val midnight: Double
)

/**
 * Offline astronomical calculation, a port of the algorithm used by PrayTimes.org.
 * Asr is not listed separately: in the Ja'fari schedule the time of Dhuhr+Asr runs from noon to sunset.
 */
object PrayerCalc {

    private const val RAD = Math.PI / 180.0
    private const val RISE_SET_ANGLE = 0.833

    private fun dsin(d: Double) = sin(d * RAD)
    private fun dcos(d: Double) = cos(d * RAD)
    private fun darcsin(x: Double) = asin(x) / RAD
    private fun darccos(x: Double) = acos(x) / RAD
    private fun darctan2(y: Double, x: Double) = atan2(y, x) / RAD

    private fun fix(a: Double, mode: Double): Double = a - mode * floor(a / mode)
    private fun fixAngle(a: Double) = fix(a, 360.0)
    private fun fixHour(a: Double) = fix(a, 24.0)

    private fun julian(year: Int, month: Int, day: Int): Double {
        var y = year
        var m = month
        if (m <= 2) {
            y -= 1
            m += 12
        }
        val a = floor(y / 100.0)
        val b = 2 - a + floor(a / 4.0)
        return floor(365.25 * (y + 4716)) + floor(30.6001 * (m + 1)) + day + b - 1524.5
    }

    fun compute(
        year: Int, month: Int, day: Int,
        lat: Double, lng: Double, tz: Double,
        method: CalcConfig
    ): DayTimes {
        val jd = julian(year, month, day) - lng / (15.0 * 24.0)

        // Returns (declination, equation of time) for a day fraction t.
        fun sunPosition(t: Double): Pair<Double, Double> {
            val d = jd + t - 2451545.0
            val g = fixAngle(357.529 + 0.98560028 * d)
            val q = fixAngle(280.459 + 0.98564736 * d)
            val l = fixAngle(q + 1.915 * dsin(g) + 0.020 * dsin(2 * g))
            val e = 23.439 - 0.00000036 * d
            val ra = darctan2(dcos(e) * dsin(l), dcos(l)) / 15.0
            val eqt = q / 15.0 - fixHour(ra)
            val decl = darcsin(dsin(e) * dsin(l))
            return Pair(decl, eqt)
        }

        fun midDay(t: Double): Double = fixHour(12 - sunPosition(t).second)

        fun sunAngleTime(angle: Double, t: Double, counterClockwise: Boolean): Double {
            val decl = sunPosition(t).first
            val noon = midDay(t)
            val term = (-dsin(angle) - dsin(decl) * dsin(lat)) / (dcos(decl) * dcos(lat))
            if (term.isNaN() || term < -1.0 || term > 1.0) return Double.NaN
            val delta = darccos(term) / 15.0
            return noon + if (counterClockwise) -delta else delta
        }

        // Start from rough times, then refine once (two passes are plenty).
        var tFajr = 5.0
        var tSunrise = 6.0
        var tDhuhr = 12.0
        var tSunset = 18.0
        var tMaghrib = 18.0
        var tIsha = 18.0

        var fajr = Double.NaN
        var sunrise = Double.NaN
        var dhuhr = Double.NaN
        var sunset = Double.NaN
        var maghrib = Double.NaN
        var isha = Double.NaN

        repeat(2) {
            fajr = sunAngleTime(method.fajrAngle, tFajr / 24.0, true)
            sunrise = sunAngleTime(RISE_SET_ANGLE, tSunrise / 24.0, true)
            dhuhr = midDay(tDhuhr / 24.0)
            sunset = sunAngleTime(RISE_SET_ANGLE, tSunset / 24.0, false)
            maghrib = sunAngleTime(method.maghribAngle, tMaghrib / 24.0, false)
            isha = sunAngleTime(method.ishaAngle, tIsha / 24.0, false)

            if (!fajr.isNaN()) tFajr = fajr
            if (!sunrise.isNaN()) tSunrise = sunrise
            if (!dhuhr.isNaN()) tDhuhr = dhuhr
            if (!sunset.isNaN()) tSunset = sunset
            if (!maghrib.isNaN()) tMaghrib = maghrib
            if (!isha.isNaN()) tIsha = isha
        }

        // Convert from GMT-based hours to local time.
        val shift = tz - lng / 15.0
        fajr += shift
        sunrise += shift
        dhuhr += shift
        sunset += shift
        maghrib += shift
        isha += shift

        // Ja'fari midnight: the middle of the night, from sunset to Fajr (default) or to sunrise.
        val nightEnd = if (method.midnightFromSunrise) sunrise else fajr
        val nightLength = fixHour(nightEnd - sunset)
        val midnight = sunset + nightLength / 2.0 + method.midnightShiftMin / 60.0

        return DayTimes(fajr, sunrise, dhuhr, sunset, maghrib, isha, midnight)
    }

    /** Minutes since 00:00 (rounded to the nearest minute), or null if the time does not exist. */
    fun minutes(t: Double): Int? {
        if (t.isNaN()) return null
        return floor((t + 0.5 / 60.0) * 60.0).toInt()
    }
}
