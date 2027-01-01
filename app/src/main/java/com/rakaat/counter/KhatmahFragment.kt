package com.rakaat.counter

import android.Manifest
import android.content.Intent
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.widget.NestedScrollView
import androidx.fragment.app.Fragment
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.progressindicator.LinearProgressIndicator
import java.text.SimpleDateFormat
import java.util.BitSet
import java.util.Date
import java.util.Locale

/** «ختمتي»: khatmah progress, daily wird, gentle statistics and the reading reminder. */
class KhatmahFragment : Fragment() {

    private lateinit var box: LinearLayout
    private var ready = false

    private val permLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) Toast.makeText(requireContext(), R.string.rem_perm_denied, Toast.LENGTH_LONG).show()
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val ctx = requireContext()
        val dp = resources.displayMetrics.density
        box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((16 * dp).toInt(), (16 * dp).toInt(), (16 * dp).toInt(), (32 * dp).toInt())
        }
        return NestedScrollView(ctx).apply {
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            isVerticalScrollBarEnabled = false
            addView(box)
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val app = requireContext().applicationContext
        Thread {
            val error = Quran.prepare(app) // the page / juz tables are needed for the progress figures
            activity?.runOnUiThread {
                if (!isAdded) return@runOnUiThread
                if (error == null) {
                    ready = true
                    render()
                } else {
                    box.removeAllViews()
                    box.addView(text(error, 15f))
                }
            }
        }.start()
    }

    override fun onResume() {
        super.onResume()
        if (ready) render()
    }

    // ------------------------------------------------------------------ UI helpers

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun color(attr: Int) = MaterialColors.getColor(requireContext(), attr, 0)
    private val onSurface get() = color(com.google.android.material.R.attr.colorOnSurface)
    private val variant get() = color(com.google.android.material.R.attr.colorOnSurfaceVariant)
    private val primary get() = color(androidx.appcompat.R.attr.colorPrimary)

    private fun text(t: String, size: Float, bold: Boolean = false, col: Int = onSurface) =
        TextView(requireContext()).apply {
            text = t; textSize = size; setTextColor(col)
            if (bold) setTypeface(typeface, Typeface.BOLD)
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            setLineSpacing(0f, 1.15f)
        }

    private fun card(title: String, build: LinearLayout.() -> Unit) {
        val ctx = requireContext()
        val inner = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(16))
        }
        inner.addView(text(title, 19f, bold = true, col = primary))
        inner.build()
        box.addView(MaterialCardView(ctx).apply {
            radius = dp(22).toFloat()
            elevation = 0f
            strokeWidth = dp(1)
            strokeColor = color(com.google.android.material.R.attr.colorOutline)
            setCardBackgroundColor(color(com.google.android.material.R.attr.colorSurface))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) }
            addView(inner)
        })
    }

    private fun LinearLayout.line(t: String, size: Float = 15f, col: Int = onSurface) {
        addView(text(t, size, col = col).apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) }
        })
    }

    private fun LinearLayout.button(label: Int, filled: Boolean, onClick: () -> Unit): MaterialButton {
        val b = MaterialButton(
            requireContext(), null,
            if (filled) com.google.android.material.R.attr.materialButtonStyle
            else com.google.android.material.R.attr.materialButtonOutlinedStyle
        ).apply {
            setText(label)
            cornerRadius = dp(16)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) }
            setOnClickListener { onClick() }
        }
        addView(b)
        return b
    }

    private fun LinearLayout.progress(value: Int, max: Int) {
        addView(LinearProgressIndicator(requireContext()).apply {
            this.max = max
            setProgressCompat(value, false)
            trackThickness = dp(10)
            trackCornerRadius = dp(5)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) }
        })
    }

    private fun n(v: Int) = Quran.toArabicDigits(v)
    private fun date(ms: Long) = SimpleDateFormat("yyyy/MM/dd", Locale.US).format(Date(ms))

    // ------------------------------------------------------------------ Screen

    private fun render() {
        box.removeAllViews()
        renderKhatmah()
        renderWird()
        renderStats()
        renderReminder()
        renderHistory()
    }

    /** Counts juz / pages whose every ayah is in the read set (so partial ones are not counted). */
    private fun completeDivisions(bits: BitSet, starts: IntArray): Int {
        var c = 0
        for (i in starts.indices) {
            val end = if (i + 1 < starts.size) starts[i + 1] else Quran.EXPECTED_AYAT
            if (bits.nextClearBit(starts[i]) >= end) c++
        }
        return c
    }

    private fun renderKhatmah() {
        val ctx = requireContext()
        val k = ReadingDb.active(ctx)
        card(getString(R.string.kh_title)) {
            if (k == null) {
                line(getString(R.string.kh_none), col = variant)
                button(R.string.kh_new, true) { newKhatmahDialog() }
                return@card
            }
            val bits = ReadingDb.readSet(ctx, k.id)
            val total = Quran.EXPECTED_AYAT
            val permille = k.readCount * 1000 / total
            val pct = k.readCount * 100.0 / total
            addView(text("%.1f%%".format(Locale.US, pct), 40f, bold = true).apply {
                layoutParams = LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(6) }
            })
            progress(permille, 1000)
            val juzDone = completeDivisions(bits, Quran.divisionStarts(ctx, "juz"))
            val pagesDone = completeDivisions(bits, Quran.divisionStarts(ctx, "page"))
            line(getString(R.string.kh_juz_line, n(juzDone), n(30)))
            line(getString(R.string.kh_pages_line, n(pagesDone), n(604)))
            line(getString(R.string.kh_ayat_line, n(k.readCount), n(total)))
            if (k.lastG >= 0) {
                val (s, a) = Quran.fromGlobal(ctx, k.lastG)
                val name = Quran.surah(ctx, s)?.name ?: ""
                line(getString(R.string.kh_last_line, getString(R.string.ayah_ref, name, n(a))))
            }
            val daysSince = ((System.currentTimeMillis() - k.started) / 86_400_000L).toInt()
            line(getString(R.string.kh_avg_line, n(k.readCount / maxOf(1, daysSince))))
            if (k.targetDays > 0) {
                val left = k.targetDays - daysSince
                if (left > 0) {
                    line(getString(R.string.kh_left_line, n(left)))
                    val perDay = (total - k.readCount + left - 1) / left
                    line(getString(R.string.kh_goal_line, n(perDay)))
                } else {
                    line(getString(R.string.kh_time_over), col = variant)
                }
            }
            button(R.string.kh_continue, true) { openContinue(bits, k.lastG) }
            line("في وضع الختمة: اضغط مطوّلاً على آخر آية قرأتها لتأكيد موضعك. القراءة والبحث العاديان لا يزيدان تقدّم الختمة.", 13f, variant)
            button(R.string.kh_pause, false) {
                ReadingDb.pause(ctx, k.id); render()
            }
            button(R.string.kh_reset, false) {
                MaterialAlertDialogBuilder(ctx)
                    .setMessage(R.string.kh_reset_confirm)
                    .setPositiveButton(R.string.kh_reset) { _, _ -> ReadingDb.reset(ctx, k.id); render() }
                    .setNegativeButton(R.string.cancel, null)
                    .show()
            }
            button(R.string.kh_new, false) { newKhatmahDialog() }
        }
    }

    private fun openContinue(bits: BitSet, lastG: Int) {
        val g = if (lastG >= 0 && lastG < Quran.EXPECTED_AYAT) lastG else 0
        val (s, a) = Quran.fromGlobal(requireContext(), g)
        startActivity(
            Intent(requireContext(), QuranReaderActivity::class.java)
                .putExtra(QuranReaderActivity.EXTRA_SURAH, s)
                .putExtra(QuranReaderActivity.EXTRA_AYAH, a)
                .putExtra(QuranReaderActivity.EXTRA_KHATMAH, true)
        )
    }

    private fun newKhatmahDialog() {
        val ctx = requireContext()
        val labels = arrayOf(
            getString(R.string.kh_no_limit), getString(R.string.kh_days, n(30)),
            getString(R.string.kh_days, n(60)), getString(R.string.kh_days, n(90)), getString(R.string.kh_custom)
        )
        val values = intArrayOf(0, 30, 60, 90, -1)
        var choice = 0
        MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.kh_new_title)
            .setSingleChoiceItems(labels, 0) { _, which -> choice = which }
            .setPositiveButton(R.string.kh_start) { _, _ ->
                if (values[choice] >= 0) {
                    ReadingDb.start(ctx, values[choice]); render()
                } else {
                    askNumber(R.string.kh_custom_days, 1, 3650, 30) { days ->
                        ReadingDb.start(ctx, days); render()
                    }
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
        Toast.makeText(ctx, R.string.kh_new_note, Toast.LENGTH_LONG).show()
    }

    private fun askNumber(title: Int, min: Int, max: Int, def: Int, onValue: (Int) -> Unit) {
        val ctx = requireContext()
        val et = EditText(ctx).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(def.toString())
            setSelection(text.length)
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        val wrap = LinearLayout(ctx).apply {
            setPadding(dp(24), dp(8), dp(24), 0)
            addView(et, LinearLayout.LayoutParams(-1, -2))
        }
        MaterialAlertDialogBuilder(ctx)
            .setTitle(title)
            .setView(wrap)
            .setPositiveButton(R.string.ok) { _, _ ->
                val v = et.text.toString().toIntOrNull()
                if (v != null && v in min..max) onValue(v)
                else Toast.makeText(ctx, getString(R.string.number_range, n(min), n(max)), Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    // ------------------------------------------------------------------ Wird

    private fun renderWird() {
        val ctx = requireContext()
        val prefs = ctx.getSharedPreferences("settings", android.content.Context.MODE_PRIVATE)
        val goal = prefs.getInt("wird_ayat", 0)
        val label = prefs.getString("wird_label", "") ?: ""
        card(getString(R.string.wird_title)) {
            if (goal <= 0) {
                line(getString(R.string.wird_none), col = variant)
            } else {
                val today = ReadingDb.ayatOnDay(ctx, ReadingDb.today())
                line(getString(R.string.wird_goal_line, label, n(goal)))
                progress(minOf(today, goal), goal)
                line(getString(R.string.wird_today_line, n(today), n(goal)))
            }
            button(R.string.wird_set, false) { wirdDialog() }
        }
    }

    private fun wirdDialog() {
        val ctx = requireContext()
        val avgPage = Quran.EXPECTED_AYAT / 604.0
        fun pagesToAyat(p: Int) = Math.round(avgPage * p).toInt()
        val labels = arrayOf(
            getString(R.string.wird_pages, n(5)), getString(R.string.wird_pages, n(10)),
            getString(R.string.wird_juz), getString(R.string.wird_custom), getString(R.string.wird_off)
        )
        MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.wird_title)
            .setItems(labels) { _, which ->
                val prefs = ctx.getSharedPreferences("settings", android.content.Context.MODE_PRIVATE)
                fun set(ayat: Int, label: String) {
                    prefs.edit().putInt("wird_ayat", ayat).putString("wird_label", label).apply(); render()
                }
                when (which) {
                    0 -> set(pagesToAyat(5), "≈ " + labels[0])
                    1 -> set(pagesToAyat(10), "≈ " + labels[1])
                    2 -> set(Quran.EXPECTED_AYAT / 30, "≈ " + labels[2])
                    3 -> askNumber(R.string.wird_custom, 1, Quran.EXPECTED_AYAT, 20) { v ->
                        set(v, getString(R.string.wird_ayat_label))
                    }
                    else -> set(0, "")
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
        Toast.makeText(ctx, R.string.wird_note, Toast.LENGTH_LONG).show()
    }

    // ------------------------------------------------------------------ Statistics

    private fun renderStats() {
        val ctx = requireContext()
        val today = ReadingDb.today()
        val days = ReadingDb.readingDays(ctx)
        card(getString(R.string.stats_title)) {
            line(getString(R.string.stat_total, n(ReadingDb.totalAyat(ctx))))
            line(getString(R.string.stat_khatmat, n(ReadingDb.completedCount(ctx))))
            line(getString(R.string.stat_days, n(days.size)))
            line(getString(R.string.stat_streak, n(ReadingDb.longestStreak(days))))
            line(getString(R.string.stat_week, n(ReadingDb.ayatSince(ctx, today - 6))))
            line(getString(R.string.stat_month, n(ReadingDb.ayatSince(ctx, today - 29))))
            line(getString(R.string.stats_footer), 13f, variant)
        }
    }

    // ------------------------------------------------------------------ Reminder

    private val dayNames get() = Reminder.dayNames
    private val dayOrder get() = Reminder.dayOrder

    private fun renderReminder() {
        val ctx = requireContext()
        card(getString(R.string.rem_card_title)) {
            val sw = MaterialSwitch(ctx).apply {
                setText(R.string.rem_on)
                isChecked = Reminder.enabled(ctx)
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
            }
            addView(sw)
            val timeLabel = "%02d:%02d".format(Locale.US, Reminder.hour(ctx), Reminder.minute(ctx))
            val daysMask = Reminder.days(ctx)
            val daysLabel = if ((daysMask and 127) == 127) getString(R.string.rem_every_day)
            else dayOrder.filter { (daysMask and (1 shl (it - 1))) != 0 }.joinToString("، ") { dayNames[it] ?: "" }
            line(getString(R.string.rem_time) + ": " + timeLabel, col = variant)
            line(getString(R.string.rem_days) + ": " + daysLabel, col = variant)

            sw.setOnCheckedChangeListener { _, on ->
                if (on && !Reminder.canNotify(ctx) && Build.VERSION.SDK_INT >= 33) {
                    permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                Reminder.save(ctx, on, Reminder.hour(ctx), Reminder.minute(ctx), Reminder.days(ctx))
            }
            button(R.string.rem_time, false) {
                val picker = com.google.android.material.timepicker.MaterialTimePicker.Builder()
                    .setTimeFormat(com.google.android.material.timepicker.TimeFormat.CLOCK_24H)
                    .setHour(Reminder.hour(ctx))
                    .setMinute(Reminder.minute(ctx))
                    .setTitleText(R.string.rem_time)
                    .build()
                picker.addOnPositiveButtonClickListener {
                    Reminder.save(ctx, Reminder.enabled(ctx), picker.hour, picker.minute, Reminder.days(ctx))
                    render()
                }
                picker.show(parentFragmentManager, "rem_time")
            }
            button(R.string.rem_days, false) {
                val checked = BooleanArray(7) { (daysMask and (1 shl (dayOrder[it] - 1))) != 0 }
                MaterialAlertDialogBuilder(ctx)
                    .setTitle(R.string.rem_days)
                    .setMultiChoiceItems(dayOrder.map { dayNames[it] ?: "" }.toTypedArray(), checked) { _, i, v -> checked[i] = v }
                    .setPositiveButton(R.string.ok) { _, _ ->
                        var mask = 0
                        for (i in 0 until 7) if (checked[i]) mask = mask or (1 shl (dayOrder[i] - 1))
                        Reminder.save(ctx, Reminder.enabled(ctx), Reminder.hour(ctx), Reminder.minute(ctx), mask)
                        render()
                    }
                    .setNegativeButton(R.string.cancel, null)
                    .show()
            }
        }
    }

    // ------------------------------------------------------------------ History

    private fun renderHistory() {
        val ctx = requireContext()
        val paused = ReadingDb.list(ctx, ReadingDb.PAUSED)
        val done = ReadingDb.list(ctx, ReadingDb.DONE)
        card(getString(R.string.kh_history)) {
            if (paused.isEmpty() && done.isEmpty()) {
                line(getString(R.string.kh_history_empty), col = variant)
                return@card
            }
            for (k in paused) {
                val pct = k.readCount * 100.0 / Quran.EXPECTED_AYAT
                line(
                    getString(R.string.kh_paused_tag) + " — " + getString(R.string.kh_started, date(k.started)) +
                        " — %.1f%%".format(Locale.US, pct)
                )
                button(R.string.kh_resume, false) { ReadingDb.resume(ctx, k.id); render() }
                button(R.string.kh_reset, false) {
                    MaterialAlertDialogBuilder(ctx)
                        .setMessage(R.string.kh_reset_confirm)
                        .setPositiveButton(R.string.kh_reset) { _, _ -> ReadingDb.reset(ctx, k.id); render() }
                        .setNegativeButton(R.string.cancel, null)
                        .show()
                }
            }
            for (k in done) {
                line(getString(R.string.kh_done_tag) + " — " + date(k.started) + " ← " + date(k.finished))
            }
        }
    }
}
