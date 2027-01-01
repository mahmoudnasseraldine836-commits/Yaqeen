package com.rakaat.counter

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.zip.ZipInputStream

/**
 * Imports a user's own recordings for a custom reciter. Two phases so the user can review first:
 *  1. scan()  : reads only names (and an optional manifest.json inside a ZIP). Nothing is copied.
 *  2. import(): copies the confirmed files into app storage (AudioStore). A file is never tied to an ayah by guessing:
 *     if the name does not say which ayah it is, it stays in the "unrecognised" list until the user picks it.
 *
 * Safety: the destination path is built from the surah/ayah numbers only (never from names inside a ZIP), so a
 * "Zip Slip" path cannot write anywhere else; entry names that look unsafe are skipped; entry count and sizes are capped
 * (ZIP bombs); every copied file must have the right header for its format and a sane size.
 */
object CustomImport {
    class Entry(val path: String, val size: Long, val uri: Uri, val inZip: Boolean) {
        val ext: String get() = path.substringAfterLast('.', "").lowercase()
        val shortName: String get() = path.substringAfterLast('/')
    }

    class Recognized(val entry: Entry, val surah: Int, val ayah: Int)

    class Scan {
        val ok = ArrayList<Recognized>()
        val unknown = ArrayList<Entry>()
        /** Whole-sura recordings (e.g. "002.mp3"): kept as they are, never cut into ayat. Not imported here. */
        var fullSurah = 0
        var truncated = false
    }

    class Result(val done: Int, val failed: Int)

    private const val MAX_ENTRIES = 20000
    private const val MAX_ENTRY_BYTES = 40L * 1024 * 1024      // a single ayah file is far smaller
    private const val MAX_TOTAL_BYTES = 3L * 1024 * 1024 * 1024
    private const val MAX_DEPTH = 6

    // ------------------------------------------------------------------ collecting entries

