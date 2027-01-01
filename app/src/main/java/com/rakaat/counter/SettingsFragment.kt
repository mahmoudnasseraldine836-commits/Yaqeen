package com.rakaat.counter

import android.Manifest
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatDelegate
import androidx.fragment.app.Fragment
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.slider.Slider

/** "الإعدادات": every row here is wired to a real feature. Sections: appearance, Quran reading, about. */
class SettingsFragment : Fragment(R.layout.fragment_sources) {

    private lateinit var box: LinearLayout

    private val exportLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@registerForActivityResult
        val ctx = requireContext().applicationContext
        Thread {
            val ok = try {
                ctx.contentResolver.openOutputStream(uri, "wt")!!.use { Backup.export(ctx, it) }
                true
            } catch (e: Exception) { false }
            activity?.runOnUiThread {
                if (isAdded) Toast.makeText(ctx, if (ok) R.string.bk_exported else R.string.bk_export_failed, Toast.LENGTH_LONG).show()
            }
        }.start()
    }

    private val restoreLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        val ctx = requireContext().applicationContext
        Thread {
            val err = try {
                ctx.contentResolver.openInputStream(uri)!!.use { Backup.restore(ctx, it) }
            } catch (e: Exception) { ctx.getString(R.string.bk_err_read) }
            activity?.runOnUiThread {
                if (!isAdded) return@runOnUiThread
                if (err != null) {
                    MaterialAlertDialogBuilder(requireContext()).setMessage(err).setPositiveButton(R.string.ok, null).show()
                } else {
                    Toast.makeText(ctx, R.string.bk_restored, Toast.LENGTH_LONG).show()
                    // Start over so every screen reads the restored data.
                    startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
                }
            }
        }.start()
    }

    private val permLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) Toast.makeText(requireContext(), R.string.rem_perm_denied, Toast.LENGTH_LONG).show()
        else { PrayerNotification.refresh(requireContext()); Adhan.schedule(requireContext()) }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        box = view.findViewById(R.id.sourcesContainer)
        build()
    }

    private fun build() {
        box.removeAllViews()
        val ctx = requireContext()

        // ---- Appearance
        header(R.string.set_appearance)
        row(R.string.set_theme_color, getString(R.string.set_theme_color_sub)) {
            (activity as? MainActivity)?.openThemeSheet()
        }
        row(R.string.set_night_mode, nightLabel(ctx)) { pickNightMode() }
        switchRow(R.string.set_pixel_mode, PixelUi.isEnabled(ctx)) {
            PixelUi.setEnabled(ctx, it)
            requireActivity().recreate()
        }
        box.addView(TextView(ctx).apply {
            setText(R.string.set_pixel_explainer)
            textSize = 12f
            setTextColor(MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurfaceVariant))
            setPadding(dp(8), dp(2), dp(8), dp(12))
        })

        // ---- Religious preferences
        header(R.string.set_religious)
        row(R.string.set_marja, MarjaSettings.label(ctx)) {
            val choices = MarjaSettings.labels(ctx)
            MaterialAlertDialogBuilder(ctx)
                .setTitle(R.string.set_marja)
                .setSingleChoiceItems(choices, MarjaSettings.index(ctx)) { dialog, which ->
                    MarjaSettings.set(ctx, which)
                    PrayerWidgetProvider.refreshAll(ctx)
                    HijriCalendar.refresh(ctx) { PrayerWidgetProvider.refreshAll(ctx) }
                    dialog.dismiss()
                    build()
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }

        // ---- Quran reading
        header(R.string.set_reading)
        var faceSummary: TextView? = null
        faceSummary = row(R.string.set_font_face, QuranFont.label(ctx)) { pickFace { faceSummary?.text = QuranFont.label(ctx) } }
        sliderRow(
            R.string.set_font_size, AppSettings.FONT_MIN.toFloat(), AppSettings.FONT_MAX.toFloat(), 2f,
            AppSettings.fontSize(ctx).toFloat()
        ) { AppSettings.setFontSize(ctx, it.toInt()) }
        sliderRow(
            R.string.set_line_spacing, AppSettings.SPACING_MIN, AppSettings.SPACING_MAX, 0.1f,
            AppSettings.lineSpacing(ctx)
        ) { AppSettings.setLineSpacing(ctx, it) }
        sliderRow(
            R.string.set_word_spacing, 1.0f, 1.8f, 0.1f,
            AppSettings.wordSpacing(ctx)
        ) { AppSettings.setWordSpacing(ctx, it) }
        switchRow(R.string.set_ayah_numbers, AppSettings.showAyahNumbers(ctx)) {
            AppSettings.setShowAyahNumbers(ctx, it)
        }
        row(R.string.set_reset_reading, getString(R.string.set_reset_reading_sub)) {
            MaterialAlertDialogBuilder(ctx)
                .setMessage(R.string.set_reset_reading_confirm)
                .setPositiveButton(R.string.set_reset) { _, _ -> AppSettings.resetReading(ctx); build() }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }

        // ---- Audio
        header(R.string.set_audio)
        var reciterSummary: TextView? = null
        reciterSummary = row(R.string.set_reciter, Reciters.current(ctx).label) {
            Reciters.pick(ctx) { reciterSummary?.text = Reciters.current(ctx).label }
        }
        row(R.string.set_manage_reciters, getString(R.string.set_manage_reciters_sub)) {
            startActivity(Intent(ctx, ReciterManageActivity::class.java))
        }
        switchRow(R.string.set_continuous, AppSettings.continuous(ctx)) { AppSettings.setContinuous(ctx, it) }
        switchRow(R.string.set_repeat, AppSettings.repeat(ctx)) { AppSettings.setRepeat(ctx, it) }

        // ---- Tasbeeh extras: optional, reachable from settings without occupying the counter screen.
        row(R.string.tasbeeh_night_button, getString(R.string.tasbeeh_night_explain)) {
            startActivity(Intent(ctx, TasbeehNightActivity::class.java))
        }

        // ---- Independent tactile feedback controls
        header(R.string.set_vibration_header)
        switchRow(R.string.set_vibrate_tasbeeh, HapticSettings.enabled(ctx, "tasbeeh")) {
            HapticSettings.set(ctx, "tasbeeh", it)
        }
        switchRow(R.string.set_vibrate_counter, HapticSettings.enabled(ctx, "counter")) {
            HapticSettings.set(ctx, "counter", it)
        }
        switchRow(R.string.set_vibrate_adhan, HapticSettings.enabled(ctx, "adhan")) {
            HapticSettings.set(ctx, "adhan", it)
        }

        // ---- Reminders (each one is a real alarm; see Reminder.kt)
        header(R.string.set_reminders)
        Reminder.Kind.values().forEach { reminderRow(it) }

        // ---- Prayer-time alert
        header(R.string.set_adhan)
        row(R.string.set_adhan, getString(R.string.set_adhan_sub)) {
            if(Build.VERSION.SDK_INT>=31) {
                val am=ctx.getSystemService(Context.ALARM_SERVICE) as android.app.AlarmManager
                if(!am.canScheduleExactAlarms()) startActivity(Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,android.net.Uri.parse("package:${ctx.packageName}")))
                else Toast.makeText(ctx,"التنبيهات الدقيقة مفعّلة",Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(ctx,"التنبيهات الدقيقة مفعّلة",Toast.LENGTH_SHORT).show()
            }
        }
        box.addView(MaterialSwitch(ctx).apply { text="إشعار دائم لمواقيت الصلاة"; isChecked=PrayerNotification.enabled(ctx); setOnCheckedChangeListener { _,on ->
            if(on && !Reminder.canNotify(ctx) && Build.VERSION.SDK_INT>=33) permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            PrayerNotification.setEnabled(ctx,on)
        } })
        Adhan.PRAYERS.forEach { idx ->
            val sw = MaterialSwitch(ctx).apply {
                setText(PrayerSchedule.NAME_RES[idx])
                textSize = 16f
                isChecked = Adhan.enabled(ctx, idx)
                minimumHeight = dp(56)
                setPadding(dp(4), 0, dp(4), 0)
                setOnCheckedChangeListener { _, on ->
                    if (on && !Reminder.canNotify(ctx) && Build.VERSION.SDK_INT >= 33) {
                        permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                    Adhan.setEnabled(ctx, idx, on)
                    if(on && Build.VERSION.SDK_INT>=31) { val am=ctx.getSystemService(Context.ALARM_SERVICE) as android.app.AlarmManager; if(!am.canScheduleExactAlarms()) startActivity(Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,android.net.Uri.parse("package:${ctx.packageName}"))) }
                }
            }
            box.addView(sw)
        }

        // ---- Privacy and backup
        header(R.string.set_privacy)
        row(R.string.bk_export, getString(R.string.bk_export_sub)) {
            val stamp = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(java.util.Date())
            exportLauncher.launch("yaqeen-backup-$stamp.json")
        }
        row(R.string.bk_restore, getString(R.string.bk_restore_sub)) {
            MaterialAlertDialogBuilder(ctx)
                .setMessage(R.string.bk_restore_confirm)
                .setPositiveButton(R.string.bk_choose_file) { _, _ -> restoreLauncher.launch(arrayOf("*/*")) }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }
        row(R.string.bk_delete, getString(R.string.bk_delete_sub)) {
            MaterialAlertDialogBuilder(ctx)
                .setMessage(R.string.bk_delete_confirm)
                .setPositiveButton(R.string.bk_delete_do) { _, _ ->
                    Thread {
                        try { Backup.deleteUserData(ctx.applicationContext) } catch (_: Exception) {}
                        activity?.runOnUiThread {
                            if (isAdded) Toast.makeText(ctx, R.string.bk_deleted, Toast.LENGTH_LONG).show()
                        }
                    }.start()
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }
        row(R.string.set_privacy_note, getString(R.string.set_privacy_note_sub)) {}

        // ---- About
        header(R.string.set_about)
        row(R.string.set_version, versionName(ctx)) {}
        row(R.string.nav_sources, getString(R.string.set_sources_sub)) {
            (activity as? MainActivity)?.navigateTo(R.id.nav_sources)
        }
        row(R.string.set_share, getString(R.string.set_share_sub)) {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, getString(R.string.set_share_text))
            }
            startActivity(Intent.createChooser(send, getString(R.string.set_share)))
        }
        // The settings list is rebuilt when some controls change. Decorate new rows once.
        PixelUi.applyTo(box)
    }

    // ------------------------------------------------------------------ reminders

    private fun reminderRow(k: Reminder.Kind) {
        val ctx = requireContext()
        var summaryView: TextView? = null
        fun label() = if (Reminder.enabled(ctx, k)) Reminder.summary(ctx, k) else getString(R.string.rem_off)
        summaryView = row(k.nameRes, label()) {
            val items = arrayOf(getString(R.string.rem_on_off), getString(R.string.rem_time), getString(R.string.rem_days))
            MaterialAlertDialogBuilder(ctx)
                .setTitle(k.nameRes)
                .setItems(items) { _, which ->
                    when (which) {
                        0 -> {
                            val on = !Reminder.enabled(ctx, k)
                            if (on && !Reminder.canNotify(ctx) && Build.VERSION.SDK_INT >= 33) {
                                permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                            Reminder.save(ctx, on, Reminder.hour(ctx, k), Reminder.minute(ctx, k), Reminder.days(ctx, k), k)
                            summaryView?.text = label()
                        }
                        1 -> {
                            val picker = com.google.android.material.timepicker.MaterialTimePicker.Builder()
                                .setTimeFormat(com.google.android.material.timepicker.TimeFormat.CLOCK_24H)
                                .setHour(Reminder.hour(ctx, k)).setMinute(Reminder.minute(ctx, k))
                                .setTitleText(R.string.rem_time).build()
                            picker.addOnPositiveButtonClickListener {
                                // Choosing a time means the person wants the reminder on.
                                if (!Reminder.canNotify(ctx) && Build.VERSION.SDK_INT >= 33) {
                                    permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                                Reminder.save(ctx, true, picker.hour, picker.minute, Reminder.days(ctx, k), k)
                                summaryView?.text = label()
                            }
                            picker.show(parentFragmentManager, "rem_time_" + k.name)
                        }
                        else -> {
                            val mask = Reminder.days(ctx, k)
                            val checked = BooleanArray(7) { (mask and (1 shl (Reminder.dayOrder[it] - 1))) != 0 }
                            MaterialAlertDialogBuilder(ctx)
                                .setTitle(R.string.rem_days)
                                .setMultiChoiceItems(
                                    Reminder.dayOrder.map { Reminder.dayNames[it] ?: "" }.toTypedArray(), checked
                                ) { _, i, v -> checked[i] = v }
                                .setPositiveButton(R.string.ok) { _, _ ->
                                    var m = 0
                                    for (i in 0 until 7) if (checked[i]) m = m or (1 shl (Reminder.dayOrder[i] - 1))
                                    Reminder.save(ctx, Reminder.enabled(ctx, k), Reminder.hour(ctx, k), Reminder.minute(ctx, k), m, k)
                                    summaryView?.text = label()
                                }
                                .setNegativeButton(R.string.cancel, null)
                                .show()
                        }
                    }
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }
    }

    // ------------------------------------------------------------------ night mode

    private fun nightLabel(ctx: Context): String = if(ctx.getSharedPreferences("settings",Context.MODE_PRIVATE).getBoolean("oled_mode",false)) "داكن جداً (OLED)" else getString(
        when (ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)
            .getInt("night_mode", AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)) {
            AppCompatDelegate.MODE_NIGHT_NO -> R.string.set_mode_light
            AppCompatDelegate.MODE_NIGHT_YES -> R.string.set_mode_dark
            else -> R.string.set_mode_system
        }
    )

    private fun pickNightMode() {
        val ctx = requireContext()
        val modes = intArrayOf(
            AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM, AppCompatDelegate.MODE_NIGHT_NO, AppCompatDelegate.MODE_NIGHT_YES
        )
        val names = arrayOf(
            getString(R.string.set_mode_system), getString(R.string.set_mode_light), getString(R.string.set_mode_dark), "داكن جداً (OLED)"
        )
        val saved = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)
            .getInt("night_mode", AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
        MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.set_night_mode)
            .setSingleChoiceItems(names, if(ctx.getSharedPreferences("settings",Context.MODE_PRIVATE).getBoolean("oled_mode",false)) 3 else modes.indexOf(saved).coerceAtLeast(0)) { d, which ->
                val mode=if(which==3) AppCompatDelegate.MODE_NIGHT_YES else modes[which]
                ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)
                    .edit().putInt("night_mode", mode).putBoolean("oled_mode",which==3).apply()
                d.dismiss()
                AppCompatDelegate.setDefaultNightMode(mode)
                activity?.recreate()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun pickFace(done: () -> Unit) {
        val ctx = requireContext()
        val ids = arrayOf(AppSettings.FACE_AMIRI, AppSettings.FACE_HAFS)
        val names = arrayOf(getString(R.string.font_amiri), getString(R.string.font_hafs))
        MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.set_font_face)
            .setSingleChoiceItems(names, ids.indexOf(AppSettings.fontFace(ctx)).coerceAtLeast(0)) { d, which ->
                AppSettings.setFontFace(ctx, ids[which])
                d.dismiss()
                done()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun versionName(ctx: Context): String = try {
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: ""
    } catch (e: Exception) {
        ""
    }

    // ------------------------------------------------------------------ small UI builders

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun header(res: Int) {
        box.addView(TextView(requireContext()).apply {
            setText(res)
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(MaterialColors.getColor(this, com.google.android.material.R.attr.colorPrimary))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(20); bottomMargin = dp(4) }
        })
    }

    /** Title + summary line. Returns the summary view so callers can refresh it. */
    private fun row(titleRes: Int, summary: String, onClick: () -> Unit): TextView {
        val ctx = requireContext()
        val summaryView = TextView(ctx).apply {
            text = summary
            textSize = 13f
            setTextColor(MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurfaceVariant))
        }
        val item = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            minimumHeight = dp(56)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(8), dp(4), dp(8))
            val tv = android.util.TypedValue()
            ctx.theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true)
            setBackgroundResource(tv.resourceId)
            isClickable = true
            setOnClickListener { onClick() }
            addView(TextView(ctx).apply {
                setText(titleRes)
                textSize = 16f
                setTextColor(MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurface))
            })
            addView(summaryView)
        }
        box.addView(item)
        return summaryView
    }

    private fun switchRow(titleRes: Int, checked: Boolean, onChange: (Boolean) -> Unit) {
        val ctx = requireContext()
        box.addView(MaterialSwitch(ctx).apply {
            setText(titleRes)
            textSize = 16f
            isChecked = checked
            minimumHeight = dp(56)
            setPadding(dp(4), 0, dp(4), 0)
            setOnCheckedChangeListener { _, v -> onChange(v) }
        })
    }

    private fun sliderRow(
        titleRes: Int, from: Float, to: Float, step: Float, value: Float, onChange: (Float) -> Unit
    ) {
        val ctx = requireContext()
        val label = TextView(ctx).apply {
            textSize = 16f
            setTextColor(MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurface))
        }
        fun show(v: Float) {
            val num = if (step < 1f) String.format(java.util.Locale.US, "%.1f", v).replace('.', '\u066B')
                      else v.toInt().toString()
            label.text = getString(titleRes) + ": " + num.map { if (it in '0'..'9') '\u0660' + (it - '0') else it }
                .joinToString("")
        }
        show(value)
        // Slider throws IllegalStateException (crashing the whole Settings page) when the value is not exactly
        // on the step grid, e.g. an old saved 1.65 with a 0.1 step. Snap to the nearest valid step first.
        val steps = Math.round((to - from) / step)
        val snapped = (from + Math.round((value.coerceIn(from, to) - from) / step).coerceIn(0, steps) * step)
            .coerceIn(from, to)
        val slider = Slider(ctx).apply {
            valueFrom = from
            valueTo = to
            stepSize = step
            this.value = snapped
            addOnChangeListener { _, v, fromUser -> if (fromUser) { show(v); onChange(v) } }
        }
        box.addView(LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), dp(8), dp(4), dp(0))
            addView(label)
            // The slider must keep its natural direction so left = smaller, right = larger even in RTL.
            slider.layoutDirection = View.LAYOUT_DIRECTION_LTR
            addView(slider)
        })
    }
}
