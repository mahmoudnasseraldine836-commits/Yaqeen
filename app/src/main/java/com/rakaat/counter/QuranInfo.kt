package com.rakaat.counter

import android.content.Context
import android.graphics.Typeface
import android.text.method.LinkMovementMethod
import android.text.util.Linkify
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.color.MaterialColors

/** The "معلومات المصحف والمصدر" sheet opened from the (i) button in the reader. */
object QuranInfo {

    fun show(ctx: Context) {
        val dp = ctx.resources.displayMetrics.density
        fun px(v: Int) = (v * dp).toInt()
        val onSurface = MaterialColors.getColor(ctx, com.google.android.material.R.attr.colorOnSurface, 0)
        val variant = MaterialColors.getColor(ctx, com.google.android.material.R.attr.colorOnSurfaceVariant, 0)
        val primary = MaterialColors.getColor(ctx, androidx.appcompat.R.attr.colorPrimary, 0)

        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(px(24), px(24), px(24), px(16))
        }
        fun title(t: String) = box.addView(TextView(ctx).apply {
            text = t; textSize = 20f; setTypeface(typeface, Typeface.BOLD); setTextColor(onSurface)
        })
        fun label(t: String) = box.addView(TextView(ctx).apply {
            text = t; textSize = 13f; setTextColor(primary); setTypeface(typeface, Typeface.BOLD)
            setPadding(0, px(14), 0, px(2))
        })
        fun body(t: String, link: Boolean = false, mono: Boolean = false, size: Float = 15f) =
            box.addView(TextView(ctx).apply {
                text = t; textSize = size; setTextColor(if (mono) variant else onSurface)
                if (mono) { typeface = Typeface.MONOSPACE; layoutDirection = View.LAYOUT_DIRECTION_LTR; textDirection = View.TEXT_DIRECTION_LTR }
                if (link) { autoLinkMask = Linkify.WEB_URLS; movementMethod = LinkMovementMethod.getInstance(); setLinkTextColor(primary) }
                setLineSpacing(0f, 1.15f)
            })

        title(ctx.getString(R.string.quran_info_title))
        label(ctx.getString(R.string.qi_source)); body("Tanzil Project")
        label(ctx.getString(R.string.qi_version)); body("Uthmani Quran Text (Version 1.1)")
        label(ctx.getString(R.string.qi_type)); body(ctx.getString(R.string.qi_type_value))
        label(ctx.getString(R.string.qi_about)); body(ctx.getString(R.string.qi_about_value))
        label(ctx.getString(R.string.qi_site)); body("https://tanzil.net/", link = true)
        label(ctx.getString(R.string.qi_license)); body("Creative Commons Attribution 3.0")
        label(ctx.getString(R.string.qi_notice)); body(readAsset(ctx, "quran/TANZIL-NOTICE.txt"), mono = true, size = 11f)
        val dataCopy = try { Quran.meta(ctx, "data_copyright") } catch (e: Exception) { null }
        label(ctx.getString(R.string.qi_data))
        body(ctx.getString(R.string.qi_data_value, dataCopy ?: "(C) 2008-2009 Tanzil.info"), size = 13f)

        box.addView(MaterialButton(ctx).apply {
            text = ctx.getString(R.string.close)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(18) }
        }.also { b -> b.tag = "close" })

        val dialog = BottomSheetDialog(ctx)
        (box.findViewWithTag<View>("close")).setOnClickListener { dialog.dismiss() }
        dialog.setContentView(ScrollView(ctx).apply { addView(box) })
        dialog.show()
    }

    private fun readAsset(ctx: Context, path: String): String =
        try { ctx.assets.open(path).bufferedReader(Charsets.UTF_8).use { it.readText() } } catch (e: Exception) { "" }
}
