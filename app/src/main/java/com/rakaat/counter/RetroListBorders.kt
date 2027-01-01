package com.rakaat.counter

import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import androidx.recyclerview.widget.RecyclerView

/** Pixel borders around non-scriptural list rows; does not alter the row text. */
class RetroListBorders(private val color: Int, private val unit: Int, private val gutter: Int) : RecyclerView.ItemDecoration() {
    private val paint = Paint().apply { isAntiAlias = false; style = Paint.Style.FILL; this.color = this@RetroListBorders.color }
    override fun onDrawOver(canvas: Canvas, parent: RecyclerView, state: RecyclerView.State) {
        val u = unit.toFloat().coerceAtLeast(1f)
        val gap = gutter.toFloat()
        for (i in 0 until parent.childCount) {
            val child = parent.getChildAt(i)
            val left = child.left.toFloat() + gap
            val right = child.right.toFloat() - gap
            val top = child.top.toFloat() + gap / 2
            val bottom = child.bottom.toFloat() - gap / 2
            if (right <= left + 10 * u || bottom <= top + 7 * u) continue
            fun px(l: Float, t: Float, r: Float, b: Float) { canvas.drawRect(l, t, r, b, paint) }
            px(left + 2*u, top, right - 2*u, top + u)
            px(left + 2*u, bottom - u, right - 2*u, bottom)
            px(left, top + 2*u, left + u, bottom - 2*u)
            px(right - u, top + 2*u, right, bottom - 2*u)
            px(left + u, top + u, left + 2*u, top + 2*u)
            px(right - 2*u, top + u, right - u, top + 2*u)
            px(left + u, bottom - 2*u, left + 2*u, bottom - u)
            px(right - 2*u, bottom - 2*u, right - u, bottom - u)
        }
    }
}
