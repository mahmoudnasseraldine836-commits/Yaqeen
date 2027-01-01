package com.rakaat.counter

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import java.time.LocalDate
import java.time.ZoneId
import java.time.chrono.HijrahDate
import java.time.temporal.ChronoField

/** Published civil-date calendars: Lebanon for Khamenei/Fadlallah, Najaf for Sistani. */
object HijriCalendar {
    private val names = arrayOf("محرم", "صفر", "ربيع الأول", "ربيع الآخر", "جمادى الأولى", "جمادى الآخرة", "رجب", "شعبان", "رمضان", "شوال", "ذو القعدة", "ذو الحجة")
    private val ids = listOf("khamenei", "sistani", "fadlallah")
    private const val PREFS = "hijri_calendar"
    private const val INTERVAL = 30 * 60 * 1000L
    private const val RETRY = 60 * 1000L
    @Volatile private var fetching = false
    @Volatile private var lastAttempt = 0L
    @Volatile private var cachedRaw: String? = null
    @Volatile private var cachedMonths: Map<String, Month> = emptyMap()
    private data class Month(val start: LocalDate, val year: Int, val month: Int, val observed: LocalDate?)
    private fun zone(id: String) = ZoneId.of(if (id == "sistani") "Asia/Baghdad" else "Asia/Beirut")
    private fun parse(raw: String): Map<String, Month> {
        val root = JSONObject(raw)
        require(root.getInt("schema_version") == 1)
        val calendars = root.getJSONObject("maraji")
        return ids.associateWith { id ->
            val item = calendars.getJSONObject(id)
            require(item.getString("region") == if (id == "sistani") "IQ" else "LB")
            require(item.getString("timezone") == zone(id).id)
            require(item.getString("status") == if (id == "khamenei") "published_local_calendar" else "official_calendar")
            val source = URL(item.getString("source"))
            val allowed = when (id) {
                "khamenei" -> setOf("almaaref.org.lb", "www.almaaref.org.lb")
                "sistani" -> setOf("sistani.org", "www.sistani.org")
                else -> setOf("bayynat.org.lb", "www.bayynat.org.lb")
            }
            require(source.protocol == "https" && source.host in allowed)
            val start = LocalDate.parse(item.getString("month_start"))
            val observed = item.optString("observed_on", "").takeIf { it.isNotEmpty() }?.let { LocalDate.parse(it) }
            val m = Month(start, item.getInt("hijri_year"), item.getInt("hijri_month"), observed)
            require(m.year in 1400..1600 && m.month in 1..12)
            require(observed == null || observed.toEpochDay() - start.toEpochDay() in 0L..29L)
            m
        }
    }
    @Synchronized private fun months(context: Context): Map<String, Month> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("official_v1_data", null) ?: return emptyMap()
        if (raw != cachedRaw) {
            cachedMonths = runCatching { parse(raw) }.getOrDefault(emptyMap())
            cachedRaw = raw
        }
        return cachedMonths
    }
    data class CalendarMonth(val year: Int, val month: Int, val start: LocalDate, val days: Int, val verified: Boolean, val lastObserved: LocalDate?)
    fun today(context: Context): LocalDate = LocalDate.now(zone(MarjaSettings.id(context)))
    fun monthName(month: Int): String = names[month - 1]
    fun currentMonth(context: Context): Pair<Int, Int> {
        val m = months(context)[MarjaSettings.id(context)]
        val now = today(context)
        if (m != null && now.toEpochDay() - m.start.toEpochDay() in 0L..29L) return m.year to m.month
        val h = HijrahDate.from(now)
        return h.get(ChronoField.YEAR_OF_ERA) to h.get(ChronoField.MONTH_OF_YEAR)
    }
    fun calendarMonth(context: Context, year: Int, month: Int): CalendarMonth {
        val id = MarjaSettings.id(context)
        val h = java.time.chrono.HijrahChronology.INSTANCE.date(year, month, 1)
        val m = months(context)[id]
        if (m != null && m.year == year && m.month == month) {
            return CalendarMonth(year, month, m.start, 30, true, m.observed)
        }
        // Shift the calculated calendar by the last known source offset, not by a fixed marja offset.
        val shift = if (m == null) 0L else m.start.toEpochDay() - java.time.chrono.HijrahChronology.INSTANCE.date(m.year, m.month, 1).toEpochDay()
        return CalendarMonth(year, month, LocalDate.ofEpochDay(h.toEpochDay() + shift), h.lengthOfMonth(), false, null)
    }
    fun label(context: Context): String {
        val id = MarjaSettings.id(context)
        val today = LocalDate.now(zone(id))
        
        if (id == "unspecified") return runCatching {
            val h = HijrahDate.from(today)
            "${h.get(ChronoField.DAY_OF_MONTH)} ${names[h.get(ChronoField.MONTH_OF_YEAR)-1]} ${h.get(ChronoField.YEAR_OF_ERA)} هـ (تقديري)"
        }.getOrDefault("اختر المرجع الديني")
        val m = months(context)[id] ?: return "التاريخ الهجري غير متاح"
        val day = today.toEpochDay() - m.start.toEpochDay() + 1
        if (day in 1L..29L || (day == 30L && m.observed == today)) {
            val suffix = if (m.observed == today) "" else " (وفق آخر بيانات)"
            return "$day ${names[m.month-1]} ${m.year} هـ$suffix"
        }
        return "بانتظار تحديث الهلال"
    }
    /** Refresh when Home is active; no network on the UI thread. */
    @Synchronized fun refresh(context: Context, onUpdated: () -> Unit) {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (fetching || now - lastAttempt in 0L until RETRY) return
        if (now - prefs.getLong("official_v1_fetch", 0) in 0L until INTERVAL) return
        val endpoint = runCatching { app.assets.open("hijri_endpoint.txt").bufferedReader().use { it.readText().trim() } }.getOrDefault("")
        if (!endpoint.startsWith("https://raw.githubusercontent.com/")) return
        fetching = true
        lastAttempt = now
        Thread {
            try {
                val connection = URL(endpoint).openConnection() as HttpsURLConnection
                try {
                    connection.connectTimeout = 8000
                    connection.readTimeout = 8000
                    connection.instanceFollowRedirects = false
                    connection.useCaches = false
                    require(connection.responseCode == 200)
                    val raw = connection.inputStream.bufferedReader().use { reader ->
                        val buffer = CharArray(4096)
                        val result = StringBuilder()
                        while (true) {
                            val count = reader.read(buffer)
                            if (count < 0) break
                            result.append(buffer, 0, count)
                            require(result.length <= 262144)
                        }
                        result.toString()
                    }
                    parse(raw)
                    prefs.edit().putString("official_v1_data", raw).putLong("official_v1_fetch", System.currentTimeMillis()).apply()
                    Handler(Looper.getMainLooper()).post {
                        onUpdated()
                        PrayerWidgetProvider.refreshAll(app)
                    }
                } finally { connection.disconnect() }
            } catch (_: Exception) {
                // Retain last verified data; retry while Home is active.
            } finally { fetching = false }
        }.start()
    }
}
