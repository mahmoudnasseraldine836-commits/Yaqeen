package com.rakaat.counter

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** The reader's own data: saved reading positions, bookmarks and favourites. Kept in a local database. */
object UserDb {
    const val POSITION = "position"
    const val BOOKMARK = "bookmark"
    const val FAVORITE = "favorite"

    class Mark(
        val id: Long, val type: String, val surah: Int, val ayah: Int,
        val name: String, val created: Long
    )

    private class Helper(ctx: Context) : SQLiteOpenHelper(ctx, "user.db", null, 1) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE marks(id INTEGER PRIMARY KEY AUTOINCREMENT, type TEXT NOT NULL, " +
                    "surah INTEGER NOT NULL, ayah INTEGER NOT NULL, name TEXT NOT NULL DEFAULT '', " +
                    "created INTEGER NOT NULL)"
            )
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}
    }

    private var helper: Helper? = null

    @Synchronized
    private fun db(ctx: Context): SQLiteDatabase {
        val h = helper ?: Helper(ctx.applicationContext).also { helper = it }
        return h.writableDatabase
    }

    fun exists(ctx: Context, type: String, surah: Int, ayah: Int): Boolean =
        db(ctx).rawQuery(
            "SELECT 1 FROM marks WHERE type = ? AND surah = ? AND ayah = ? LIMIT 1",
            arrayOf(type, surah.toString(), ayah.toString())
        ).use { it.moveToFirst() }

    fun add(ctx: Context, type: String, surah: Int, ayah: Int, name: String = ""): Long {
        val cv = ContentValues()
        cv.put("type", type); cv.put("surah", surah); cv.put("ayah", ayah)
        cv.put("name", name.trim()); cv.put("created", System.currentTimeMillis())
        return db(ctx).insert("marks", null, cv)
    }

    fun remove(ctx: Context, id: Long) {
        db(ctx).delete("marks", "id = ?", arrayOf(id.toString()))
    }

    fun removeByAyah(ctx: Context, type: String, surah: Int, ayah: Int) {
        db(ctx).delete(
            "marks", "type = ? AND surah = ? AND ayah = ?",
            arrayOf(type, surah.toString(), ayah.toString())
        )
    }

    fun list(ctx: Context, type: String): List<Mark> =
        db(ctx).rawQuery(
            "SELECT id, type, surah, ayah, name, created FROM marks WHERE type = ? ORDER BY created DESC",
            arrayOf(type)
        ).use { c ->
            val out = ArrayList<Mark>()
            while (c.moveToNext()) {
                out.add(Mark(c.getLong(0), c.getString(1), c.getInt(2), c.getInt(3), c.getString(4), c.getLong(5)))
            }
            out
        }

    // ---- backup / restore / delete (used by Backup.kt)

    fun dump(ctx: Context): org.json.JSONArray {
        val out = org.json.JSONArray()
        db(ctx).rawQuery("SELECT id, type, surah, ayah, name, created FROM marks ORDER BY id", null).use { c ->
            while (c.moveToNext()) {
                out.put(org.json.JSONArray().put(c.getLong(0)).put(c.getString(1)).put(c.getInt(2))
                    .put(c.getInt(3)).put(c.getString(4)).put(c.getLong(5)))
            }
        }
        return out
    }

    /** Replaces every mark with the given rows, all or nothing. */
    fun restore(ctx: Context, rows: org.json.JSONArray) {
        val d = db(ctx)
        d.beginTransaction()
        try {
            d.delete("marks", null, null)
            for (i in 0 until rows.length()) {
                val r = rows.getJSONArray(i)
                val cv = ContentValues()
                cv.put("id", r.getLong(0)); cv.put("type", r.getString(1)); cv.put("surah", r.getInt(2))
                cv.put("ayah", r.getInt(3)); cv.put("name", r.getString(4)); cv.put("created", r.getLong(5))
                d.insertOrThrow("marks", null, cv)
            }
            d.setTransactionSuccessful()
        } finally {
            d.endTransaction()
        }
    }

    fun clearAll(ctx: Context) { db(ctx).delete("marks", null, null) }
}
