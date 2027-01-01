package com.rakaat.counter

import android.content.Context

/** User-controlled tactile feedback for three separate features. */
object HapticSettings {
    private val allowed = setOf("tasbeeh", "counter", "adhan")
    fun enabled(ctx: Context, kind: String): Boolean {
        require(kind in allowed)
        return ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)
            .getBoolean("vibrate_$kind", true)
    }
    fun set(ctx: Context, kind: String, enabled: Boolean) {
        require(kind in allowed)
        ctx.getSharedPreferences("settings", Context.MODE_PRIVATE).edit()
            .putBoolean("vibrate_$kind", enabled).apply()
    }
}
