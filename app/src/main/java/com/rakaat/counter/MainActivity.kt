package com.rakaat.counter

import android.content.Context
import android.content.res.Configuration
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.color.MaterialColors
import android.view.KeyEvent
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.view.GravityCompat
import androidx.drawerlayout.widget.DrawerLayout
import androidx.fragment.app.Fragment
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.navigation.NavigationView

/** Implemented by pages that want to react to the volume buttons. */
interface VolumeKeyHandler {
    fun onVolumeKey()
}

class MainActivity : AppCompatActivity() {

    private lateinit var drawer: DrawerLayout
    private lateinit var toolbar: MaterialToolbar
    private lateinit var nav: NavigationView

    private var currentItem = R.id.nav_home

    override fun onCreate(savedInstanceState: Bundle?) {
        Themes.apply(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        drawer = findViewById(R.id.drawerLayout)
        toolbar = findViewById(R.id.toolbar)
        nav = findViewById(R.id.navView)

        // Newly inflated fragments are decorated once, not on every layout/draw event.
        supportFragmentManager.registerFragmentLifecycleCallbacks(
            object : androidx.fragment.app.FragmentManager.FragmentLifecycleCallbacks() {
                override fun onFragmentViewCreated(
                    fm: androidx.fragment.app.FragmentManager, fragment: Fragment,
                    view: View, savedInstanceState: Bundle?
                ) {
                    PixelUi.applyTo(view)
                }
            }, true
        )

        toolbar.setNavigationOnClickListener { drawer.openDrawer(GravityCompat.START) }
        toolbar.inflateMenu(R.menu.toolbar_menu)
        toolbar.setOnMenuItemClickListener { item ->
            if (item.itemId == R.id.action_theme) {
                toggleTheme()
                true
            } else if (item.itemId == R.id.action_tasbeeh_options) {
                showTasbeehOptions()
                true
            } else {
                false
            }
        }

        nav.setNavigationItemSelectedListener { item ->
            if (item.itemId == R.id.nav_hijri) {
                startActivity(android.content.Intent(this, HijriCalendarActivity::class.java))
                // The calendar is a separate screen: keep the drawer highlight on the page still shown here.
                nav.post { nav.setCheckedItem(if (currentItem == R.id.nav_sources) R.id.nav_settings else currentItem) }
            } else navigateTo(item.itemId)
            drawer.closeDrawer(GravityCompat.START)
            true
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    drawer.isDrawerOpen(GravityCompat.START) ->
                        drawer.closeDrawer(GravityCompat.START)
                    currentItem != R.id.nav_home -> navigateTo(R.id.nav_home)
                    else -> {
                        isEnabled = false
                        onBackPressedDispatcher.onBackPressed()
                    }
                }
            }
        })

        if (savedInstanceState == null) {
            navigateTo(R.id.nav_home)
        } else {
            // The fragment is restored automatically; only restore the title and menu state.
            currentItem = savedInstanceState.getInt(KEY_ITEM, R.id.nav_home)
            nav.setCheckedItem(currentItem)
            toolbar.setTitle(titleOf(currentItem))
            updateToolbarActions()
        }
    }

    override fun onResume() { super.onResume(); Adhan.schedule(this); PrayerNotification.refresh(this) }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_ITEM, currentItem)
    }

    fun navigateTo(itemId: Int) {
        val alreadyShown = supportFragmentManager.findFragmentById(R.id.container) != null
        if (itemId == currentItem && alreadyShown) return

        currentItem = itemId
        val fragment: Fragment = when (itemId) {
            R.id.nav_counter -> CounterFragment()
            R.id.nav_tasbeeh -> TasbeehFragment()
            R.id.nav_duas -> DuasFragment()
            R.id.nav_quran -> QuranFragment()
            R.id.nav_khatmah -> KhatmahFragment()
            R.id.nav_sources -> SourcesFragment()
            R.id.nav_settings -> SettingsFragment()
            else -> HomeFragment()
        }
        supportFragmentManager.beginTransaction()
            .replace(R.id.container, fragment)
            .commit()

        nav.setCheckedItem(if (itemId == R.id.nav_sources) R.id.nav_settings else itemId)
        toolbar.setTitle(titleOf(itemId))
        updateToolbarActions()
    }

    /** The tasbeeh options button lives in the toolbar and only shows on the tasbeeh page. */
    private fun updateToolbarActions() {
        toolbar.menu.findItem(R.id.action_tasbeeh_options)?.isVisible = currentItem == R.id.nav_tasbeeh
    }

    private fun showTasbeehOptions() {
        val anchor = toolbar.findViewById<View>(R.id.action_tasbeeh_options) ?: toolbar
        android.widget.PopupMenu(this, anchor).apply {
            menu.add(0, 1, 0, R.string.tasbeeh_night_button)
            setOnMenuItemClickListener {
                startActivity(android.content.Intent(this@MainActivity, TasbeehNightActivity::class.java))
                true
            }
            show()
        }
    }

    private fun titleOf(itemId: Int): Int = when (itemId) {
        R.id.nav_counter -> R.string.nav_counter
        R.id.nav_tasbeeh -> R.string.nav_tasbeeh
        R.id.nav_duas -> R.string.nav_duas
        R.id.nav_quran -> R.string.nav_quran
        R.id.nav_khatmah -> R.string.nav_khatmah
        R.id.nav_sources -> R.string.nav_sources
        R.id.nav_settings -> R.string.nav_settings
        else -> R.string.nav_home
    }

    /** Bottom sheet with one coloured circle per theme. The choice is saved and the screen recreated. */
    fun openThemeSheet() = showThemeSheet()

    private fun showThemeSheet() {
        val dialog = BottomSheetDialog(this)
        val dp = resources.displayMetrics.density
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding((24 * dp).toInt(), (24 * dp).toInt(), (24 * dp).toInt(), (32 * dp).toInt())
        }
        root.addView(TextView(this).apply {
            setText(R.string.choose_theme)
            textSize = 20f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurface))
        })
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            gravity = Gravity.CENTER
            setPadding(0, (20 * dp).toInt(), 0, 0)
        }
        val selected = Themes.index(this)
        Themes.all.forEachIndexed { i, opt ->
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                layoutParams = lp
                setOnClickListener {
                    dialog.dismiss()
                    if (i != Themes.index(this@MainActivity)) {
                        Themes.save(this@MainActivity, i)
                        recreate()
                    }
                }
            }
            val circle = View(this).apply {
                val size = (48 * dp).toInt()
                layoutParams = LinearLayout.LayoutParams(size, size)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    if (opt.glass) {
                        // A glass-like swatch: light top-left fading to emerald, with a soft white rim.
                        orientation = GradientDrawable.Orientation.TL_BR
                        colors = intArrayOf(0xFFEAF6EF.toInt(), 0xFF8FD1B5.toInt(), 0xFF2E8B6B.toInt())
                        setStroke((2 * dp).toInt(), 0x99FFFFFF.toInt())
                    } else {
                        setColor(opt.swatch)
                    }
                    if (i == selected) {
                        setStroke((4 * dp).toInt(),
                            MaterialColors.getColor(this@MainActivity, com.google.android.material.R.attr.colorOnSurface, 0))
                    }
                }
            }
            val label = TextView(this).apply {
                setText(opt.nameRes)
                textSize = 13f
                gravity = Gravity.CENTER
                setPadding(0, (8 * dp).toInt(), 0, 0)
                setTextColor(MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurfaceVariant))
            }
            item.addView(circle)
            item.addView(label)
            row.addView(item)
        }
        root.addView(row)
        dialog.setContentView(root)
        dialog.show()
    }

    private fun toggleTheme() {
        val isNight = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val newMode = if (isNight) AppCompatDelegate.MODE_NIGHT_NO else AppCompatDelegate.MODE_NIGHT_YES
        getSharedPreferences("settings", Context.MODE_PRIVATE)
            .edit().putInt("night_mode", newMode).putBoolean("oled_mode", false).apply()
        AppCompatDelegate.setDefaultNightMode(newMode) // recreates the activity
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            val fragment = supportFragmentManager.findFragmentById(R.id.container)
            if (fragment is VolumeKeyHandler) {
                if (event?.repeatCount == 0) fragment.onVolumeKey()
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    companion object {
        private const val KEY_ITEM = "current_item"
    }
}
