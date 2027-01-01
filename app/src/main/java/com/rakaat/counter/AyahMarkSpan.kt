package com.rakaat.counter

import android.graphics.Canvas
import android.graphics.Paint
import android.text.style.ReplacementSpan

/**
 * End-of-ayah sign with the number inside a ring, drawn in the rendering layer (no change to the Quran text,
 * no font needed). It replaces only the placeholder character the reader appends after the ayah text.
 * Sizes follow the text size, so it scales with font size and font scale.
 */
class AyahMarkSpan(private val number: String, private val color: Int) : ReplacementSpan() {

    override fun getSize(paint: Paint, text: CharSequence, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int =
        (paint.textSize * 1.25f + gap(paint) * 2).toInt()

    private fun gap(paint: Paint) = paint.textSize * 0.12f

    override fun draw(
        canvas: Canvas, text: CharSequence, start: Int, end: Int,
        x: Float, top: Int, y: Int, bottom: Int, paint: Paint
    ) {
        val size = paint.textSize
        val r = size * 0.5f
        val cx = x + gap(paint) + size * 0.625f
        val cy = y - size * 0.32f

        val p = Paint(paint)
        p.color = color
        p.isAntiAlias = true

        // small beads on the outside, like the ornament of a printed mushaf
        p.style = Paint.Style.FILL
        val beads = 14
        for (i in 0 until beads) {
            val a = Math.PI * 2 * i / beads
            canvas.drawCircle(
                (cx + Math.cos(a) * (r + size * 0.07f)).toFloat(),
                (cy + Math.sin(a) * (r + size * 0.07f)).toFloat(), size * 0.035f, p
            )
        }
        p.style = Paint.Style.STROKE
        p.strokeWidth = maxOf(1.2f, size * 0.045f)
        canvas.drawCircle(cx, cy, r, p)
        p.strokeWidth = maxOf(0.8f, size * 0.025f)
        canvas.drawCircle(cx, cy, r * 0.8f, p)

        // the number, shrunk when it has three digits so it always stays inside the ring
        p.style = Paint.Style.FILL
        p.textAlign = Paint.Align.CENTER
        p.textSize = size * when (number.length) { 1 -> 0.58f; 2 -> 0.5f; else -> 0.4f }
        val fm = p.fontMetrics
        canvas.drawText(number, cx, cy - (fm.ascent + fm.descent) / 2f, p)
    }
}
