package com.rakaat.counter

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.security.MessageDigest

/**
 * Quran text, taken unchanged from Tanzil's "quran-uthmani.xml" (see assets/quran/TANZIL-NOTICE.txt).
 *
 * On first use the bundled XML is checked against its SHA-256, validated (114 suras, 6236 ayat,
 * continuous numbering) and copied into a local SQLite database, so reading and search work offline.
 * The XML file itself is never modified.
 */
object Quran {
    const val ASSET = "quran/quran-uthmani.xml"
    const val EXPECTED_SHA256 = "af9311c521b5dadab01ea1ef259c281ffa83cf224bad24ee89469ce1c3c72916"
    const val EXPECTED_SURAHS = 114
    const val EXPECTED_AYAT = 6236
    const val DATA_ASSET = "quran/quran-data.xml"
    const val DATA_SHA256 = "8867c1d88191472adec9db694b3cd9f135b1a2ef580574d32cf888dcb22c5c7a"

    class Surah(val id: Int, val name: String, val ayat: Int)
    class Ayah(val surah: Int, val ayah: Int, val text: String)

    private class Helper(ctx: Context) : SQLiteOpenHelper(ctx, "quran.db", null, 2) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE surah(id INTEGER PRIMARY KEY, name TEXT NOT NULL, ayat INTEGER NOT NULL)")
            db.execSQL(
                "CREATE TABLE ayah(surah INTEGER NOT NULL, ayah INTEGER NOT NULL, text TEXT NOT NULL, " +
                    "plain TEXT NOT NULL, bismillah TEXT, PRIMARY KEY(surah, ayah))"
            )
            db.execSQL("CREATE TABLE meta(key TEXT PRIMARY KEY, value TEXT)")
            createDataTables(db)
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            if (oldVersion < 2) createDataTables(db)
        }

        private fun createDataTables(db: SQLiteDatabase) {
            for (t in DATA_TABLES) {
                db.execSQL("CREATE TABLE IF NOT EXISTS $t(idx INTEGER PRIMARY KEY, surah INTEGER NOT NULL, ayah INTEGER NOT NULL, kind TEXT)")
            }
        }
    }

    // Divisions from Tanzil's quran-data.xml: juz (30), hizb quarters (240), pages (604), sajdas (15).
    private val DATA_TABLES = listOf("juz", "hizb", "page", "sajda")

    private var helper: Helper? = null

    @Synchronized
    private fun db(ctx: Context): SQLiteDatabase {
        val h = helper ?: Helper(ctx.applicationContext).also { helper = it }
        return h.writableDatabase
    }

    fun meta(ctx: Context, key: String): String? =
        db(ctx).rawQuery("SELECT value FROM meta WHERE key = ?", arrayOf(key)).use {
            if (it.moveToFirst()) it.getString(0) else null
        }

    fun isReady(ctx: Context): Boolean =
        meta(ctx, "import_ok") == "1" && meta(ctx, "xml_sha256") == EXPECTED_SHA256

    /** Blocking. Returns null when the Quran (text and divisions) is ready, otherwise an Arabic error message. */
    fun prepare(ctx: Context): String? = synchronized(prepareLock) {
        val err = prepareText(ctx)
        // The divisions (juz / pages) are extra: a problem there must never hide the Quran text itself.
        if (err == null) prepareData(ctx.applicationContext)
        err
    }

    // Own lock: the long first-time import must not block short db() calls made by other screens.
    private val prepareLock = Any()

    private fun prepareText(ctx: Context): String? {
        val app = ctx.applicationContext
        try {
            if (isReady(app)) return null

            // 1) Integrity of the bundled file.
            val digest = MessageDigest.getInstance("SHA-256")
            app.assets.open(ASSET).use { ins ->
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val n = ins.read(buf)
                    if (n < 0) break
                    digest.update(buf, 0, n)
                }
            }
            val sha = digest.digest().joinToString("") { "%02x".format(it) }
            if (sha != EXPECTED_SHA256) {
                return "ملف القرآن المرفق لا يطابق بصمة SHA-256 المعتمدة، لذلك لم يُستخدم."
            }

            // 2) Parse.
            class RawAyah(val surah: Int, val ayah: Int, val text: String, val bismillah: String?)
            val surahNames = ArrayList<Pair<Int, String>>()
            val ayat = ArrayList<RawAyah>()
            app.assets.open(ASSET).use { ins ->
                val p = Xml.newPullParser()
                p.setInput(ins, "UTF-8")
                var currentSurah = 0
                var ev = p.eventType
                while (ev != XmlPullParser.END_DOCUMENT) {
                    if (ev == XmlPullParser.START_TAG) {
                        when (p.name) {
                            "sura" -> {
                                currentSurah = p.getAttributeValue(null, "index").toInt()
                                surahNames.add(currentSurah to p.getAttributeValue(null, "name"))
                            }
                            "aya" -> ayat.add(
                                RawAyah(
                                    currentSurah,
                                    p.getAttributeValue(null, "index").toInt(),
                                    p.getAttributeValue(null, "text"),
                                    p.getAttributeValue(null, "bismillah")
                                )
                            )
                        }
                    }
                    ev = p.next()
                }
            }

            // 3) Validate: 114 suras in order, 6236 ayat, numbering 1..n in each sura, no empty text.
            if (surahNames.size != EXPECTED_SURAHS) return "عدد السور في الملف غير صحيح (${surahNames.size})."
            if (ayat.size != EXPECTED_AYAT) return "عدد الآيات في الملف غير صحيح (${ayat.size})."
            surahNames.forEachIndexed { i, s -> if (s.first != i + 1) return "ترتيب السور غير صحيح عند السورة ${i + 1}." }
            val counts = IntArray(EXPECTED_SURAHS + 1)
            for (a in ayat) {
                if (a.surah !in 1..EXPECTED_SURAHS) return "آية خارج السور."
                counts[a.surah]++
                if (a.ayah != counts[a.surah]) return "ترقيم الآيات غير متسلسل في السورة ${a.surah}."
                if (a.text.isBlank()) return "آية فارغة في السورة ${a.surah}."
            }

            // 4) Store.
            val d = db(app)
            d.beginTransaction()
            try {
                d.execSQL("DELETE FROM surah")
                d.execSQL("DELETE FROM ayah")
                d.execSQL("DELETE FROM meta")
                for ((id, name) in surahNames) {
                    val cv = ContentValues()
                    cv.put("id", id); cv.put("name", name); cv.put("ayat", counts[id])
                    d.insertOrThrow("surah", null, cv)
                }
                for (a in ayat) {
                    val cv = ContentValues()
                    cv.put("surah", a.surah); cv.put("ayah", a.ayah); cv.put("text", a.text)
                    cv.put("plain", normalize(a.text))
                    if (a.bismillah != null) cv.put("bismillah", a.bismillah)
                    d.insertOrThrow("ayah", null, cv)
                }
                fun putMeta(k: String, v: String) {
                    val cv = ContentValues(); cv.put("key", k); cv.put("value", v)
                    d.insertWithOnConflict("meta", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
                }
                putMeta("source_name", "Tanzil Project")
                putMeta("source_url", "https://tanzil.net/")
                putMeta("version", "Uthmani Quran Text (Version 1.1)")
                putMeta("license", "Creative Commons Attribution 3.0")
                putMeta("xml_sha256", sha)
                putMeta("surahs", surahNames.size.toString())
                putMeta("ayat", ayat.size.toString())
                putMeta("imported_at", System.currentTimeMillis().toString())
                putMeta("import_ok", "1")
                d.setTransactionSuccessful()
            } finally {
                d.endTransaction()
            }
            return null
        } catch (e: Exception) {
            return "تعذّر تجهيز المصحف: ${e.message ?: e.javaClass.simpleName}"
        }
    }

    private fun dataReady(ctx: Context) = meta(ctx, "data_ok") == "1" && meta(ctx, "data_sha256") == DATA_SHA256

    /** Imports juz / hizb / page / sajda starts from Tanzil's quran-data.xml after checking them against the text. */
    fun prepareData(app: Context): String? {
        try {
            if (dataReady(app)) return null
            val digest = MessageDigest.getInstance("SHA-256")
            app.assets.open(DATA_ASSET).use { ins ->
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val n = ins.read(buf)
                    if (n < 0) break
                    digest.update(buf, 0, n)
                }
            }
            val sha = digest.digest().joinToString("") { "%02x".format(it) }
            if (sha != DATA_SHA256) return "ملف بيانات الأجزاء لا يطابق البصمة المعتمدة."

            class Row(val table: String, val idx: Int, val surah: Int, val ayah: Int, val kind: String?)
            val rows = ArrayList<Row>()
            var copyright = ""
            app.assets.open(DATA_ASSET).use { ins ->
                val p = Xml.newPullParser()
                p.setInput(ins, "UTF-8")
                var ev = p.eventType
                while (ev != XmlPullParser.END_DOCUMENT) {
                    if (ev == XmlPullParser.START_TAG) {
                        val table = when (p.name) {
                            "juz" -> "juz"; "quarter" -> "hizb"; "page" -> "page"; "sajda" -> "sajda"; else -> null
                        }
                        if (p.name == "quran") copyright = p.getAttributeValue(null, "copyright") ?: ""
                        if (table != null) rows.add(
                            Row(
                                table,
                                p.getAttributeValue(null, "index").toInt(),
                                p.getAttributeValue(null, "sura").toInt(),
                                p.getAttributeValue(null, "aya").toInt(),
                                p.getAttributeValue(null, "type")
                            )
                        )
                    }
                    ev = p.next()
                }
            }
            val expected = mapOf("juz" to 30, "hizb" to 240, "page" to 604, "sajda" to 15)
            for ((t, n) in expected) {
                if (rows.count { it.table == t } != n) return "عدد عناصر ($t) في بيانات الأجزاء غير صحيح."
            }
            val d = db(app)
            val ayatCount = HashMap<Int, Int>()
            for (s in surahs(app)) ayatCount[s.id] = s.ayat
            for (r in rows) {
                val max = ayatCount[r.surah] ?: return "سورة غير موجودة في بيانات الأجزاء."
                if (r.ayah !in 1..max) return "موضع غير صحيح في بيانات الأجزاء (${r.surah}:${r.ayah})."
            }
            d.beginTransaction()
            try {
                for (t in DATA_TABLES) d.execSQL("DELETE FROM $t")
                for (r in rows) {
                    val cv = ContentValues()
                    cv.put("idx", r.idx); cv.put("surah", r.surah); cv.put("ayah", r.ayah)
                    if (r.kind != null) cv.put("kind", r.kind)
                    d.insertOrThrow(r.table, null, cv)
                }
                fun putMeta(k: String, v: String) {
                    val cv = ContentValues(); cv.put("key", k); cv.put("value", v)
                    d.insertWithOnConflict("meta", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
                }
                putMeta("data_sha256", sha)
                putMeta("data_copyright", copyright)
                putMeta("data_ok", "1")
                d.setTransactionSuccessful()
            } finally {
                d.endTransaction()
            }
            return null
        } catch (e: Exception) {
            return "تعذّر تجهيز بيانات الأجزاء: ${e.message ?: e.javaClass.simpleName}"
        }
    }

    class Start(val index: Int, val surah: Int, val ayah: Int)

    fun juzStarts(ctx: Context): List<Start> =
        db(ctx).rawQuery("SELECT idx, surah, ayah FROM juz ORDER BY idx", null).use { c ->
            val out = ArrayList<Start>()
            while (c.moveToNext()) out.add(Start(c.getInt(0), c.getInt(1), c.getInt(2)))
            out
        }

    private fun divisionOf(ctx: Context, table: String, surah: Int, ayah: Int): Int =
        db(ctx).rawQuery(
            "SELECT MAX(idx) FROM $table WHERE surah < ? OR (surah = ? AND ayah <= ?)",
            arrayOf(surah.toString(), surah.toString(), ayah.toString())
        ).use { if (it.moveToFirst() && !it.isNull(0)) it.getInt(0) else 1 }

    fun juzOf(ctx: Context, surah: Int, ayah: Int) = divisionOf(ctx, "juz", surah, ayah)
    fun pageOf(ctx: Context, surah: Int, ayah: Int) = divisionOf(ctx, "page", surah, ayah)

    /** Sajda type ("recommended"/"obligatory") if this ayah is a sajda position, else null. */
    fun sajdaAt(ctx: Context, surah: Int, ayah: Int): String? =
        db(ctx).rawQuery(
            "SELECT kind FROM sajda WHERE surah = ? AND ayah = ?", arrayOf(surah.toString(), ayah.toString())
        ).use { if (it.moveToFirst()) it.getString(0) else null }

    /**
     * Sajda positions inside one sura, as ayah -> "obligatory" / "recommended", from Tanzil's data.
     * One adjustment: Tanzil places the Fussilat (41) sajda at ayah 38 (the Shafi'i position); the
     * Imami / Ja'fari position is the end of ayah 37 ("...إن كنتم إياه تعبدون"), so it is shown there.
     */
    fun sajdaMap(ctx: Context, surah: Int): Map<Int, String> =
        db(ctx).rawQuery("SELECT ayah, kind FROM sajda WHERE surah = ?", arrayOf(surah.toString())).use { c ->
            val out = HashMap<Int, String>()
            while (c.moveToNext()) {
                var a = c.getInt(0)
                if (surah == 41 && a == 38) a = 37
                out[a] = c.getString(1)
            }
            out
        }

    private var offsetCache: IntArray? = null

    /** offsets[s] = number of ayat before sura s (index 1..114), so global index = offsets[s] + ayah - 1 (0..6235). */
    @Synchronized
    fun offsets(ctx: Context): IntArray {
        offsetCache?.let { return it }
        val o = IntArray(EXPECTED_SURAHS + 2)
        var sum = 0
        for (s in surahs(ctx)) { o[s.id] = sum; sum += s.ayat }
        o[EXPECTED_SURAHS + 1] = sum
        if (sum == EXPECTED_AYAT) offsetCache = o
        return o
    }

    fun globalIndex(ctx: Context, surah: Int, ayah: Int): Int = offsets(ctx)[surah] + ayah - 1

    /** Returns (surah, ayah) for a global index. */
    fun fromGlobal(ctx: Context, g: Int): Pair<Int, Int> {
        val o = offsets(ctx)
        var s = EXPECTED_SURAHS
        while (s > 1 && o[s] > g) s--
        return s to (g - o[s] + 1)
    }

    /** Global index of the first ayah of each juz / page / hizb, ascending. */
    fun divisionStarts(ctx: Context, table: String): IntArray {
        require(table in DATA_TABLES)
        val o = offsets(ctx)
        return db(ctx).rawQuery("SELECT surah, ayah FROM $table ORDER BY idx", null).use { c ->
            val out = ArrayList<Int>()
            while (c.moveToNext()) out.add(o[c.getInt(0)] + c.getInt(1) - 1)
            out.toIntArray()
        }
    }

    fun surahs(ctx: Context): List<Surah> =
        db(ctx).rawQuery("SELECT id, name, ayat FROM surah ORDER BY id", null).use { c ->
            val out = ArrayList<Surah>()
            while (c.moveToNext()) out.add(Surah(c.getInt(0), c.getString(1), c.getInt(2)))
            out
        }

    fun surah(ctx: Context, id: Int): Surah? =
        db(ctx).rawQuery("SELECT id, name, ayat FROM surah WHERE id = ?", arrayOf(id.toString())).use { c ->
            if (c.moveToFirst()) Surah(c.getInt(0), c.getString(1), c.getInt(2)) else null
        }

    fun ayat(ctx: Context, surah: Int): List<Ayah> =
        db(ctx).rawQuery(
            "SELECT surah, ayah, text FROM ayah WHERE surah = ? ORDER BY ayah", arrayOf(surah.toString())
        ).use { c ->
            val out = ArrayList<Ayah>()
            while (c.moveToNext()) out.add(Ayah(c.getInt(0), c.getInt(1), c.getString(2)))
            out
        }

    fun ayah(ctx: Context, surah: Int, ayah: Int): Ayah? =
        db(ctx).rawQuery(
            "SELECT surah, ayah, text FROM ayah WHERE surah = ? AND ayah = ?",
            arrayOf(surah.toString(), ayah.toString())
        ).use { c -> if (c.moveToFirst()) Ayah(c.getInt(0), c.getInt(1), c.getString(2)) else null }

    /** The Bismillah that opens a sura (null for Al-Fatiha, where it is ayah 1, and for At-Tawba). */
    fun bismillah(ctx: Context, surah: Int): String? =
        db(ctx).rawQuery(
            "SELECT bismillah FROM ayah WHERE surah = ? AND ayah = 1", arrayOf(surah.toString())
        ).use { c -> if (c.moveToFirst() && !c.isNull(0)) c.getString(0) else null }

    fun search(ctx: Context, query: String, limit: Int = 60): List<Ayah> {
        val q = normalize(query)
        if (q.length < 2) return emptyList()
        return db(ctx).rawQuery(
            "SELECT surah, ayah, text FROM ayah WHERE plain LIKE ? ORDER BY surah, ayah LIMIT $limit",
            arrayOf("%$q%")
        ).use { c ->
            val out = ArrayList<Ayah>()
            while (c.moveToNext()) out.add(Ayah(c.getInt(0), c.getInt(1), c.getString(2)))
            out
        }
    }

    /** Removes tashkeel and Quranic marks and unifies letter shapes, for searching only. */
    fun normalize(s: String): String {
        val sb = StringBuilder(s.length)
        for (ch in s) {
            val code = ch.code
            val skip = code in 0x0610..0x061A || code in 0x064B..0x065F || code == 0x0670 ||
                code in 0x06D6..0x06ED || code == 0x0640
            if (skip) continue
            when (ch) {
                'ٱ', 'أ', 'إ', 'آ' -> sb.append('ا') // ٱ أ إ آ -> ا
                'ى' -> sb.append('ي')                               // ى -> ي
                'ة' -> sb.append('ه')                               // ة -> ه
                else -> sb.append(ch)
            }
        }
        return sb.toString().trim()
    }

    fun toArabicDigits(n: Int): String {
        val sb = StringBuilder()
        for (ch in n.toString()) sb.append('٠' + (ch - '0'))
        return sb.toString()
    }
}
