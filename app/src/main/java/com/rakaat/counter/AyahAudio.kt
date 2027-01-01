package com.rakaat.counter

import android.content.Context
import android.os.Handler
import android.os.Looper
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * Downloads exactly one ayah recording on request and keeps it in app storage (filesDir/audio/<reciter>/),
 * so it plays offline afterwards and is NOT removed when the cache is cleared.
 * - the file is written as .part and renamed only after it passed the checks (no half files are ever played)
 * - the same ayah requested twice at once shares one download
 * - nothing else is ever downloaded (no next ayah, no full sura)
 */
object AyahAudio {
    const val ERR_NETWORK = 1   // no connection / timeout
    const val ERR_INVALID = 2   // server answered but the file is missing or not a valid mp3

    interface Listener {
        fun onProgress(percent: Int)   // -1 when the size is unknown
        fun onDone(file: File)
        fun onError(kind: Int)
    }

    class Job internal constructor(val key: String) {
        internal val listeners = ArrayList<Listener>()
        @Volatile internal var cancelled = false
    }

    private val io = Executors.newFixedThreadPool(2)
    private val main = Handler(Looper.getMainLooper())
    private val jobs = HashMap<String, Job>() // touched on the main thread only

    fun file(ctx: Context, r: Reciters.Reciter, surah: Int, ayah: Int): File =
        AudioStore.target(ctx, r, surah, ayah, "mp3")

    fun cached(ctx: Context, r: Reciters.Reciter, surah: Int, ayah: Int): File? =
        AudioStore.find(ctx, r, surah, ayah)

    /** Main thread only. */
    fun fetch(ctx: Context, r: Reciters.Reciter, surah: Int, ayah: Int, l: Listener): Job {
        val target = file(ctx.applicationContext, r, surah, ayah)
        val key = target.absolutePath
        jobs[key]?.let { it.listeners.add(l); return it }
        val job = Job(key)
        job.listeners.add(l)
        jobs[key] = job
        val url = Reciters.url(r, surah, ayah)
        io.execute { download(job, url, target) }
        return job
    }

    /** Main thread only. Stops the download when nobody is waiting for it any more. */
    fun detach(job: Job, l: Listener) {
        job.listeners.remove(l)
        if (job.listeners.isEmpty()) job.cancelled = true
    }

    private fun download(job: Job, url: String, target: File) {
        val part = File(target.parentFile, target.name + ".part")
        var conn: HttpURLConnection? = null
        try {
            target.parentFile?.mkdirs()
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15000
                readTimeout = 20000
                instanceFollowRedirects = true
            }
            if (conn.responseCode != 200) return finish(job, part, null, ERR_INVALID)
            val total = conn.contentLength
            var read = 0
            var lastPct = -2
            conn.inputStream.use { input ->
                FileOutputStream(part).use { out ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        if (job.cancelled) return finish(job, part, null, 0)
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        read += n
                        val pct = if (total > 0) read * 100 / total else -1
                        if (pct != lastPct) { lastPct = pct; main.post { notifyProgress(job, pct) } }
                    }
                }
            }
            val complete = (total <= 0 || read == total) && read > MIN_BYTES && looksLikeMp3(part)
            if (!complete) return finish(job, part, null, ERR_INVALID)
            if (target.exists()) target.delete()
            if (!part.renameTo(target)) return finish(job, part, null, ERR_INVALID)
            finish(job, part, target, 0)
        } catch (e: java.io.IOException) {
            finish(job, part, null, ERR_NETWORK)
        } catch (e: Exception) {
            finish(job, part, null, ERR_INVALID)
        } finally {
            conn?.disconnect()
        }
    }

    private fun looksLikeMp3(f: File): Boolean = try {
        f.inputStream().use { s ->
            val b = ByteArray(3)
            s.read(b) == 3 &&
                ((b[0] == 'I'.code.toByte() && b[1] == 'D'.code.toByte() && b[2] == '3'.code.toByte()) ||
                    ((b[0].toInt() and 0xFF) == 0xFF && (b[1].toInt() and 0xE0) == 0xE0))
        }
    } catch (e: Exception) {
        false
    }

    private fun notifyProgress(job: Job, pct: Int) {
        if (jobs[job.key] !== job) return
        for (l in ArrayList(job.listeners)) l.onProgress(pct)
    }

    private fun finish(job: Job, part: File, done: File?, err: Int) {
        if (done == null) part.delete()
        main.post {
            if (jobs[job.key] === job) jobs.remove(job.key)
            if (job.cancelled) return@post
            for (l in ArrayList(job.listeners)) if (done != null) l.onDone(done) else l.onError(err)
        }
    }

    private const val MIN_BYTES = 1000
}
