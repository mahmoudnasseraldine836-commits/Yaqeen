package com.rakaat.counter

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.google.android.material.color.MaterialColors
import com.google.android.material.navigation.NavigationView
import com.google.android.material.textfield.TextInputLayout
import java.util.Collections
import java.util.WeakHashMap

/**
 * 16-bit Retro interface skin. Purely visual and opt-in.
 *
 * There is deliberately NO global layout listener. In particular we never
 * modify a view from inside its draw or layout cycle: decoration happens once
 * after a page/fragment has inflated. Quran/dua text is never altered.
 */
object PixelUi {
    private const val TAG = "YaqeenRetro"
    private const val GUARD = "retro_launch_pending"
    private val decorated = Collections.newSetFromMap(WeakHashMap<View, Boolean>())
    private var cachedPixelFont: Typeface? = null

    /** UI-only font: never apply to Quran, dua, or ziyarat reading content. */
    private fun pixelFont(context: Context): Typeface? {
        cachedPixelFont?.let { return it }
        return try {
            ResourcesCompat.getFont(context, R.font.arabic_pixel_2)?.also { cachedPixelFont = it }
        } catch (e: Exception) {
            Log.w(TAG, "Pixel font unavailable; retaining default font", e)
            null
        }
    }

    private fun applyUiFont(view: TextView, readingScreen: Boolean) {
        if (readingScreen || isInsideReligiousContent(view)) return
        // The sacred phrase being counted should remain easy to read and well shaped.
        if (view.id == R.id.tvPhrase || view.id == R.id.tvBismillah ||
            view.id == R.id.tvDuaName) return
        pixelFont(view.context)?.let { font ->
            view.typeface = font
            view.includeFontPadding = true
            // Avoid synthetic bold: bitmap-like Arabic fonts clip if artificially emboldened.
        }
    }

    fun isEnabled(ctx: Context): Boolean =
        ctx.getSharedPreferences("settings", Context.MODE_PRIVATE).getBoolean("pixel_mode", false)

