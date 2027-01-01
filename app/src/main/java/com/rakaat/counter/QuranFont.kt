package com.rakaat.counter

import android.content.Context
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat

/** The font the user picked for Quran text. Only the look changes; the text itself is never touched. */
object QuranFont {
    fun typeface(ctx: Context): Typeface? = ResourcesCompat.getFont(
        ctx, when (AppSettings.fontFace(ctx)) {
            AppSettings.FACE_HAFS -> R.font.me_quran
            else -> R.font.amiri_quran
        }
    )

    /**
     * The text as drawn, plus a map from original character positions to drawn positions.
     */
    class Shown(val text: String, private val map: IntArray) {
        fun range(r: IntRange): IntRange? {
            if (r.first < 0 || r.last + 1 >= map.size) return null
            val a = map[r.first]
            val b = map[r.last + 1] - 1
            return if (b >= a) a..b else null
        }
    }

    /**
     * يعرض النص العثماني الأصلي من Tanzil كما هو دون أي حذف أو استبدال.
     * خط KFGQPC سيتكفل بتركيب الحركات (GPOS / Mark-to-Mark) تلقائياً
     * عند تفعيلها في TextView.
     */
    fun show(ctx: Context, text: String): Shown {
        // بما أننا لم نعد نحذف أو نعدل أي حرف، فإن التطابق بين النص الأصلي والمعروض هو 1:1
        val map = IntArray(text.length + 1)
        for (i in map.indices) {
            map[i] = i
        }
        return Shown(text, map)
    }

    fun display(ctx: Context, text: String): String = text

    fun label(ctx: Context): String = ctx.getString(
        when (AppSettings.fontFace(ctx)) {
            AppSettings.FACE_HAFS -> R.string.font_hafs
            else -> R.string.font_amiri
        }
    )
}