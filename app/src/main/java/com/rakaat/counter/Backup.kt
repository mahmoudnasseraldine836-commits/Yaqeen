package com.rakaat.counter

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import java.io.OutputStream

/**
 * Export / restore of the person's own data as one JSON file: settings, bookmarks and saved positions,
 * khatmah progress and daily-reading history. Not included: the Quran text (rebuilt from the bundled file)
 * and audio recordings (large; managed separately in "القرّاء والتسجيلات"). The file stays on the device
 * or wherever the person saves it; the app never uploads it.
 */
object Backup {
    private const val FORMAT = "yaqeen-backup"
    private const val VERSION = 1
    private const val MAX_BYTES = 30L * 1024 * 1024
    private val TRANSIENT_KEYS = setOf("retro_launch_pending", "pixel_safe_v2_migrated")

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun export(ctx: Context, out: OutputStream) {
        val p = JSONObject()
        for ((k, v) in prefs(ctx).all) {
            if (k in TRANSIENT_KEYS) continue // internal launch-guard flags are not user data
            val e = JSONObject()
            when (v) {
                is Boolean -> e.put("t", "b").put("v", v)
                is Int -> e.put("t", "i").put("v", v)
                is Long -> e.put("t", "l").put("v", v)
                is Float -> e.put("t", "f").put("v", v.toDouble())
                is String -> e.put("t", "s").put("v", v)
                else -> continue // string sets are not used by this app
            }
            p.put(k, e)
        }
        val root = JSONObject()
            .put("format", FORMAT).put("version", VERSION).put("created", System.currentTimeMillis())
            .put("prefs", p)
            .put("marks", UserDb.dump(ctx))
            .put("reading", ReadingDb.dump(ctx))
        out.write(root.toString().toByteArray(Charsets.UTF_8))
        out.flush()
    }

    /** Returns null on success, otherwise an Arabic error message. Nothing is changed unless the whole file is valid. */
    fun restore(ctx: Context, input: InputStream): String? {
        val text = try {
            val buf = java.io.ByteArrayOutputStream()
            val b = ByteArray(16 * 1024)
            var total = 0L
            while (true) {
                val n = input.read(b)
                if (n < 0) break
                total += n
                if (total > MAX_BYTES) return ctx.getString(R.string.bk_err_big)
                buf.write(b, 0, n)
            }
            buf.toString("UTF-8")
        } catch (e: Exception) {
            return ctx.getString(R.string.bk_err_read)
        }
        val root = try { JSONObject(text) } catch (e: Exception) { return ctx.getString(R.string.bk_err_format) }
        if (root.optString("format") != FORMAT) return ctx.getString(R.string.bk_err_format)
        if (root.optInt("version", 0) !in 1..VERSION) return ctx.getString(R.string.bk_err_version)
        try {
            val p = root.getJSONObject("prefs")
            // Validate every setting before touching anything.
            val keys = p.keys().asSequence().toList()
            for (k in keys) {
                val e = p.getJSONObject(k)
                if (e.getString("t") !in setOf("b", "i", "l", "f", "s")) return ctx.getString(R.string.bk_err_format)
                e.get("v")
            }
            val marks = root.getJSONArray("marks")
            val reading = root.getJSONObject("reading")
            reading.getJSONArray("khatmah"); reading.getJSONArray("kread"); reading.getJSONArray("dayread")

            UserDb.restore(ctx, marks)
            ReadingDb.restore(ctx, reading)
            val ed = prefs(ctx).edit().clear()
            // clear() would otherwise re-run the one-time Retro migration (switching Retro off) on the next launch.
            ed.putBoolean("pixel_safe_v2_migrated", true)
            for (k in keys) {
                if (k in TRANSIENT_KEYS) continue
                val e = p.getJSONObject(k)
                when (e.getString("t")) {
                    "b" -> ed.putBoolean(k, e.getBoolean("v"))
                    "i" -> ed.putInt(k, e.getInt("v"))
                    "l" -> ed.putLong(k, e.getLong("v"))
                    "f" -> ed.putFloat(k, e.getDouble("v").toFloat())
                    else -> ed.putString(k, e.getString("v"))
                }
            }
            ed.commit()
            TasbeehState.invalidate()
        } catch (e: Exception) {
            return ctx.getString(R.string.bk_err_format)
        }
        Reminder.scheduleAll(ctx)
        Adhan.schedule(ctx)
        return null
    }

    /**
     * Deletes the person's own usage data: bookmarks and saved positions, khatmah and reading history,
     * the last reading position and tasbeeh counts. Keeps appearance / reading settings, prayer settings,
     * reminders and audio recordings.
     */
    fun deleteUserData(ctx: Context) {
        UserDb.clearAll(ctx)
        ReadingDb.clearAll(ctx)
        val ed = prefs(ctx).edit()
        for (k in prefs(ctx).all.keys) {
            if (k.startsWith("quran_last_") || k.startsWith("tasbeeh_") || k == "dua_favorites_json") ed.remove(k)
        }
        ed.commit()
        TasbeehState.invalidate()
    }
}
