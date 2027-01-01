package com.rakaat.counter

import android.os.Bundle
import android.graphics.Color
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Gravity
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

/** Black, low-brightness touch surface. With display truly off Android does not forward touches. */
class TasbeehNightActivity : AppCompatActivity() {
    private lateinit var countView: TextView
    private lateinit var phraseView: TextView
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        TasbeehState.load(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.attributes = window.attributes.apply { screenBrightness = 0.01f }
        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.BLACK)
            setOnClickListener { increment() }
        }
        phraseView = TextView(this).apply {
            textSize = 25f
            setTextColor(0xFF77E0AA.toInt())
            gravity = Gravity.CENTER
            setPadding(24, 16, 24, 16)
        }
        countView = TextView(this).apply {
            textSize = 70f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }
        root.addView(phraseView)
        root.addView(countView)
        root.addView(TextView(this).apply {
            text = "اضغط بأي مكان للتسبيح • زر الرجوع للخروج • الشاشة تبقى مضاءة بسطوع منخفض"
            gravity = Gravity.CENTER
            textSize = 12f
            setTextColor(Color.GRAY)
            setPadding(40, 35, 40, 0)
        })
        setContentView(root)
        drawCount()
    }
    private fun increment() {
        val s = TasbeehState
        var strength = 30L
        if (!s.zahraMode) s.openCount++
        else if (!s.zahraDone) {
            s.stepCount++
            val limit = intArrayOf(34, 33, 33)[s.stepIndex]
            if (s.stepCount >= limit) {
                if (s.stepIndex == 2) { s.zahraDone = true; strength = 600L }
                else { s.stepIndex++; s.stepCount = 0; strength = 300L }
            }
        }
        TasbeehState.save(this)
        if (HapticSettings.enabled(this, "tasbeeh")) vibrateMs(strength)
        drawCount()
    }
    private fun drawCount() {
        val s = TasbeehState
        phraseView.text = if (!s.zahraMode) "تسبيح حر" else if (s.zahraDone) "اكتمل تسبيح الزهراء (ع)" else arrayOf("الله أكبر", "الحمد لله", "سبحان الله")[s.stepIndex]
        countView.text = if (!s.zahraMode) s.openCount.toString() else if (s.zahraDone) "١٠٠" else s.stepCount.toString()
    }
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            if (event?.repeatCount == 0) increment()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }
}