    fun entriesFromFiles(ctx: Context, uris: List<Uri>): List<Entry> = uris.map {
        var name = it.lastPathSegment ?: "file"
        var size = -1L
        ctx.contentResolver.query(it, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                c.getString(0)?.let { n -> name = n }
                size = if (c.isNull(1)) -1L else c.getLong(1)
            }
        }
        Entry(name, size, it, false)
    }

    fun entriesFromTree(ctx: Context, tree: Uri, isCancelled: () -> Boolean): Pair<List<Entry>, Boolean> {
        val out = ArrayList<Entry>()
        var truncated = false
        fun walk(docId: String, prefix: String, depth: Int) {
            if (depth > MAX_DEPTH || isCancelled()) return
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
            ctx.contentResolver.query(
                children,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_SIZE
                ), null, null, null
            )?.use { c ->
                while (c.moveToNext()) {
                    if (out.size >= MAX_ENTRIES) { truncated = true; return }
                    val id = c.getString(0)
                    val name = c.getString(1) ?: continue
                    if (c.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR) {
                        walk(id, "$prefix$name/", depth + 1)
                    } else {
                        out.add(Entry(prefix + name, if (c.isNull(3)) -1L else c.getLong(3),
                            DocumentsContract.buildDocumentUriUsingTree(tree, id), false))
                    }
                }
            }
        }
        walk(DocumentsContract.getTreeDocumentId(tree), "", 0)
        return out to truncated
    }

    /** Reads only entry names. Returns the entries and the optional manifest mapping (file -> surah/ayah). */
    fun entriesFromZip(ctx: Context, zip: Uri, isCancelled: () -> Boolean): Triple<List<Entry>, Map<String, Pair<Int, Int>>, Boolean> {
        val out = ArrayList<Entry>()
        var manifest: Map<String, Pair<Int, Int>> = emptyMap()
        var truncated = false
        ctx.contentResolver.openInputStream(zip)?.use { raw ->
            ZipInputStream(raw.buffered()).use { z ->
                while (!isCancelled()) {
                    val e = z.nextEntry ?: break
                    if (e.isDirectory) continue
                    val name = e.name.replace('\\', '/')
                    if (!safeName(name)) continue
                    if (out.size >= MAX_ENTRIES) { truncated = true; break }
                    if (name.substringAfterLast('/').equals("manifest.json", true)) {
                        manifest = parseManifest(readLimited(z, 1024 * 1024))
                    } else {
                        out.add(Entry(name, e.size, zip, true))
                    }
                }
            }
        }
        return Triple(out, manifest, truncated)
    }

    private fun safeName(n: String): Boolean =
        n.isNotEmpty() && !n.startsWith("/") && !n.contains(":") && n.split('/').none { it == ".." }

    private fun readLimited(z: InputStream, max: Int): String {
        val bos = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8192)
        while (true) {
            val n = z.read(buf)
            if (n < 0 || bos.size() + n > max) break
            bos.write(buf, 0, n)
        }
        return bos.toString("UTF-8")
    }

    /** {"reciter":"..","files":[{"surah":1,"ayah":1,"file":"x.mp3"}]} */
    private fun parseManifest(text: String): Map<String, Pair<Int, Int>> = try {
        val arr = org.json.JSONObject(text).getJSONArray("files")
        val m = HashMap<String, Pair<Int, Int>>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            m[o.getString("file").replace('\\', '/')] = o.getInt("surah") to o.getInt("ayah")
        }
        m
    } catch (e: Exception) {
        emptyMap()
    }

    // ------------------------------------------------------------------ recognising names

    private val SIX = Regex("^(\\d{3})(\\d{3})$")
    private val PAIR = Regex("^(\\d{1,3})[_\\-. ](\\d{1,3})$")
    private val NUM = Regex("^\\d{1,3}$")

    fun scan(ctx: Context, entries: List<Entry>, manifest: Map<String, Pair<Int, Int>> = emptyMap()): Scan {
        val res = Scan()
        val used = HashSet<Int>()
        for (e in entries) {
            if (e.ext !in AudioStore.EXTS) continue // images, notes etc. are not audio: ignored silently
            val pair = manifest[e.path] ?: manifest[e.shortName] ?: guess(e)
            if (pair == null) {
                val base = e.shortName.substringBeforeLast('.')
                if (NUM.matches(base)) res.fullSurah++ else res.unknown.add(e)
                continue
            }
            val key = pair.first * 1000 + pair.second
            if (!valid(ctx, pair.first, pair.second) || !used.add(key)) res.unknown.add(e)
            else res.ok.add(Recognized(e, pair.first, pair.second))
        }
        return res
    }

    fun valid(ctx: Context, surah: Int, ayah: Int): Boolean {
        if (surah !in 1..Quran.EXPECTED_SURAHS) return false
        val max = Quran.surah(ctx, surah)?.ayat ?: return false
        return ayah in 1..max
    }

    private fun guess(e: Entry): Pair<Int, Int>? {
        val parts = e.path.replace('\\', '/').split('/')
        val base = parts.last().substringBeforeLast('.')
        SIX.matchEntire(base)?.let { return it.groupValues[1].toInt() to it.groupValues[2].toInt() }
        PAIR.matchEntire(base)?.let { return it.groupValues[1].toInt() to it.groupValues[2].toInt() }
        if (NUM.matches(base) && parts.size >= 2 && NUM.matches(parts[parts.size - 2])) {
            return parts[parts.size - 2].toInt() to base.toInt()
        }
        return null
    }

    // ------------------------------------------------------------------ copying

    /** Runs on a background thread. Existing recordings of the same ayah are replaced. */
    fun copyIn(
        ctx: Context, r: Reciters.Reciter, items: List<Recognized>,
        isCancelled: () -> Boolean, progress: (Int, Int) -> Unit
    ): Result {
        var done = 0
        var failed = 0
        var total = 0L
        val dir = AudioStore.dir(ctx, r).also { it.mkdirs() }

        fun store(input: InputStream, it: Recognized): Boolean {
            val ext = it.entry.ext
            val target = AudioStore.target(ctx, r, it.surah, it.ayah, ext)
            val part = File(dir, target.name + ".part")
            var ok = false
            try {
                var n = 0L
                FileOutputStream(part).use { out ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        val c = input.read(buf)
                        if (c < 0) break
                        n += c
                        if (n > MAX_ENTRY_BYTES || total + n > MAX_TOTAL_BYTES) { n = -1; break }
                        out.write(buf, 0, c)
                    }
                }
                if (n > 1024 && headerOk(part, ext)) {
                    for (e in AudioStore.EXTS) AudioStore.target(ctx, r, it.surah, it.ayah, e).delete()
                    ok = part.renameTo(target)
                    if (ok) total += n
                }
            } catch (e: Exception) {
                ok = false
            }
            if (!ok) part.delete()
            return ok
        }

        val single = items.filter { !it.entry.inZip }
        val zipped = items.filter { it.entry.inZip }.groupBy { it.entry.uri }
        val all = items.size

        for (it in single) {
            if (isCancelled()) break
            val ok = try {
                ctx.contentResolver.openInputStream(it.entry.uri)?.use { s -> store(s, it) } ?: false
            } catch (e: Exception) { false }
            if (ok) done++ else failed++
            progress(done + failed, all)
        }
        for ((uri, list) in zipped) {
            if (isCancelled()) break
            val byName = list.associateBy { it.entry.path }
            try {
                ctx.contentResolver.openInputStream(uri)?.use { raw ->
                    ZipInputStream(raw.buffered()).use { z ->
                        while (!isCancelled()) {
                            val e = z.nextEntry ?: break
                            val it = byName[e.name.replace('\\', '/')] ?: continue
                            if (store(z, it)) done++ else failed++
                            progress(done + failed, all)
                        }
                    }
                }
            } catch (e: Exception) { /* the rest of this ZIP counts as failed below */ }
        }
        if (!isCancelled()) failed = all - done
        return Result(done, failed)
    }

    /** Checks the first bytes match the claimed format; a renamed text/HTML file is rejected. */
    private fun headerOk(f: File, ext: String): Boolean = try {
        f.inputStream().use { s ->
            val b = ByteArray(12)
            val n = s.read(b)
            n >= 4 && when (ext) {
                "mp3" -> (b[0] == 'I'.code.toByte() && b[1] == 'D'.code.toByte() && b[2] == '3'.code.toByte()) ||
                    ((b[0].toInt() and 0xFF) == 0xFF && (b[1].toInt() and 0xE0) == 0xE0)
                "aac" -> (b[0].toInt() and 0xFF) == 0xFF && (b[1].toInt() and 0xF0) == 0xF0
                "ogg" -> String(b, 0, 4, Charsets.ISO_8859_1) == "OggS"
                "flac" -> String(b, 0, 4, Charsets.ISO_8859_1) == "fLaC"
                "wav" -> String(b, 0, 4, Charsets.ISO_8859_1) == "RIFF"
                "m4a" -> n >= 8 && String(b, 4, 4, Charsets.ISO_8859_1) == "ftyp"
                else -> false
            }
        }
    } catch (e: Exception) {
        false
    }
}
