package com.rakaat.counter

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.util.BitSet
import java.util.TimeZone

/**
 * Reading progress, kept in its own local database ("reading.db").
 *
 * An ayah is identified by its global index 0..6235. Each ayah can be counted only once per khatmah
 * (primary key), so reading the same ayah again never inflates the progress.
 */
object ReadingDb {
    const val ACTIVE = "active"
    const val PAUSED = "paused"
    const val DONE = "done"

    class Khatmah(
        val id: Long, val status: String, val started: Long, val targetDays: Int,
        val finished: Long, val lastG: Int, val readCount: Int
    )

    private class Helper(ctx: Context) : SQLiteOpenHelper(ctx, "reading.db", null, 1) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE khatmah(id INTEGER PRIMARY KEY AUTOINCREMENT, status TEXT NOT NULL, " +
                    "started INTEGER NOT NULL, target_days INTEGER NOT NULL DEFAULT 0, " +
                    "finished INTEGER NOT NULL DEFAULT 0, last_g INTEGER NOT NULL DEFAULT -1)"
            )
            db.execSQL("CREATE TABLE kread(khatmah INTEGER NOT NULL, g INTEGER NOT NULL, PRIMARY KEY(khatmah, g))")
            // One row per (day, ayah): used by the daily wird and the statistics.
            db.execSQL("CREATE TABLE dayread(day INTEGER NOT NULL, g INTEGER NOT NULL, PRIMARY KEY(day, g))")
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}
    }

    private var helper: Helper? = null

    @Synchronized
    private fun db(ctx: Context): SQLiteDatabase {
        val h = helper ?: Helper(ctx.applicationContext).also { helper = it }
        return h.writableDatabase
    }

    /** Local calendar day number (days since 1970 in the device time zone). */
    fun today(): Int {
        val now = System.currentTimeMillis()
        return ((now + TimeZone.getDefault().getOffset(now)) / 86_400_000L).toInt()
    }

    private fun readKhatmah(c: android.database.Cursor) =
        Khatmah(c.getLong(0), c.getString(1), c.getLong(2), c.getInt(3), c.getLong(4), c.getInt(5), c.getInt(6))

    private const val SELECT =
        "SELECT k.id, k.status, k.started, k.target_days, k.finished, k.last_g, " +
            "(SELECT COUNT(*) FROM kread r WHERE r.khatmah = k.id) FROM khatmah k "

    fun active(ctx: Context): Khatmah? =
        db(ctx).rawQuery(SELECT + "WHERE k.status = ? ORDER BY k.id DESC LIMIT 1", arrayOf(ACTIVE)).use {
            if (it.moveToFirst()) readKhatmah(it) else null
        }

    fun list(ctx: Context, status: String): List<Khatmah> =
        db(ctx).rawQuery(SELECT + "WHERE k.status = ? ORDER BY k.id DESC", arrayOf(status)).use {
            val out = ArrayList<Khatmah>()
            while (it.moveToNext()) out.add(readKhatmah(it))
            out
        }

    /** Starts a new khatmah. A current one is paused (never deleted). targetDays = 0 means no deadline. */
    fun start(ctx: Context, targetDays: Int): Long {
        val d = db(ctx)
        d.beginTransaction()
        try {
            d.execSQL("UPDATE khatmah SET status = ? WHERE status = ?", arrayOf(PAUSED, ACTIVE))
            val cv = ContentValues()
            cv.put("status", ACTIVE); cv.put("started", System.currentTimeMillis()); cv.put("target_days", targetDays)
            val id = d.insertOrThrow("khatmah", null, cv)
            d.setTransactionSuccessful()
            return id
        } finally {
            d.endTransaction()
        }
    }

    fun pause(ctx: Context, id: Long) {
        db(ctx).execSQL("UPDATE khatmah SET status = ? WHERE id = ? AND status = ?", arrayOf(PAUSED, id, ACTIVE))
    }

    /** Resumes a paused khatmah; the current active one (if any) is paused. */
    fun resume(ctx: Context, id: Long) {
        val d = db(ctx)
        d.beginTransaction()
        try {
            d.execSQL("UPDATE khatmah SET status = ? WHERE status = ?", arrayOf(PAUSED, ACTIVE))
            d.execSQL("UPDATE khatmah SET status = ? WHERE id = ? AND status = ?", arrayOf(ACTIVE, id, PAUSED))
            d.setTransactionSuccessful()
        } finally {
            d.endTransaction()
        }
    }

    /** Clears the progress of an unfinished khatmah (the caller asks the person to confirm first). */
    fun reset(ctx: Context, id: Long) {
        val d = db(ctx)
        d.beginTransaction()
        try {
            val own = d.rawQuery("SELECT status FROM khatmah WHERE id = ?", arrayOf(id.toString())).use {
                if (it.moveToFirst()) it.getString(0) else DONE
            }
            if (own != DONE) {
                d.execSQL("DELETE FROM kread WHERE khatmah = ?", arrayOf(id))
                d.execSQL("UPDATE khatmah SET started = ?, last_g = -1 WHERE id = ?", arrayOf(System.currentTimeMillis(), id))
            }
            d.setTransactionSuccessful()
        } finally {
            d.endTransaction()
        }
    }

    fun readSet(ctx: Context, id: Long): BitSet =
        db(ctx).rawQuery("SELECT g FROM kread WHERE khatmah = ?", arrayOf(id.toString())).use {
            val bits = BitSet(Quran.EXPECTED_AYAT)
            while (it.moveToNext()) bits.set(it.getInt(0))
            bits
        }

    /**
     * Records ayat that were really shown on screen. Counts each ayah once per khatmah, adds it to
     * today's reading, and finishes the khatmah when all 6236 ayat are read.
     */
    fun markRead(ctx: Context, gs: List<Int>) {
        if (gs.isEmpty()) return
        val d = db(ctx)
        val day = today()
        d.beginTransaction()
        try {
            val act = d.rawQuery("SELECT id FROM khatmah WHERE status = ? ORDER BY id DESC LIMIT 1", arrayOf(ACTIVE)).use {
                if (it.moveToFirst()) it.getLong(0) else -1L
            }
            for (g in gs) {
                if (g !in 0 until Quran.EXPECTED_AYAT) continue
                d.execSQL("INSERT OR IGNORE INTO dayread(day, g) VALUES(?, ?)", arrayOf<Any>(day, g))
                if (act >= 0) d.execSQL("INSERT OR IGNORE INTO kread(khatmah, g) VALUES(?, ?)", arrayOf<Any>(act, g))
            }
            if (act >= 0) {
                d.execSQL("UPDATE khatmah SET last_g = ? WHERE id = ?", arrayOf<Any>(gs.last(), act))
                val n = d.rawQuery("SELECT COUNT(*) FROM kread WHERE khatmah = ?", arrayOf(act.toString())).use {
                    it.moveToFirst(); it.getInt(0)
                }
                if (n >= Quran.EXPECTED_AYAT) {
                    d.execSQL("UPDATE khatmah SET status = ?, finished = ? WHERE id = ?", arrayOf<Any>(DONE, System.currentTimeMillis(), act))
                }
            }
            d.setTransactionSuccessful()
        } finally {
            d.endTransaction()
        }
    }

    /** Daily reading is independent of the active khatmah. */
    fun markDailyRead(ctx: Context, gs: List<Int>) {
        if (gs.isEmpty()) return
        val d = db(ctx)
        val day = today()
        d.beginTransaction()
        try {
            for (g in gs) if (g in 0 until Quran.EXPECTED_AYAT)
                d.execSQL("INSERT OR IGNORE INTO dayread(day, g) VALUES(?, ?)", arrayOf<Any>(day, g))
            d.setTransactionSuccessful()
        } finally { d.endTransaction() }
    }

    /** Explicit user confirmation in the khatmah reader only. Does not advance from ordinary reading. */
    fun confirmReached(ctx: Context, global: Int): Boolean {
        if (global !in 0 until Quran.EXPECTED_AYAT) return false
        val d = db(ctx)
        d.beginTransaction()
        try {
            val active = active(ctx) ?: return false
            if (global < active.lastG) return false
            val first = if (active.lastG < 0) 0 else active.lastG + 1
            val day = today()
            for (g in first..global) {
                d.execSQL("INSERT OR IGNORE INTO kread(khatmah, g) VALUES(?, ?)", arrayOf<Any>(active.id, g))
                d.execSQL("INSERT OR IGNORE INTO dayread(day, g) VALUES(?, ?)", arrayOf<Any>(day, g))
            }
            d.execSQL("UPDATE khatmah SET last_g = ? WHERE id = ?", arrayOf<Any>(global, active.id))
            val count = d.rawQuery("SELECT COUNT(*) FROM kread WHERE khatmah = ?", arrayOf(active.id.toString())).use {
                it.moveToFirst(); it.getInt(0)
            }
            if (count >= Quran.EXPECTED_AYAT) {
                d.execSQL("UPDATE khatmah SET status = ?, finished = ? WHERE id = ?", arrayOf<Any>(DONE, System.currentTimeMillis(), active.id))
            }
            d.setTransactionSuccessful()
            return true
        } finally { d.endTransaction() }
    }

    // ---- Statistics (all derived from dayread, so nothing is counted twice in one day) ----

    fun ayatOnDay(ctx: Context, day: Int): Int =
        db(ctx).rawQuery("SELECT COUNT(*) FROM dayread WHERE day = ?", arrayOf(day.toString())).use {
            it.moveToFirst(); it.getInt(0)
        }

    fun ayatSince(ctx: Context, fromDay: Int): Int =
        db(ctx).rawQuery("SELECT COUNT(*) FROM dayread WHERE day >= ?", arrayOf(fromDay.toString())).use {
            it.moveToFirst(); it.getInt(0)
        }

    fun totalAyat(ctx: Context): Int =
        db(ctx).rawQuery("SELECT COUNT(*) FROM dayread", null).use { it.moveToFirst(); it.getInt(0) }

    fun readingDays(ctx: Context): List<Int> =
        db(ctx).rawQuery("SELECT DISTINCT day FROM dayread ORDER BY day", null).use {
            val out = ArrayList<Int>()
            while (it.moveToNext()) out.add(it.getInt(0))
            out
        }

    fun longestStreak(days: List<Int>): Int {
        var best = 0
        var run = 0
        var prev = Int.MIN_VALUE
        for (d in days) {
            run = if (d == prev + 1) run + 1 else 1
            if (run > best) best = run
            prev = d
        }
        return best
    }

    fun completedCount(ctx: Context): Int =
        db(ctx).rawQuery("SELECT COUNT(*) FROM khatmah WHERE status = ?", arrayOf(DONE)).use {
            it.moveToFirst(); it.getInt(0)
        }

    // ---- backup / restore / delete (used by Backup.kt)

    private fun rows(ctx: Context, sql: String, n: Int, text: Set<Int> = emptySet()): org.json.JSONArray {
        val out = org.json.JSONArray()
        db(ctx).rawQuery(sql, null).use { c ->
            while (c.moveToNext()) {
                val r = org.json.JSONArray()
                for (k in 0 until n) if (k in text) r.put(c.getString(k)) else r.put(c.getLong(k))
                out.put(r)
            }
        }
        return out
    }

    fun dump(ctx: Context): org.json.JSONObject = org.json.JSONObject()
        .put("khatmah", rows(ctx, "SELECT id, status, started, target_days, finished, last_g FROM khatmah ORDER BY id", 6, setOf(1)))
        .put("kread", rows(ctx, "SELECT khatmah, g FROM kread ORDER BY khatmah, g", 2))
        .put("dayread", rows(ctx, "SELECT day, g FROM dayread ORDER BY day, g", 2))

    /** Replaces all reading data with the given rows, all or nothing. */
    fun restore(ctx: Context, o: org.json.JSONObject) {
        val d = db(ctx)
        d.beginTransaction()
        try {
            d.delete("kread", null, null); d.delete("dayread", null, null); d.delete("khatmah", null, null)
            val k = o.getJSONArray("khatmah")
            for (i in 0 until k.length()) {
                val r = k.getJSONArray(i)
                val cv = android.content.ContentValues()
                cv.put("id", r.getLong(0)); cv.put("status", r.getString(1)); cv.put("started", r.getLong(2))
                cv.put("target_days", r.getInt(3)); cv.put("finished", r.getLong(4)); cv.put("last_g", r.getInt(5))
                d.insertOrThrow("khatmah", null, cv)
            }
            val kr = o.getJSONArray("kread")
            for (i in 0 until kr.length()) {
                val r = kr.getJSONArray(i)
                d.execSQL("INSERT OR IGNORE INTO kread(khatmah, g) VALUES(?, ?)", arrayOf<Any>(r.getLong(0), r.getInt(1)))
            }
            val dr = o.getJSONArray("dayread")
            for (i in 0 until dr.length()) {
                val r = dr.getJSONArray(i)
                d.execSQL("INSERT OR IGNORE INTO dayread(day, g) VALUES(?, ?)", arrayOf<Any>(r.getInt(0), r.getInt(1)))
            }
            d.setTransactionSuccessful()
        } finally {
            d.endTransaction()
        }
    }

    fun clearAll(ctx: Context) {
        val d = db(ctx)
        d.beginTransaction()
        try {
            d.delete("kread", null, null); d.delete("dayread", null, null); d.delete("khatmah", null, null)
            d.setTransactionSuccessful()
        } finally {
            d.endTransaction()
        }
    }
}
