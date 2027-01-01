package com.rakaat.counter

import android.content.Context
import android.content.res.Configuration
import androidx.appcompat.app.AppCompatDelegate

/** The widget host has no app theme: select a concrete RemoteViews layout using saved settings. */
object WidgetAppearance {
    data class Palette(val prayerLayout: Int, val quranLayout: Int, val accent: Int, val text: Int, val muted: Int)
    private val light = arrayOf(
        Palette(R.layout.widget_prayer_green_light, R.layout.widget_quran_green_light, 0xFF1E5C40.toInt(), 0xFF1B2A22.toInt(), 0xFF66736A.toInt()),
        Palette(R.layout.widget_prayer_blue_light, R.layout.widget_quran_blue_light, 0xFF1E6FB8.toInt(), 0xFF131C26.toInt(), 0xFF566574.toInt()),
        Palette(R.layout.widget_prayer_purple_light, R.layout.widget_quran_purple_light, 0xFF6B4FB3.toInt(), 0xFF1D1727.toInt(), 0xFF675F75.toInt()),
        Palette(R.layout.widget_prayer_amber_light, R.layout.widget_quran_amber_light, 0xFF9A6A12.toInt(), 0xFF261C0C.toInt(), 0xFF706552.toInt()),
        Palette(R.layout.widget_prayer_rose_light, R.layout.widget_quran_rose_light, 0xFFB23A62.toInt(), 0xFF25151B.toInt(), 0xFF75606A.toInt()),
        Palette(R.layout.widget_prayer_red_light, R.layout.widget_quran_red_light, 0xFFB3261E.toInt(), 0xFF261514.toInt(), 0xFF75605E.toInt()),
        Palette(R.layout.widget_prayer_glass_light, R.layout.widget_quran_glass_light, 0xFF0E7A57.toInt(), 0xFF12231C.toInt(), 0xFF4A5F55.toInt()),
    )
    private val dark = arrayOf(
        Palette(R.layout.widget_prayer_green_dark, R.layout.widget_quran_green_dark, 0xFF5FD0A3.toInt(), 0xFFE3EBE6.toInt(), 0xFF9DAFA6.toInt()),
        Palette(R.layout.widget_prayer_blue_dark, R.layout.widget_quran_blue_dark, 0xFF7DB8F0.toInt(), 0xFFE2E9F0.toInt(), 0xFF9AAAB9.toInt()),
        Palette(R.layout.widget_prayer_purple_dark, R.layout.widget_quran_purple_dark, 0xFFC0A9F5.toInt(), 0xFFEAE4F2.toInt(), 0xFFAEA5BC.toInt()),
        Palette(R.layout.widget_prayer_amber_dark, R.layout.widget_quran_amber_dark, 0xFFE8B84F.toInt(), 0xFFEFE7D6.toInt(), 0xFFB5A98F.toInt()),
        Palette(R.layout.widget_prayer_rose_dark, R.layout.widget_quran_rose_dark, 0xFFF29BB8.toInt(), 0xFFF0E4E8.toInt(), 0xFFB8A3AC.toInt()),
        Palette(R.layout.widget_prayer_red_dark, R.layout.widget_quran_red_dark, 0xFFF2A39C.toInt(), 0xFFF0E4E3.toInt(), 0xFFB8A4A2.toInt()),
        Palette(R.layout.widget_prayer_glass_dark, R.layout.widget_quran_glass_dark, 0xFF5FD3A8.toInt(), 0xFFEAF4EE.toInt(), 0xFFAFC3B8.toInt()),
    )
    private val oled = arrayOf(
        Palette(R.layout.widget_prayer_green_oled, R.layout.widget_quran_green_oled, 0xFF5FD0A3.toInt(), 0xFFEEEEEE.toInt(), 0xFFBDBDBD.toInt()),
        Palette(R.layout.widget_prayer_blue_oled, R.layout.widget_quran_blue_oled, 0xFF7DB8F0.toInt(), 0xFFEEEEEE.toInt(), 0xFFBDBDBD.toInt()),
        Palette(R.layout.widget_prayer_purple_oled, R.layout.widget_quran_purple_oled, 0xFFC0A9F5.toInt(), 0xFFEEEEEE.toInt(), 0xFFBDBDBD.toInt()),
        Palette(R.layout.widget_prayer_amber_oled, R.layout.widget_quran_amber_oled, 0xFFE8B84F.toInt(), 0xFFEEEEEE.toInt(), 0xFFBDBDBD.toInt()),
        Palette(R.layout.widget_prayer_rose_oled, R.layout.widget_quran_rose_oled, 0xFFF29BB8.toInt(), 0xFFEEEEEE.toInt(), 0xFFBDBDBD.toInt()),
        Palette(R.layout.widget_prayer_red_oled, R.layout.widget_quran_red_oled, 0xFFF2A39C.toInt(), 0xFFEEEEEE.toInt(), 0xFFBDBDBD.toInt()),
        Palette(R.layout.widget_prayer_glass_oled, R.layout.widget_quran_glass_oled, 0xFF5FD3A8.toInt(), 0xFFEEEEEE.toInt(), 0xFFBDBDBD.toInt()),
    )

