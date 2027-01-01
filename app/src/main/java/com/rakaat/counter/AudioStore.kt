package com.rakaat.counter

import android.content.Context
import java.io.File

/**
 * Where saved ayah recordings live: filesDir/audio/<reciterId>/SSSAAA.<ext>.
 * It is permanent (clearing the cache never removes it). Only audio is stored here; the Quran text,
 * bookmarks and khatmah live in databases that nothing in this object touches.
 */
object AudioStore {
    val EXTS = listOf("mp3", "m4a", "aac", "ogg", "flac", "wav")
    private val NAME = Regex("^(\\d{3})(\\d{3})\\.(mp3|m4a|aac|ogg|flac|wav)$")

    class Stats(val ayat: Int, val bytes: Long, val bad: Int)

    fun root(ctx: Context) = File(ctx.filesDir, "audio")
    fun dir(ctx: Context, r: Reciters.Reciter) = File(root(ctx), r.id)

    fun target(ctx: Context, r: Reciters.Reciter, surah: Int, ayah: Int, ext: String) =
        File(dir(ctx, r), String.format(java.util.Locale.US, "%03d%03d.%s", surah, ayah, ext))

    /** A recording counts as present only if it is a finished, non-trivial file. */
    fun find(ctx: Context, r: Reciters.Reciter, surah: Int, ayah: Int): File? {
        for (e in EXTS) {
            val f = target(ctx, r, surah, ayah, e)
            if (f.isFile && f.length() > MIN_BYTES) return f
        }
        return null
    }

    fun stats(ctx: Context, r: Reciters.Reciter): Stats {
        var n = 0
        var bytes = 0L
        var bad = 0
        dir(ctx, r).listFiles()?.forEach {
            if (!it.isFile) return@forEach
            if (NAME.matches(it.name) && it.length() > MIN_BYTES) { n++; bytes += it.length() } else bad++
        }
        return Stats(n, bytes, bad)
    }

    /** surah -> number of saved ayat. */
    fun bySurah(ctx: Context, r: Reciters.Reciter): Map<Int, Int> {
        val m = java.util.TreeMap<Int, Int>()
        dir(ctx, r).listFiles()?.forEach {
            val g = NAME.matchEntire(it.name)?.groupValues ?: return@forEach
            if (it.length() > MIN_BYTES) m[g[1].toInt()] = (m[g[1].toInt()] ?: 0) + 1
        }
        return m
    }

    fun deleteSurah(ctx: Context, r: Reciters.Reciter, surah: Int) {
        val prefix = String.format(java.util.Locale.US, "%03d", surah)
        dir(ctx, r).listFiles()?.forEach { if (NAME.matches(it.name) && it.name.startsWith(prefix)) it.delete() }
    }

    /** Removes leftovers (".part", empty or unrecognised files). Valid recordings are kept. */
    fun cleanBad(ctx: Context, r: Reciters.Reciter) {
        dir(ctx, r).listFiles()?.forEach {
            if (it.isFile && !(NAME.matches(it.name) && it.length() > MIN_BYTES)) it.delete()
        }
    }

    fun deleteRecordings(ctx: Context, r: Reciters.Reciter) {
        dir(ctx, r).listFiles()?.forEach { it.delete() }
        dir(ctx, r).delete()
    }

    fun deleteAll(ctx: Context) {
        Reciters.list(ctx).forEach { deleteRecordings(ctx, it) }
    }

    fun total(ctx: Context): Stats {
        var n = 0
        var b = 0L
        var bad = 0
        Reciters.list(ctx).forEach { val s = stats(ctx, it); n += s.ayat; b += s.bytes; bad += s.bad }
        return Stats(n, b, bad)
    }

    fun cacheBytes(ctx: Context): Long = sizeOf(ctx.cacheDir)

    /** Clears only cacheDir (temporary files). Recordings and user data are never in there. */
    fun clearCache(ctx: Context) {
        ctx.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
    }

    private fun sizeOf(f: File): Long =
        if (f.isFile) f.length() else (f.listFiles()?.sumOf { sizeOf(it) } ?: 0L)

    fun format(ctx: Context, bytes: Long): String =
        android.text.format.Formatter.formatShortFileSize(ctx, bytes)

    private const val MIN_BYTES = 1024
}
