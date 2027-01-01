package com.rakaat.counter

import android.content.Context

/**
 * The reading options of the Quran reader. They live in the same "settings" SharedPreferences
 * the rest of the app already uses (no second preferences system). Only the rendering changes;
 * the Quran text itself is never touched.
 */
object AppSettings {
    const val FONT_MIN = 20
    const val FONT_MAX = 48
    const val FONT_DEFAULT = 28
    const val SPACING_MIN = 1.3f
    const val SPACING_MAX = 2.4f
    const val SPACING_DEFAULT = 1.7f

    private const val K_FONT = "quran_font_size"          // same key the reader's +/- buttons already use
    private const val K_SPACING = "quran_line_spacing"
    private const val K_NUMBERS = "quran_show_numbers"
    private const val K_WORD_SPACING = "quran_word_spacing"

    private const val K_RECITER = "audio_reciter"
    private const val K_CONT = "audio_continuous"
    private const val K_REPEAT = "audio_repeat"

    fun reciterId(c: Context): String = p(c).getString(K_RECITER, "basit_murattal") ?: "basit_murattal"
    fun setReciterId(c: Context, v: String) = p(c).edit().putString(K_RECITER, v).apply()
    /** Off by default: after an ayah ends, playback stops. */
    fun continuous(c: Context): Boolean = p(c).getBoolean(K_CONT, false)
    fun setContinuous(c: Context, v: Boolean) = p(c).edit().putBoolean(K_CONT, v).apply()
    fun repeat(c: Context): Boolean = p(c).getBoolean(K_REPEAT, false)
    fun setRepeat(c: Context, v: Boolean) = p(c).edit().putBoolean(K_REPEAT, v).apply()

    private const val K_FACE = "quran_font_face"
    const val FACE_AMIRI = "amiri"
    const val FACE_HAFS = "hafs"
    const val FACE_UTHMANI = "uthmani"
    fun fontFace(c: Context): String = when (p(c).getString(K_FACE, FACE_AMIRI)) {
        FACE_HAFS -> FACE_HAFS
        else -> FACE_AMIRI // Migrate the problematic KFGQPC choice to the previous font.
    }
    fun setFontFace(c: Context, v: String) = p(c).edit().putString(K_FACE, v).apply()

    private fun p(c: Context) = c.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun fontSize(c: Context): Int = p(c).getInt(K_FONT, FONT_DEFAULT).coerceIn(FONT_MIN, FONT_MAX)
    fun setFontSize(c: Context, v: Int) = p(c).edit().putInt(K_FONT, v.coerceIn(FONT_MIN, FONT_MAX)).apply()

    fun lineSpacing(c: Context): Float = p(c).getFloat(K_SPACING, SPACING_DEFAULT).coerceIn(SPACING_MIN, SPACING_MAX)
    fun setLineSpacing(c: Context, v: Float) = p(c).edit().putFloat(K_SPACING, v.coerceIn(SPACING_MIN, SPACING_MAX)).apply()

    fun wordSpacing(c: Context): Float = p(c).getFloat(K_WORD_SPACING, 1.0f).coerceIn(1.0f, 1.8f)
    fun setWordSpacing(c: Context, v: Float) = p(c).edit().putFloat(K_WORD_SPACING, v.coerceIn(1.0f, 1.8f)).apply()

    fun showAyahNumbers(c: Context): Boolean = p(c).getBoolean(K_NUMBERS, true)
    fun setShowAyahNumbers(c: Context, v: Boolean) = p(c).edit().putBoolean(K_NUMBERS, v).apply()


    /** Restores only the three reading options. Bookmarks, khatmah and everything else stay as they are. */
    fun resetReading(c: Context) {
        p(c).edit().remove(K_FACE).remove(K_FONT).remove(K_SPACING).remove(K_WORD_SPACING).remove(K_NUMBERS).apply()
    }
}