    fun setEnabled(ctx: Context, enabled: Boolean) {
        ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)
            .edit().putBoolean("pixel_mode", enabled).putBoolean(GUARD, enabled).commit()
    }

    /** An interrupted first Retro launch reverts to original UI on the next process start. */
    fun armLaunchGuard(ctx: Context) {
        val prefs = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)
        if (prefs.getBoolean(GUARD, false) && prefs.getBoolean("pixel_mode", false)) {
            Log.w(TAG, "Unfinished Retro launch; restoring original appearance")
            prefs.edit().putBoolean("pixel_mode", false).putBoolean(GUARD, false).commit()
        } else if (prefs.getBoolean("pixel_mode", false)) {
            prefs.edit().putBoolean(GUARD, true).commit()
        }
    }

    fun clearLaunchGuardAfterFirstDraw(ctx: Context) {
        if (!isEnabled(ctx)) return
        val app = ctx.applicationContext
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            if (isEnabled(app)) app.getSharedPreferences("settings", Context.MODE_PRIVATE)
                .edit().putBoolean(GUARD, false).apply()
        }, 3000L)
    }

    /** One-time rescue for users upgrading directly from the crash-prone pixel build. */
    fun migrateFromUnsafeVersion(ctx: Context) {
        val prefs = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("pixel_safe_v2_migrated", false)) {
            prefs.edit().putBoolean("pixel_mode", false)
                .putBoolean("pixel_safe_v2_migrated", true).commit()
        }
    }

    private fun getColor(v: View, attr: Int, fallback: Int): Int = MaterialColors.getColor(v, attr, fallback)
    private fun accent(v: View): Int = getColor(v, com.google.android.material.R.attr.colorPrimary, 0xFF23835E.toInt())
    private fun surface(v: View): Int = getColor(v, com.google.android.material.R.attr.colorSurface, Color.BLACK)
    private fun outline(v: View): Int = getColor(v, com.google.android.material.R.attr.colorOutline, 0xFF5F715F.toInt())
    private fun densityPx(v: View, dp: Int): Int = (v.resources.displayMetrics.density * dp).toInt().coerceAtLeast(1)

    fun frame(view: View, filled: Boolean, active: Boolean = false): PixelFrameDrawable = PixelFrameDrawable(
        if (active) getColor(view, com.google.android.material.R.attr.colorOnPrimary, Color.WHITE) else accent(view),
        if (active) accent(view) else surface(view), outline(view), !filled
    )

    /** Post after Activity.setContentView(), without observers or repeated mutation. */
    fun apply(activity: Activity) {
        if (!isEnabled(activity)) return
        val content = activity.findViewById<View>(android.R.id.content) ?: return
        content.post {
            if (!activity.isFinishing && !activity.isDestroyed && isEnabled(activity)) {
                try { decorateTree(content, activity is QuranReaderActivity || activity is DuaActivity) }
                catch (t: Throwable) { Log.e(TAG, "Activity chrome skipped", t) }
            }
        }
    }

    /** Explicit entry point for newly created fragment views and dynamic screens. */
    fun applyTo(view: View) {
        if (!isEnabled(view.context)) return
        view.post {
            if (view.isAttachedToWindow && isEnabled(view.context)) {
                try { decorateTree(view, hasReligiousContent(view)) }
                catch (t: Throwable) { Log.e(TAG, "Fragment chrome skipped", t) }
            }
        }
    }

    private fun hasReligiousContent(view: View): Boolean =
        view.id == R.id.rvAyat || view.id == R.id.duaList || view.id == R.id.surahList ||
            view.findViewById<View>(R.id.rvAyat) != null ||
            view.findViewById<View>(R.id.duaList) != null ||
            view.findViewById<View>(R.id.surahList) != null

    private fun isInsideReligiousContent(view: View): Boolean {
        var current: View? = view
        while (current != null) {
            if (current.id == R.id.rvAyat || current.id == R.id.duaList || current.id == R.id.surahList) return true
            current = current.parent as? View
        }
        return false
    }

    /** Pixel-cut overlay draws only on the edges. It never replaces a Material ripple or intercepts taps. */
    private fun borderOverlay(view: View, color: Int) {
        val edge = PixelFrameDrawable(color, Color.TRANSPARENT, outline(view), borderOnly = true)
        edge.setBounds(0, 0, view.width, view.height)
        view.overlay.add(edge)
        view.addOnLayoutChangeListener { _, l, t, r, b, _, _, _, _ ->
            edge.setBounds(0, 0, r - l, b - t)
        }
    }

    private fun decorateTree(root: View, readingScreen: Boolean) {
        fun visit(view: View) {
            // Do not even traverse the scripture RecyclerView; its rows and fonts are sacred content.
            if (view.id == R.id.rvAyat) return
            // Views that draw their own pixel frame (e.g. calendar cells) opt out of generic decoration.
            if (view.getTag(R.id.pixel_skip_decoration) == true) return
            if (decorated.add(view)) {
                try { decorateOne(view, readingScreen) }
                catch (t: Throwable) { Log.w(TAG, "Skipped ${view.javaClass.simpleName}", t) }
            }
            if (view is ViewGroup && view !is RecyclerView) {
                val children = (0 until view.childCount).mapNotNull { view.getChildAt(it) }
                children.forEach(::visit)
            }
        }
        visit(root)
    }

    private fun decorateOne(v: View, readingScreen: Boolean) {
        val primary = accent(v)
        val borderWidth = densityPx(v, 2)
        when (v) {
            is NavigationView -> {
                val sections = intArrayOf(R.id.nav_home, R.id.nav_counter, R.id.nav_tasbeeh,
                    R.id.nav_duas, R.id.nav_quran, R.id.nav_khatmah, R.id.nav_hijri, R.id.nav_settings)
                // Multi-shade 16-bit sprites; preserve gold highlights instead of tinting them flat.
                sections.indices.forEach { i ->
                    v.menu.findItem(sections[i])?.icon = RetroPixelIcon(i, primary)
                }
                v.setItemIconTintList(null)
                v.setItemIconSize(densityPx(v, 27))
                v.setItemTextAppearance(R.style.TextAppearance_Yaqeen_RetroMenu)
                v.setItemBackground(v.context.getDrawable(R.drawable.bg_retro_nav_item))
                v.setBackgroundColor(surface(v))
            }
            is MaterialToolbar -> {
                // Retain the Material toolbar's original surface, avoiding thick framing.
                v.setBackgroundColor(surface(v))
                v.setTitleTextColor(getColor(v, com.google.android.material.R.attr.colorOnSurface, Color.WHITE))
                v.setTitleTextAppearance(v.context, R.style.TextAppearance_Yaqeen_RetroTitle)
                v.elevation = 0f
                v.navigationIcon = RetroPixelIcon(RetroPixelIcon.MENU, primary)
                v.menu.findItem(R.id.action_theme)?.icon = RetroPixelIcon(RetroPixelIcon.PALETTE, primary)
            }
            is MaterialCardView -> {
                // MaterialCardView manages its own ripple; do not replace its background/foreground.
                v.radius = densityPx(v, 14).toFloat()
                v.cardElevation = 0f
                v.strokeWidth = densityPx(v, 1)
                v.strokeColor = outline(v)
                // A layered dark/light surface is provided by the existing selected Yaqeen theme.
            }
            is MaterialButton -> {
                // MaterialButton controls its own background; altering it breaks its ripple.
                v.cornerRadius = densityPx(v, 12)
                v.strokeWidth = densityPx(v, 1)
                v.setStrokeColor(ColorStateList.valueOf(outline(v)))
                applyUiFont(v, readingScreen)
                v.setMinimumHeight(densityPx(v, 48))
            }
            is Chip -> {
                v.chipCornerRadius = densityPx(v, 10).toFloat()
                v.chipStrokeWidth = densityPx(v, 1).toFloat()
                v.chipStrokeColor = ColorStateList.valueOf(outline(v))
                applyUiFont(v, readingScreen)
            }
            is TextInputLayout -> {
                if (v.boxBackgroundMode != TextInputLayout.BOX_BACKGROUND_NONE) {
                    val r = densityPx(v, 12).toFloat()
                    v.setBoxCornerRadii(r, r, r, r)
                }
            }
            is RecyclerView -> {
                // Decorate list chrome, NOT Quran verses or dua reader paragraphs.
                if (v.id == R.id.duaList || v.id == R.id.surahList) {
                    v.addItemDecoration(RetroListBorders(outline(v), densityPx(v, 1), densityPx(v, 7)))
                }
            }
            is ImageView -> {
                // The 16-bit skyline includes the mosque; do not draw a duplicate over it.
                if (v.id == R.id.homeMosqueImage) {
                    v.visibility = View.INVISIBLE
                } else {
                    val kind = when (v.id) {
                        R.id.tileCounterIcon -> RetroPixelIcon.COUNTER
                        R.id.tileTasbeehIcon -> RetroPixelIcon.TASBEEH
                        R.id.tileDuasIcon, R.id.duaListIcon -> RetroPixelIcon.DUA
                        R.id.tileQuranIcon -> RetroPixelIcon.QURAN
                        else -> null
                    }
                    if (kind != null) {
                        v.imageTintList = null
                        v.setImageDrawable(RetroPixelIcon(kind, primary))
                    }
                }
            }
            is FrameLayout -> {
                if (v.id == R.id.homePixelHeader) {
                    val top = getColor(v, R.attr.headerTop, primary)
                    val bottom = getColor(v, R.attr.headerBottom, primary)
                    v.background = PixelSkyDrawable(top, bottom, primary)
                    v.clipToOutline = false
                    // A retro HUD emblem only; does not overlap the text of the greeting/date.
                    if (v.findViewWithTag<View>("yaqeen_retro_badge") == null) {
                        val badge = TextView(v.context).apply {
                            tag = "yaqeen_retro_badge"
                            text = "✦ YAQEEN · 16 BIT ✦"
                            textSize = 9f
                            typeface = Typeface.MONOSPACE
                            setTextColor(Color.WHITE)
                            setPadding(densityPx(this, 8), densityPx(this, 4), densityPx(this, 8), densityPx(this, 4))
                            background = PixelFrameDrawable(0xFFE2C97C.toInt(), 0xFF163E31.toInt(), 0xFF08251D.toInt())
                        }
                        v.addView(badge, FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                            android.view.Gravity.TOP or android.view.Gravity.START
                        ).apply { setMargins(densityPx(v, 12), densityPx(v, 10), 0, 0) })
                    }
                }
            }
            is ScrollView -> {
                // Very faint 8-bit floor texture for UI pages only, never a Quran/dua reading page.
                // Keep the user's existing background; large grid textures were too busy.
            }
            is TextView -> {
                // Never modify Quran, dua, ziyara or other religious text spans/typefaces.
                applyUiFont(v, readingScreen)
                // Prevent clipping of Arabic heading glyphs (without changing their text).
                v.includeFontPadding = true
            }
        }
    }
}
