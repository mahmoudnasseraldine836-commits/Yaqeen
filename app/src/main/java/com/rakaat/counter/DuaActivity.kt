package com.rakaat.counter

import android.content.Context
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.color.MaterialColors

/** Reads one dua. Text size can be changed with the A- / A+ buttons and is remembered. */
class DuaActivity : AppCompatActivity() {

    private val duaViews = ArrayList<TextView>()
    private var textSize = 24

    override fun onCreate(savedInstanceState: Bundle?) {
        Themes.apply(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_dua)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val prefs = getSharedPreferences("settings", Context.MODE_PRIVATE)
        textSize = prefs.getInt("dua_text_size", 24).coerceIn(MIN_SIZE, MAX_SIZE)

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }

        val dua = Duas.load(this, intent.getStringExtra(EXTRA_ID) ?: "")
        if (dua == null) {
            Toast.makeText(this, R.string.dua_load_failed, Toast.LENGTH_LONG).show()
            finish()
            return
        }
        findViewById<TextView>(R.id.tvDuaName).text = dua.title

        val dp = resources.displayMetrics.density
        val container = findViewById<LinearLayout>(R.id.duaContainer)
        val noteColor = MaterialColors.getColor(container, com.google.android.material.R.attr.colorOnSurfaceVariant)
        val textColor = MaterialColors.getColor(container, com.google.android.material.R.attr.colorOnSurface)

        for (p in dua.paragraphs) {
            val tv = TextView(this).apply {
                text = p.text
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                textDirection = View.TEXT_DIRECTION_RTL
                gravity = Gravity.START
                setLineSpacing((6 * dp).toFloat(), 1.65f)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (24 * dp).toInt() }
                if (p.isNote) {
                    setTextColor(noteColor)
                    textSize = 15f
                } else {
                    setTextColor(textColor)
                    duaViews.add(this)
                }
            }
            container.addView(tv)
        }
        applySize()

        findViewById<View>(R.id.btnSizeUp).setOnClickListener {
            textSize = (textSize + 2).coerceAtMost(MAX_SIZE)
            prefs.edit().putInt("dua_text_size", textSize).apply()
            applySize()
        }
        findViewById<View>(R.id.btnSizeDown).setOnClickListener {
            textSize = (textSize - 2).coerceAtLeast(MIN_SIZE)
            prefs.edit().putInt("dua_text_size", textSize).apply()
            applySize()
        }
    }

    private fun applySize() {
        duaViews.forEach { it.textSize = textSize.toFloat() }
    }

    companion object {
        const val EXTRA_ID = "dua_id"
        private const val MIN_SIZE = 16
        private const val MAX_SIZE = 44
    }
}
