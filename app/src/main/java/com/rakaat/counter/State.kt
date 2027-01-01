package com.rakaat.counter

/**
 * In-memory state kept while the app process is alive, so the counts survive
 * leaving the counter screen, switching pages and toggling dark / light mode.
 */
object CounterState {
    var prayerIndex = 0

    /** The rak'ah the person is in now (1-based). It only changes when the NEXT rak'ah's first sujood starts. */
    var rakaa = 1

    /** Sujood inside the current rak'ah: 0, 1 or 2. After 2 it stays 2 until the next rak'ah begins. */
    var sujood = 0

    /** True once the "rak'ah finished" vibration/sound was given for the current (rakaa, sujood=2). */
    var signaled = false

    val inProgress: Boolean
        get() = sujood > 0 || rakaa > 1

    private var restored = false

    /** Reads the saved progress once per process, so an unfinished prayer survives the app being killed. */
    fun restore(ctx: android.content.Context) {
        if (restored) return
        restored = true
        val p = ctx.getSharedPreferences("settings", android.content.Context.MODE_PRIVATE)
        if (!p.getBoolean("counter_saved", false)) return
        prayerIndex = p.getInt("counter_prayer", 0).coerceAtLeast(0)
        rakaa = p.getInt("counter_rakaa", 1).coerceAtLeast(1)
        sujood = p.getInt("counter_sujood", 0).coerceIn(0, 2)
        signaled = p.getBoolean("counter_signaled", false)
    }

    fun persist(ctx: android.content.Context) {
        restored = true
        ctx.getSharedPreferences("settings", android.content.Context.MODE_PRIVATE).edit()
            .putBoolean("counter_saved", true)
            .putInt("counter_prayer", prayerIndex)
            .putInt("counter_rakaa", rakaa)
            .putInt("counter_sujood", sujood)
            .putBoolean("counter_signaled", signaled)
            .apply()
    }

    fun start(index: Int) {
        prayerIndex = index
        reset()
    }

    fun reset() {
        rakaa = 1
        sujood = 0
        signaled = false
    }
}

/**
 * Tasbeeh counts. Saved in SharedPreferences so they survive closing the app completely.
 */
object TasbeehState {
    var zahraMode = true
    var stepIndex = 0
    var stepCount = 0
    var zahraDone = false
    var openCount = 0

    private var loaded = false

    /** Forces the next load() to re-read the saved values (after a restore or a delete). */
    fun invalidate() { loaded = false; zahraMode = true; stepIndex = 0; stepCount = 0; zahraDone = false; openCount = 0 }

    fun load(ctx: android.content.Context) {
        if (loaded) return
        loaded = true
        val p = ctx.getSharedPreferences("settings", android.content.Context.MODE_PRIVATE)
        zahraMode = p.getBoolean("tasbeeh_zahra_mode", true)
        stepIndex = p.getInt("tasbeeh_step_index", 0)
        stepCount = p.getInt("tasbeeh_step_count", 0)
        zahraDone = p.getBoolean("tasbeeh_zahra_done", false)
        openCount = p.getInt("tasbeeh_open_count", 0)
    }

    fun save(ctx: android.content.Context) {
        ctx.getSharedPreferences("settings", android.content.Context.MODE_PRIVATE).edit()
            .putBoolean("tasbeeh_zahra_mode", zahraMode)
            .putInt("tasbeeh_step_index", stepIndex)
            .putInt("tasbeeh_step_count", stepCount)
            .putBoolean("tasbeeh_zahra_done", zahraDone)
            .putInt("tasbeeh_open_count", openCount)
            .apply()
    }
}
