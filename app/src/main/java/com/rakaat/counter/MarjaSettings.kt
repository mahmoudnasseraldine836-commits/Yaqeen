package com.rakaat.counter

import android.content.Context

object MarjaSettings {
    private val ids = arrayOf("unspecified", "khamenei", "sistani", "fadlallah")
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("religious_settings", Context.MODE_PRIVATE)
    fun labels(ctx: Context): Array<String> = ctx.resources.getStringArray(R.array.marja_names)
    fun index(ctx: Context): Int = ids.indexOf(prefs(ctx).getString("marja", "unspecified")).coerceAtLeast(0)
    fun id(ctx: Context): String = ids[index(ctx)]
    fun label(ctx: Context): String = labels(ctx)[index(ctx)]
    fun set(ctx: Context, index: Int) {
        require(index in ids.indices)
        prefs(ctx).edit().putString("marja", ids[index]).apply()
    }
}
