package com.rakaat.counter

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.Drawable
import kotlin.math.max
import kotlin.math.min

/** 16-bit stepped stone/metal bezel. No antialiasing; only used on interface chrome. */
class PixelFrameDrawable(
    private val border: Int,
    private val fill: Int,
    private val shadow: Int,
    private val borderOnly: Boolean = false
) : Drawable() {
    private val paint = Paint().apply { isAntiAlias = false }
    private var opacity = 255
    private fun block(c: Canvas, x: Float, y: Float, w: Float, h: Float, color: Int) {
        if (w <= 0f || h <= 0f) return
        paint.color = color
        paint.alpha = Color.alpha(color) * opacity / 255
        c.drawRect(x, y, x+w, y+h, paint)
    }
    private fun bright(c: Int) = Color.rgb(
        (Color.red(c) + 255) / 2, (Color.green(c) + 255) / 2, (Color.blue(c) + 255) / 2)
    override fun draw(canvas: Canvas) {
        val r = bounds
        val l = r.left.toFloat(); val t = r.top.toFloat()
        val w = r.width().toFloat(); val h = r.height().toFloat()
        if (w < 12f || h < 12f) return
        val unit = max(2f, min(w, h) / 48f).coerceAtMost(5f)
        val step = unit * 2
        if (!borderOnly) {
            block(canvas,l,t,w,h,fill)
            block(canvas,l,t,step,step,shadow)
            block(canvas,l+w-step,t,step,step,shadow)
            block(canvas,l,t+h-step,step,step,shadow)
            block(canvas,l+w-step,t+h-step,step,step,shadow)
        }
        // The 4 stepped corners are deliberately not rounded.
        block(canvas,l+step,t,w-2*step,unit,border)
        block(canvas,l+step,t+h-unit,w-2*step,unit,shadow)
        block(canvas,l,t+step,unit,h-2*step,border)
        block(canvas,l+w-unit,t+step,unit,h-2*step,shadow)
        listOf(l+unit,l+w-step).forEach { x ->
            block(canvas,x,t+unit,unit,unit,border)
            block(canvas,x,t+h-step,unit,unit,shadow)
        }
        block(canvas,l+unit,t+step,unit,unit,border)
        block(canvas,l+w-step,t+step,unit,unit,border)
        block(canvas,l+unit,t+h-step-unit,unit,unit,shadow)
        block(canvas,l+w-step,t+h-step-unit,unit,unit,shadow)
        // Retro highlight + engraved pixels along the header edge.
        block(canvas,l+step+unit,t+unit,w-2*(step+unit),unit,bright(border))
        if (w > 18 * unit) {
            for (i in 0..2) block(canvas,l+step*2+i*step*2,t+unit*3,unit,unit,border)
        }
    }
    override fun setAlpha(alpha: Int) { opacity = alpha.coerceIn(0, 255); invalidateSelf() }
    override fun setColorFilter(filter: ColorFilter?) { paint.colorFilter = filter; invalidateSelf() }
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** Low-contrast pixel-tile floor on UI screens. Not installed on a scripture reader. */
class PixelBackdropDrawable(private val base: Int, private val accent: Int) : Drawable() {
    private val paint = Paint().apply { isAntiAlias = false }
    private var alpha = 255
    override fun draw(canvas: Canvas) {
        val b = bounds
        paint.color = base; paint.alpha = alpha
        canvas.drawRect(b, paint)
        val tile = 66f * (canvas.density / 160f).coerceAtLeast(.75f)
        val px = max(2f, tile / 20f)
        val clip = Rect(); canvas.getClipBounds(clip)
        val top = clip.top.coerceAtLeast(b.top)
        val bottom = clip.bottom.coerceAtMost(b.bottom)
        if (bottom <= top) return
        paint.color = accent; paint.alpha = 18 * alpha / 255
        val start = (top / tile).toInt() - 1
        val end = (bottom / tile).toInt() + 1
        val cols = (b.width() / tile).toInt() + 1
        for (j in start..end) for (i in 0..cols) {
            val x = b.left + i * tile
            val y = j * tile
            canvas.drawRect(x, y, x + px*2, y + px*2, paint)
            if ((i+j) % 3 == 0) canvas.drawRect(x + tile*.48f, y + tile*.52f, x+tile*.48f+px, y+tile*.52f+px, paint)
        }
    }
    override fun setAlpha(alpha: Int) { this.alpha = alpha.coerceIn(0, 255); invalidateSelf() }
    override fun setColorFilter(filter: ColorFilter?) { paint.colorFilter = filter; invalidateSelf() }
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** A crisp 16-bit mosque landscape drawn from rectangular pixels; adaptive to the chosen palette. */
class PixelSkyDrawable(private val skyTop: Int, private val skyBottom: Int, private val accent: Int) : Drawable() {
    private val paint = Paint().apply { isAntiAlias = false }
    private var alpha = 255
    override fun draw(canvas: Canvas) {
        val b = bounds
        val w = b.width().toFloat(); val h = b.height().toFloat()
        if (w < 20 || h < 20) return
        val x0=b.left.toFloat(); val y0=b.top.toFloat()
        fun box(x: Float,y: Float,ww: Float,hh: Float,c: Int) {
            if (ww <= 0 || hh <= 0) return
            paint.color=c; paint.alpha=Color.alpha(c)*alpha/255
            canvas.drawRect(x0+x,y0+y,x0+x+ww,y0+y+hh,paint)
        }
        fun mix(a:Int,c:Int,n:Int,total:Int=10):Int = Color.rgb(
            (Color.red(a)*(total-n)+Color.red(c)*n)/total,
            (Color.green(a)*(total-n)+Color.green(c)*n)/total,
            (Color.blue(a)*(total-n)+Color.blue(c)*n)/total)
        val cell = (w / 52f).coerceIn(5f,12f)
        // Seven visibly stepped color bands rather than a smooth gradient.
        for (i in 0..6) box(0f, i*h/7f, w, h/7f+1, mix(skyTop,skyBottom,i,6))
        // Sparse 4-pixel stars; the centre remains clear for the page greeting.
        val stars = arrayOf(.08f to .16f,.18f to .31f,.83f to .14f,.92f to .29f,.70f to .08f,.34f to .15f)
        val starColor = mix(Color.WHITE, accent,2)
        for ((xf,yf) in stars) {
            val x=xf*w; val y=yf*h
            box(x-cell*.5f,y-cell*.5f,cell,cell,starColor)
            box(x-cell*1.5f,y+cell*.5f,cell,cell,starColor)
            box(x+cell*.5f,y+cell*.5f,cell,cell,starColor)
            box(x-cell*.5f,y-cell*1.5f,cell,cell,starColor)
        }
        val hills = mix(skyBottom,skyTop,6)
        for (i in 0..52) {
            val xx = i*w/52f
            val layer = if (i%10<5) .77f else .81f
            box(xx,layer*h,w/52f+1,h*(1-layer),hills)
        }
        // Mosque silhouette made from 8-bit stacked bricks, arched dome and minarets.
        val wall = mix(skyTop, Color.BLACK, 7)
        val lit = mix(accent, Color.WHITE, 3)
        val baseline=h*.96f
        box(w*.18f,h*.77f,w*.64f,h*.20f,wall)
        // Central dome: stair-stepped, no bezier curves.
        box(w*.37f,h*.68f,w*.26f,h*.12f,wall)
        box(w*.40f,h*.62f,w*.20f,h*.07f,wall)
        box(w*.44f,h*.58f,w*.12f,h*.05f,wall)
        box(w*.475f,h*.54f,w*.05f,h*.04f,wall)
        // Minarets left/right.
        for (x in listOf(.17f,.78f)) {
            box(w*x,h*.49f,w*.05f,h*.47f,wall)
            box(w*(x-.015f),h*.56f,w*.08f,h*.025f,lit)
            box(w*(x+.01f),h*.41f,w*.03f,h*.08f,wall)
            box(w*(x+.025f),h*.365f,cell,h*.05f,lit)
        }
        // Four illuminated window pixels and a central doorway.
        for (xf in listOf(.27f,.34f,.64f,.71f)) box(w*xf,h*.82f,cell*1.3f,cell*2.3f,lit)
        box(w*.47f,h*.85f,w*.06f,h*.11f,skyTop)
        box(0f,baseline,w,h-baseline,wall)
        for (i in 0..20) box(i*w/20f,baseline-cell*.5f,w/40f,cell*.5f,lit)
        // Stair-step gold trim across the bottom edge.
        box(0f,h-cell,w,cell,lit)
    }
    override fun setAlpha(alpha: Int) { this.alpha=alpha.coerceIn(0,255); invalidateSelf() }
    override fun setColorFilter(filter: ColorFilter?) { paint.colorFilter=filter; invalidateSelf() }
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}
