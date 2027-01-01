package com.rakaat.counter

import android.graphics.Canvas
import android.graphics.Paint
import android.text.style.ReplacementSpan

/**
 * The words of the sajda (prostration) ayat that carry a line ABOVE them in the reference mushaf
 * screenshots supplied by the app owner (15 screenshots, one per sajda). Each entry was read from the
 * screenshot, measured, and matched against Tanzil's text; nothing is derived from meaning or roots.
 *
 * [phrase] is the marked word(s) in plain letters (no tashkeel, same normalisation as search). At
 * display time the phrase must be found exactly once in the ayah, otherwise no line is drawn.
 * Note that in some places the marked words are in the ayah BEFORE the one that closes the sajda
 * (16:49 / 17:107 / 27:25), exactly as in the reference.
 */
object SajdaMarks {
    class Mark(val surah: Int, val ayah: Int, val phrase: String)

    val all = listOf(
        Mark(7, 206, "يسجدون"),
        Mark(13, 15, "ولله يسجد"),
        Mark(16, 49, "ولله يسجد"),
        Mark(17, 107, "يخرون للاذقان سجدا"),
        Mark(19, 58, "خروا سجدا"),
        Mark(22, 18, "يسجد له"),
        Mark(22, 77, "واسجدوا"),
        Mark(25, 60, "اسجدوا"),
        Mark(27, 25, "الا يسجدوا"),
        Mark(32, 15, "خروا سجدا"),
        Mark(38, 24, "وخر راكعا"),
        Mark(41, 37, "واسجدوا لله"),
        Mark(53, 62, "فاسجدوا لله"),
        Mark(84, 21, "يسجدون"),
        Mark(96, 19, "واسجد")
    )

    /**
     * Character ranges (one per word, each including the space that follows it inside the phrase,
     * so the line is continuous) to draw the line over. Empty when there is no mark for this ayah
     * or the phrase cannot be located exactly once.
     */
    fun ranges(surah: Int, ayah: Int, text: String): List<IntRange> {
        val mark = all.firstOrNull { it.surah == surah && it.ayah == ayah } ?: return emptyList()
        val tokens = ArrayList<IntRange>()
        val plain = ArrayList<String>()
        var i = 0
        while (i < text.length) {
            if (text[i] == ' ') { i++; continue }
            val start = i
            while (i < text.length && text[i] != ' ') i++
            val p = Quran.normalize(text.substring(start, i))
            if (p.isNotEmpty()) { tokens.add(start until i); plain.add(p) }
        }
        val words = mark.phrase.split(' ')
        val hits = (0..plain.size - words.size).filter { s -> words.indices.all { plain[s + it] == words[it] } }
        if (hits.size != 1) return emptyList()
        val first = hits[0]
        return words.indices.map { k ->
            val t = tokens[first + k]
            // include the following space for all but the last word
            if (k < words.lastIndex) t.first..t.last + 1 else t
        }
    }
}

/** Draws the word normally and a thin line above it. The line follows the text size. */
class OverlineSpan(private val lineColor: Int) : ReplacementSpan() {
    override fun getSize(paint: Paint, text: CharSequence, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int =
        Math.ceil(paint.measureText(text, start, end).toDouble()).toInt()

    override fun draw(
        canvas: Canvas, text: CharSequence, start: Int, end: Int,
        x: Float, top: Int, y: Int, bottom: Int, paint: Paint
    ) {
        val w = paint.measureText(text, start, end)
        canvas.drawTextRun(text, start, end, start, end, x, y.toFloat(), true, paint)
        val line = Paint(paint)
        line.color = lineColor
        line.style = Paint.Style.FILL
        val thick = maxOf(2f, paint.textSize * 0.045f)
        val ly = maxOf(top.toFloat(), y + paint.fontMetrics.ascent + paint.textSize * 0.04f)
        canvas.drawRect(x, ly, x + w, ly + thick, line)
    }
}
