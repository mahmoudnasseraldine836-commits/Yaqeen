package com.rakaat.counter

import android.app.Activity
import android.content.Context

/** Colour themes the person can switch between. The choice is saved in "settings". */
object Themes {
    class Option(val nameRes: Int, val styleRes: Int, val swatch: Int, val widgetBg: Int, val quranWidgetBg: Int, val glass: Boolean = false)

    val all = listOf(
        Option(R.string.theme_green, R.style.Theme_RakaatCounter, 0xFF1F7A5C.toInt(), R.drawable.bg_widget_t0, R.drawable.bg_widget_q0),
        Option(R.string.theme_blue, R.style.Theme_RakaatCounter_Blue, 0xFF1E6FB8.toInt(), R.drawable.bg_widget_t1, R.drawable.bg_widget_q1),
        Option(R.string.theme_purple, R.style.Theme_RakaatCounter_Purple, 0xFF6B4FB3.toInt(), R.drawable.bg_widget_t2, R.drawable.bg_widget_q2),
        Option(R.string.theme_amber, R.style.Theme_RakaatCounter_Amber, 0xFF9A6A12.toInt(), R.drawable.bg_widget_t3, R.drawable.bg_widget_q3),
        Option(R.string.theme_rose, R.style.Theme_RakaatCounter_Rose, 0xFFB23A62.toInt(), R.drawable.bg_widget_t4, R.drawable.bg_widget_q4),
        Option(R.string.theme_red, R.style.Theme_RakaatCounter_Red, 0xFFB3261E.toInt(), R.drawable.bg_widget_t5, R.drawable.bg_widget_q5),
        Option(R.string.theme_glass, R.style.Theme_RakaatCounter_Glass, 0xFF2E8B6B.toInt(), R.drawable.bg_widget_t6, R.drawable.bg_widget_q6, glass = true)
    )

    fun index(ctx: Context): Int =
        ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)
            .getInt("theme_index", 0).coerceIn(0, all.lastIndex)

    fun save(ctx: Context, index: Int) {
        ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)
            .edit().putInt("theme_index", index).apply()
    }

    fun widgetBackground(ctx: Context): Int = all[index(ctx)].widgetBg
    fun quranWidgetBackground(ctx: Context): Int = all[index(ctx)].quranWidgetBg

    /** Call before super.onCreate() in every activity. */
    fun apply(activity: Activity) {
        activity.setTheme(all[index(activity)].styleRes)
        if (activity.getSharedPreferences("settings", Context.MODE_PRIVATE).getBoolean("oled_mode", false)) activity.theme.applyStyle(R.style.ThemeOverlay_Yaqeen_Oled, true)
        // Static M3 shapes are installed before view inflation, avoiding layout mutations.
        if (PixelUi.isEnabled(activity)) activity.theme.applyStyle(R.style.ThemeOverlay_Yaqeen_Retro, true)
        // The 16-bit art, textures and navigation sprites are applied after inflation.
    }
}
