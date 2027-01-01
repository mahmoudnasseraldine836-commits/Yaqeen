package com.rakaat.counter

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import com.google.android.material.color.MaterialColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** A ring of beads (a tasbeeh). The first [filled] beads are drawn in the theme's primary colour. */
class BeadsView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyle: Int = 0
) : View(context, attrs, defStyle) {

    private var total = 33
    private var filled = 0
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    fun set(total: Int, filled: Int) {
        this.total = total.coerceAtLeast(1)
        this.filled = filled.coerceIn(0, this.total)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val on = MaterialColors.getColor(this, com.google.android.material.R.attr.colorPrimary)
        val off = MaterialColors.getColor(this, com.google.android.material.R.attr.colorPrimaryContainer)
        val cx = width / 2f
        val cy = height / 2f
        val ringR = min(width, height) / 2f * 0.86f
        // Bead radius so that neighbouring beads nearly touch, but never bigger than 14dp.
        val maxR = 14 * resources.displayMetrics.density
        val beadR = min(maxR, (PI.toFloat() * ringR / total) * 0.82f)
        val pixel = PixelUi.isEnabled(context)
        paint.isAntiAlias = !pixel
        for (i in 0 until total) {
            val a = -PI / 2 - 2 * PI * i / total // start at the top, go anticlockwise (RTL feel)
            val x = cx + (ringR * cos(a)).toFloat()
            val y = cy + (ringR * sin(a)).toFloat()
            paint.color = if (i < filled) on else off
            if (pixel) {
                // Bead pixels change shape only; counts, vibrations and prayer text stay untouched.
                val half = beadR.coerceAtLeast(2f)
                canvas.drawRect(x-half, y-half, x+half, y+half, paint)
                paint.color = if (i < filled) 0x77FFFFFF else 0x44888888
                canvas.drawRect(x-half, y-half, x, y-half/3f, paint)
            } else {
                canvas.drawCircle(x, y, beadR, paint)
            }
        }
    }
}
