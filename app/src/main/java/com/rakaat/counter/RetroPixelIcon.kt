package com.rakaat.counter

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import kotlin.math.min

/** Colored, palette-aware 16-by-16 sprites: every symbol is a pixel block. */
class RetroPixelIcon(private val kind: Int, private val accent: Int) : Drawable() {
    private val paint=Paint().apply { isAntiAlias=false; isFilterBitmap=false }
    private val pixels: List<String> = SPRITES.getOrElse(kind) { SPRITES[0] }
    private var opacity=255
    override fun draw(canvas: Canvas) {
        val b=bounds
        val unit=min(b.width(),b.height())/16f
        if(unit<=0f)return
        val ox=b.left+(b.width()-unit*16)/2f
        val oy=b.top+(b.height()-unit*16)/2f
        val dark=Color.rgb(Color.red(accent)/4,Color.green(accent)/4,Color.blue(accent)/4)
        val bright=Color.rgb((Color.red(accent)+255)/2,(Color.green(accent)+255)/2,(Color.blue(accent)+255)/2)
        val colors=mapOf('0' to dark,'1' to accent,'2' to 0xFFE4C980.toInt(),'3' to bright,'4' to 0xFFF5FFF7.toInt())
        for(y in pixels.indices)for(x in pixels[y].indices){
            val c=colors[pixels[y][x]]?:continue
            paint.color=c;paint.alpha=Color.alpha(c)*opacity/255
            canvas.drawRect(ox+x*unit,oy+y*unit,ox+(x+1)*unit,oy+(y+1)*unit,paint)
        }
    }
    override fun getIntrinsicWidth()=64
    override fun getIntrinsicHeight()=64
    override fun setAlpha(alpha:Int){opacity=alpha.coerceIn(0,255);invalidateSelf()}
    override fun setColorFilter(filter:ColorFilter?){paint.colorFilter=filter;invalidateSelf()}
    @Deprecated("Deprecated in Java")override fun getOpacity()=PixelFormat.TRANSLUCENT
    companion object {
        const val HOME=0;const val COUNTER=1;const val TASBEEH=2;const val DUA=3
        const val QURAN=4;const val KHATMAH=5;const val CALENDAR=6;const val SETTINGS=7
        const val MENU=8;const val PALETTE=9
        private val SPRITES=listOf(
            listOf(
                "................",
                "................",
                ".......22.......",
                ".......22.......",
                ".......33.......",
                "......2332......",
                ".2...022220...2.",
                ".00..000000..00.",
                ".22.22222222.22.",
                ".22000000000022.",
                ".00011111111000.",
                ".00011111111000.",
                ".00011144111000.",
                ".00011144111000.",
                ".00000044000000.",
                "2222222222222222"
            ), // home
            listOf(
                "................",
                "................",
                "....22222222....",
                "...0000000000...",
                "..201111111102..",
                "...0122222210...",
                "...0112222110...",
                "...0112222110...",
                "...0111331110...",
                "...0111331110...",
                "...0112222110...",
                "...0111111110...",
                "...0111111110...",
                "...0000000000...",
                "....22222222....",
                ".....3.33.3....."
            ), // counter
            listOf(
                "................",
                "......20........",
                "....2001.20.....",
                "....01...01.....",
                "..20.......20...",
                "..01.......01...",
                "................",
                ".20........20...",
                ".01........01...",
                "..20.......20...",
                "..01.......01...",
                "....20.2020.....",
                "....01.2201.....",
                ".......22.......",
                ".......22.......",
                ".......22......."
            ), // tasbeeh
            listOf(
                "................",
                "................",
                "..000000000000..",
                "..222222222220..",
                "..000000000000..",
                "...0333333330...",
                "...0311111130...",
                "...0333333330...",
                "...0311111130...",
                "...0333333330...",
                "...0311111330...",
                "...0333333330...",
                "..000000000000..",
                "..022222222222..",
                "..000000000000..",
                "................"
            ), // dua
            listOf(
                "................",
                "................",
                "................",
                "................",
                "................",
                "..000002200000..",
                "..033332233330..",
                "..031112211130..",
                "..033332233330..",
                "..031112211130..",
                "..033332233330..",
                "..031112211130..",
                ".22333322333322.",
                ".22000022000022.",
                ".22222222222222.",
                "................"
            ), // quran
            listOf(
                "................",
                "................",
                "........222.....",
                "...0000022200...",
                "...0111122210...",
                "...0133322210...",
                "...0111122210...",
                "...0133322210...",
                "...0111122210...",
                "...0111122210...",
                "...0111120210...",
                "...0111121210...",
                "...0111111110...",
                "...0000000000...",
                "....222222222...",
                "................"
            ), // khatmah
            listOf(
                "................",
                "................",
                ".....0....0.....",
                "..002222222200..",
                "..033033330330..",
                "..033033330330..",
                "..022222222220..",
                "..022222222220..",
                "..033333333330..",
                "..033133133130..",
                "..033322233330..",
                "..033133133130..",
                "..033333333330..",
                "..000000000000..",
                "................",
                "................"
            ), // calendar
            listOf(
                "................",
                "................",
                "......2222......",
                ".....022220.....",
                "....11111111....",
                "...0111111110...",
                "..221100001122..",
                "..221103301122..",
                "..221103301122..",
                "..221100001122..",
                "...0111111110...",
                "....11111111....",
                ".....022220.....",
                "......2222......",
                "................",
                "................"
            ), // settings
            listOf(
                "................",
                "................",
                "................",
                "................",
                "..322222222222..",
                "..222222222222..",
                "................",
                "................",
                "..322222222222..",
                "..222222222222..",
                "................",
                "................",
                "..322222222222..",
                "..222222222222..",
                "................",
                "................"
            ), // menu
            listOf(
                "................",
                "................",
                "................",
                "...0000000000...",
                "...0333333330...",
                "...0311332230...",
                "...0311332230...",
                "...0333333330...",
                "...0333333330...",
                "...0334433000...",
                "...0334433000...",
                "...0333333330...",
                "...0000000000...",
                "................",
                "................",
                "................"
            ), // palette
        )
    }
}