    private val pixelSurface = arrayOf(
        intArrayOf(R.drawable.bg_pixel_widget_surface_green_light, R.drawable.bg_pixel_widget_surface_blue_light, R.drawable.bg_pixel_widget_surface_purple_light, R.drawable.bg_pixel_widget_surface_amber_light, R.drawable.bg_pixel_widget_surface_rose_light, R.drawable.bg_pixel_widget_surface_red_light, R.drawable.bg_pixel_widget_surface_glass_light),
        intArrayOf(R.drawable.bg_pixel_widget_surface_green_dark, R.drawable.bg_pixel_widget_surface_blue_dark, R.drawable.bg_pixel_widget_surface_purple_dark, R.drawable.bg_pixel_widget_surface_amber_dark, R.drawable.bg_pixel_widget_surface_rose_dark, R.drawable.bg_pixel_widget_surface_red_dark, R.drawable.bg_pixel_widget_surface_glass_dark),
        intArrayOf(R.drawable.bg_pixel_widget_surface_green_oled, R.drawable.bg_pixel_widget_surface_blue_oled, R.drawable.bg_pixel_widget_surface_purple_oled, R.drawable.bg_pixel_widget_surface_amber_oled, R.drawable.bg_pixel_widget_surface_rose_oled, R.drawable.bg_pixel_widget_surface_red_oled, R.drawable.bg_pixel_widget_surface_glass_oled),
    )
    private val pixelChip = arrayOf(
        intArrayOf(R.drawable.bg_pixel_widget_chip_green_light, R.drawable.bg_pixel_widget_chip_blue_light, R.drawable.bg_pixel_widget_chip_purple_light, R.drawable.bg_pixel_widget_chip_amber_light, R.drawable.bg_pixel_widget_chip_rose_light, R.drawable.bg_pixel_widget_chip_red_light, R.drawable.bg_pixel_widget_chip_glass_light),
        intArrayOf(R.drawable.bg_pixel_widget_chip_green_dark, R.drawable.bg_pixel_widget_chip_blue_dark, R.drawable.bg_pixel_widget_chip_purple_dark, R.drawable.bg_pixel_widget_chip_amber_dark, R.drawable.bg_pixel_widget_chip_rose_dark, R.drawable.bg_pixel_widget_chip_red_dark, R.drawable.bg_pixel_widget_chip_glass_dark),
        intArrayOf(R.drawable.bg_pixel_widget_chip_green_oled, R.drawable.bg_pixel_widget_chip_blue_oled, R.drawable.bg_pixel_widget_chip_purple_oled, R.drawable.bg_pixel_widget_chip_amber_oled, R.drawable.bg_pixel_widget_chip_rose_oled, R.drawable.bg_pixel_widget_chip_red_oled, R.drawable.bg_pixel_widget_chip_glass_oled),
    )
    private val pixelIcon = arrayOf(
        intArrayOf(R.drawable.bg_pixel_widget_icon_green_light, R.drawable.bg_pixel_widget_icon_blue_light, R.drawable.bg_pixel_widget_icon_purple_light, R.drawable.bg_pixel_widget_icon_amber_light, R.drawable.bg_pixel_widget_icon_rose_light, R.drawable.bg_pixel_widget_icon_red_light, R.drawable.bg_pixel_widget_icon_glass_light),
        intArrayOf(R.drawable.bg_pixel_widget_icon_green_dark, R.drawable.bg_pixel_widget_icon_blue_dark, R.drawable.bg_pixel_widget_icon_purple_dark, R.drawable.bg_pixel_widget_icon_amber_dark, R.drawable.bg_pixel_widget_icon_rose_dark, R.drawable.bg_pixel_widget_icon_red_dark, R.drawable.bg_pixel_widget_icon_glass_dark),
        intArrayOf(R.drawable.bg_pixel_widget_icon_green_oled, R.drawable.bg_pixel_widget_icon_blue_oled, R.drawable.bg_pixel_widget_icon_purple_oled, R.drawable.bg_pixel_widget_icon_amber_oled, R.drawable.bg_pixel_widget_icon_rose_oled, R.drawable.bg_pixel_widget_icon_red_oled, R.drawable.bg_pixel_widget_icon_glass_oled),
    )
    private fun variant(context: Context): Int {
        val prefs=context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        if(prefs.getBoolean("oled_mode",false)) return 2
        val dark=when(prefs.getInt("night_mode", AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)){
            AppCompatDelegate.MODE_NIGHT_YES -> true
            AppCompatDelegate.MODE_NIGHT_NO -> false
            else -> (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES
        }
        return if(dark) 1 else 0
    }
    fun pixelSurface(context: Context): Int = pixelSurface[variant(context)][Themes.index(context)]
    fun pixelChip(context: Context): Int = pixelChip[variant(context)][Themes.index(context)]
    fun pixelIcon(context: Context): Int = pixelIcon[variant(context)][Themes.index(context)]

    fun current(context: Context): Palette {
        val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        val index = Themes.index(context)
        if (prefs.getBoolean("oled_mode", false)) return oled[index]
        val isDark = when (prefs.getInt("night_mode", AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)) {
            AppCompatDelegate.MODE_NIGHT_YES -> true
            AppCompatDelegate.MODE_NIGHT_NO -> false
            else -> (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        }
        return (if (isDark) dark else light)[index]
    }
}
