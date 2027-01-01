package com.rakaat.counter

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.graphics.Typeface
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.AlignmentSpan
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.text.style.ScaleXSpan
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar

/**
 * Reads one sura. Tap or long-press an ayah for: listen, repeat, reciter, save reading position, bookmark, favourite, copy, share.
 * The reading position is saved automatically when scrolling stops and when leaving the screen.
 */
class QuranReaderActivity : AppCompatActivity() {

    private sealed class Row {
        class Header(val name: String, val ayat: Int, val bismillah: String?) : Row()
        class AyahRow(val ayah: Quran.Ayah) : Row()
    }

    private lateinit var rv: RecyclerView
    private lateinit var tvTitle: TextView
    private lateinit var layoutManager: LinearLayoutManager
    private val adapter = ReaderAdapter()
    private var rows: List<Row> = emptyList()
    private var sajdas: Map<Int, String> = emptyMap()
    private var inKhatmahMode = false
    private var surah = 1
    private var surahName = ""
    private var fontSize = 28
    private var lineSpacing = AppSettings.SPACING_DEFAULT
    private var showNumbers = true
    private var highlightAyah = -1
    private var playingAyah = -1
    private var quranTypeface: Typeface? = null
    private var dlJob: AyahAudio.Job? = null
    private var dlListener: AyahAudio.Listener? = null
    private var snack: Snackbar? = null
    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        Themes.apply(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_quran_reader)

        inKhatmahMode = intent.getBooleanExtra(EXTRA_KHATMAH, false)
        fontSize = AppSettings.fontSize(this)
        lineSpacing = AppSettings.lineSpacing(this)
        quranTypeface = QuranFont.typeface(this)
        showNumbers = AppSettings.showAyahNumbers(this)

        rv = findViewById(R.id.rvAyat)
        tvTitle = findViewById(R.id.tvReaderTitle)
        layoutManager = LinearLayoutManager(this)
        rv.layoutManager = layoutManager
        rv.adapter = adapter
        rv.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                if (newState == RecyclerView.SCROLL_STATE_IDLE) {
                    saveLastPosition()
                    if (!inKhatmahMode) scheduleMarkRead()
                } else {
                    handler.removeCallbacks(markRunnable)
                }
            }
        })

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<View>(R.id.btnGoto).setOnClickListener { showGotoDialog() }
        findViewById<View>(R.id.btnSourceInfo).visibility = View.GONE // Full citations and licences are in Settings > Sources
        findViewById<View>(R.id.btnFontUp).setOnClickListener { changeFont(+2) }
        findViewById<View>(R.id.btnFontDown).setOnClickListener { changeFont(-2) }
        findViewById<View>(R.id.btnNextSurah).setOnClickListener {
            if (surah < Quran.EXPECTED_SURAHS) loadSurah(surah + 1, 0)
        }
        findViewById<View>(R.id.btnPrevSurah).setOnClickListener {
            if (surah > 1) loadSurah(surah - 1, 0)
        }

        // After a rotation or the system killing the process, come back to the exact sura / ayah.
        val openFirst = {
            val s0 = savedInstanceState?.getInt(STATE_SURAH, 0) ?: 0
            if (s0 in 1..Quran.EXPECTED_SURAHS) {
                loadSurah(s0, savedInstanceState?.getInt(STATE_AYAH, 0) ?: 0)
            } else {
                loadSurah(intent.getIntExtra(EXTRA_SURAH, 1), intent.getIntExtra(EXTRA_AYAH, 0))
            }
        }
        // Opened from the widget or a notification on a fresh install: the local Quran database may not exist yet.
        if (Quran.isReady(this)) {
            openFirst()
        } else {
            tvTitle.setText(R.string.quran_preparing)
            val app = applicationContext
            Thread {
                val error = Quran.prepare(app)
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    if (error == null) openFirst() else {
                        Toast.makeText(this, error, Toast.LENGTH_LONG).show()
                        finish()
                    }
                }
            }.start()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        val first = layoutManager.findFirstVisibleItemPosition()
        val row = rows.getOrNull(first)
        outState.putInt(STATE_SURAH, surah)
        outState.putInt(STATE_AYAH, if (row is Row.AyahRow) row.ayah.ayah else 0)
    }

    override fun onPause() {
        super.onPause()
        saveLastPosition()
        handler.removeCallbacks(markRunnable)
        if (!inKhatmahMode && System.currentTimeMillis() - idleSince >= READ_DWELL_MS) markVisibleRead()
    }

    // ---- Khatmah / statistics: ayat that stayed on screen for a few seconds count as read ----
    private var idleSince = Long.MAX_VALUE
    private val markRunnable = Runnable { markVisibleRead() }

    private fun scheduleMarkRead() {
        idleSince = System.currentTimeMillis()
        handler.removeCallbacks(markRunnable)
        handler.postDelayed(markRunnable, READ_DWELL_MS)
    }

    private fun markVisibleRead() {
        val first = layoutManager.findFirstVisibleItemPosition()
        var last = layoutManager.findLastCompletelyVisibleItemPosition()
        if (last < 0) last = layoutManager.findLastVisibleItemPosition()
        if (first < 0 || last < first) return
        val gs = ArrayList<Int>()
        for (i in first..minOf(last, rows.lastIndex)) {
            val r = rows[i]
            if (r is Row.AyahRow) gs.add(Quran.globalIndex(this, r.ayah.surah, r.ayah.ayah))
        }
        ReadingDb.markDailyRead(this, gs)
    }

    override fun onStop() {
        super.onStop()
        stopAudio() // no background playback service in this app
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)
        cancelDownload()
        AyahPlayer.release()
    }

    // ------------------------------------------------------------------ ayah audio

    private fun rowIndexOf(ayah: Int) = rows.indexOfFirst { it is Row.AyahRow && it.ayah.ayah == ayah }

    private fun setPlaying(ayah: Int) {
        val old = playingAyah
        playingAyah = ayah
        if (old != -1) rowIndexOf(old).let { if (it >= 0) adapter.notifyItemChanged(it) }
        if (ayah != -1) rowIndexOf(ayah).let { if (it >= 0) adapter.notifyItemChanged(it) }
    }

    private fun cancelDownload() {
        val j = dlJob
        val l = dlListener
        if (j != null && l != null) AyahAudio.detach(j, l)
        dlJob = null
        dlListener = null
        snack?.dismiss()
        snack = null
    }

    private fun stopAudio() {
        cancelDownload()
        AyahPlayer.stop()
        if (playingAyah != -1) setPlaying(-1)
    }

    /** Plays the saved copy, or downloads just this ayah first (needs internet only the first time). */
    private fun listenTo(a: Quran.Ayah) {
        stopAudio()
        val r = Reciters.current(this)
        val cached = AyahAudio.cached(this, r, a.surah, a.ayah)
        if (cached != null) {
            startPlayback(a, cached)
            return
        }
        if (r.custom) { // custom reciters have no online source
            toast(R.string.audio_custom_missing)
            return
        }
        val root = findViewById<View>(android.R.id.content)
        val listener = object : AyahAudio.Listener {
            override fun onProgress(percent: Int) {
                snack?.setText(
                    if (percent >= 0) getString(R.string.audio_downloading_pct, Quran.toArabicDigits(percent))
                    else getString(R.string.audio_downloading)
                )
            }

            override fun onDone(file: java.io.File) {
                cancelDownload()
                startPlayback(a, file)
            }

            override fun onError(kind: Int) {
                cancelDownload()
                val msg = if (kind == AyahAudio.ERR_NETWORK) R.string.audio_err_network else R.string.audio_err_invalid
                snack = Snackbar.make(root, msg, Snackbar.LENGTH_INDEFINITE)
                    .setAction(R.string.audio_retry) { listenTo(a) }
                    .also { it.show() }
            }
        }
        snack = Snackbar.make(root, R.string.audio_downloading, Snackbar.LENGTH_INDEFINITE)
            .setAction(R.string.cancel) { cancelDownload() }
            .also { it.show() }
        dlListener = listener
        dlJob = AyahAudio.fetch(this, r, a.surah, a.ayah, listener)
    }

    private fun startPlayback(a: Quran.Ayah, file: java.io.File) {
        setPlaying(a.ayah)
        AyahPlayer.onEnded = {
            when {
                AppSettings.repeat(this) -> startPlayback(a, file)
                AppSettings.continuous(this) -> {
                    val i = rowIndexOf(a.ayah)
                    val next = rows.getOrNull(i + 1) as? Row.AyahRow
                    if (next != null) {
                        scrollToAyah(next.ayah.ayah, false)
                        listenTo(next.ayah)
                    } else stopAudio()
                }
                else -> stopAudio() // default: stop after the ayah
            }
        }
        AyahPlayer.onError = {
            // A saved file that cannot be played is removed so the next try downloads it again.
            if (!Reciters.current(this).custom) file.delete() // never delete a user's imported file
            stopAudio()
            toast(R.string.audio_err_invalid)
        }
        AyahPlayer.play(this, file)
    }

    private fun changeFont(delta: Int) {
        fontSize = (fontSize + delta).coerceIn(MIN_SIZE, MAX_SIZE)
        getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putInt("quran_font_size", fontSize).apply()
        val first = layoutManager.findFirstVisibleItemPosition()
        adapter.notifyDataSetChanged()
        if (first >= 0) layoutManager.scrollToPositionWithOffset(first, 0)
    }

    private fun loadSurah(id: Int, targetAyah: Int) {
        val s = Quran.surah(this, id.coerceIn(1, Quran.EXPECTED_SURAHS)) ?: return
        surah = s.id
        surahName = s.name
        tvTitle.text = getString(R.string.surah_title, s.name)
        sajdas = try { Quran.sajdaMap(this, s.id) } catch (e: Exception) { emptyMap() }
        val list = ArrayList<Row>()
        list.add(Row.Header(s.name, s.ayat, Quran.bismillah(this, s.id)))
        Quran.ayat(this, s.id).forEach { list.add(Row.AyahRow(it)) }
        rows = list
        adapter.notifyDataSetChanged()
        if (targetAyah > 0) scrollToAyah(targetAyah, true) else layoutManager.scrollToPositionWithOffset(0, 0)
        saveLastPosition(forceAyah = if (targetAyah > 0) targetAyah else 1)
        if (!inKhatmahMode) rv.post { scheduleMarkRead() }
    }

    private fun scrollToAyah(ayah: Int, highlight: Boolean) {
        val index = rows.indexOfFirst { it is Row.AyahRow && it.ayah.ayah == ayah }
        if (index < 0) return
        rv.post { layoutManager.scrollToPositionWithOffset(index, 0) }
        if (highlight) {
            highlightAyah = ayah
            adapter.notifyItemChanged(index)
            handler.postDelayed({
                highlightAyah = -1
                adapter.notifyItemChanged(index)
            }, 2500)
        }
    }

    /** Saves the first visible ayah as the last reading position. */
    private fun saveLastPosition(forceAyah: Int = 0) {
        if (inKhatmahMode) return
        var ayah = forceAyah
        if (ayah == 0) {
            val first = layoutManager.findFirstVisibleItemPosition()
            if (first < 0) return
            val row = rows.getOrNull(first)
            ayah = if (row is Row.AyahRow) row.ayah.ayah else 1
        }
        getSharedPreferences("settings", Context.MODE_PRIVATE).edit()
            .putInt("quran_last_surah", surah)
            .putInt("quran_last_ayah", ayah)
            .putLong("quran_last_time", System.currentTimeMillis())
            .apply()
    }

    private fun showGotoDialog() {
        val max = rows.count { it is Row.AyahRow }
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            hint = getString(R.string.ayah_number_hint, max)
        }
        val box = FrameLayout(this)
        val m = (20 * resources.displayMetrics.density).toInt()
        box.setPadding(m, m / 2, m, 0)
        box.addView(input)
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.goto_ayah)
            .setView(box)
            .setPositiveButton(R.string.go) { _, _ ->
                val n = input.text.toString().toIntOrNull()
                if (n == null || n < 1 || n > max) {
                    Toast.makeText(this, getString(R.string.ayah_number_hint, max), Toast.LENGTH_SHORT).show()
                } else {
                    scrollToAyah(n, true)
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    // ------------------------------------------------------------------ long-press menu

    private fun showAyahMenu(a: Quran.Ayah) {
        val dialog = BottomSheetDialog(this)
        val dp = resources.displayMetrics.density
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding((8 * dp).toInt(), (16 * dp).toInt(), (8 * dp).toInt(), (16 * dp).toInt())
        }
        root.addView(TextView(this).apply {
            text = getString(R.string.ayah_ref, surahName, Quran.toArabicDigits(a.ayah))
            textSize = 16f
            setTextColor(MaterialColors.getColor(this, com.google.android.material.R.attr.colorPrimary))
            setPadding((16 * dp).toInt(), 0, (16 * dp).toInt(), (8 * dp).toInt())
        })

        fun row(label: String, action: () -> Unit) {
            root.addView(TextView(this).apply {
                text = label
                textSize = 17f
                gravity = android.view.Gravity.CENTER_VERTICAL
                setTextColor(MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurface))
                setPadding((16 * dp).toInt(), 0, (16 * dp).toInt(), 0)
                minimumHeight = (52 * dp).toInt()
                val tv = android.util.TypedValue()
                context.theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true)
                setBackgroundResource(tv.resourceId)
                setOnClickListener { dialog.dismiss(); action() }
            })
        }

        if (inKhatmahMode) {
            row("تحديد هذه الآية كآخر آية وصلت إليها في الختمة") {
                val global = Quran.globalIndex(this, a.surah, a.ayah)
                val previous = ReadingDb.active(this)?.lastG ?: -1
                val message = if (global > previous + 1)
                    "سيتم تسجيل الآيات من آخر موضع محفوظ حتى هذه الآية كمقروءة. تأكد أنك قرأتها بالفعل."
                else "حفظ هذه الآية كآخر موضع في الختمة؟"
                MaterialAlertDialogBuilder(this)
                    .setTitle("تقدّم الختمة")
                    .setMessage(message)
                    .setPositiveButton("تأكيد") { _, _ ->
                        // A whole khatmah can involve thousands of inserts. Keep DB work off the UI thread.
                        Thread {
                            val saved = runCatching { ReadingDb.confirmReached(applicationContext, global) }
                                .getOrDefault(false)
                            runOnUiThread {
                                if (!isFinishing && !isDestroyed) Toast.makeText(this,
                                    if (saved) "تم حفظ تقدّم الختمة" else "تعذّر حفظ التقدّم",
                                    Toast.LENGTH_SHORT).show()
                            }
                        }.start()
                    }
                    .setNegativeButton(R.string.cancel, null).show()
            }
        }
        val isPlaying = playingAyah == a.ayah
        row(getString(if (isPlaying) R.string.audio_stop else R.string.audio_listen)) {
            if (isPlaying) stopAudio() else listenTo(a)
        }
        row(getString(R.string.audio_repeat_toggle, getString(
            if (AppSettings.repeat(this)) R.string.audio_on else R.string.audio_off
        ))) { AppSettings.setRepeat(this, !AppSettings.repeat(this)) }
        row(getString(R.string.audio_reciter_row, Reciters.current(this).label)) {
            Reciters.pick(this) {}
        }

        row(getString(R.string.save_position)) { askPositionName(a) }

        val bookmarked = UserDb.exists(this, UserDb.BOOKMARK, a.surah, a.ayah)
        row(getString(if (bookmarked) R.string.remove_bookmark else R.string.add_bookmark)) {
            if (bookmarked) {
                UserDb.removeByAyah(this, UserDb.BOOKMARK, a.surah, a.ayah)
                toast(R.string.bookmark_removed)
            } else {
                UserDb.add(this, UserDb.BOOKMARK, a.surah, a.ayah)
                toast(R.string.bookmark_added)
            }
        }

        val fav = UserDb.exists(this, UserDb.FAVORITE, a.surah, a.ayah)
        row(getString(if (fav) R.string.remove_favorite else R.string.add_favorite)) {
            if (fav) {
                UserDb.removeByAyah(this, UserDb.FAVORITE, a.surah, a.ayah)
                toast(R.string.favorite_removed)
            } else {
                UserDb.add(this, UserDb.FAVORITE, a.surah, a.ayah)
                toast(R.string.favorite_added)
            }
        }

        row(getString(R.string.copy_ayah)) {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("ayah", shareText(a)))
            toast(R.string.copied)
        }

        row(getString(R.string.share_ayah)) {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, shareText(a))
            }
            startActivity(Intent.createChooser(send, getString(R.string.share_ayah)))
        }

        dialog.setContentView(root)
        dialog.show()
    }

    private fun shareText(a: Quran.Ayah): String =
        "\uFD3F" + a.text + "\uFD3E\n[" + getString(R.string.ayah_ref, surahName, Quran.toArabicDigits(a.ayah)) + "]"

    private fun askPositionName(a: Quran.Ayah) {
        val input = EditText(this).apply { hint = getString(R.string.position_name_hint) }
        val box = FrameLayout(this)
        val m = (20 * resources.displayMetrics.density).toInt()
        box.setPadding(m, m / 2, m, 0)
        box.addView(input)
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.save_position)
            .setMessage(getString(R.string.ayah_ref, surahName, Quran.toArabicDigits(a.ayah)))
            .setView(box)
            .setPositiveButton(R.string.save) { _, _ ->
                UserDb.add(this, UserDb.POSITION, a.surah, a.ayah, input.text.toString())
                Toast.makeText(
                    this,
                    getString(R.string.position_saved, surahName, Quran.toArabicDigits(a.ayah)),
                    Toast.LENGTH_SHORT
                ).show()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun toast(res: Int) = Toast.makeText(this, res, Toast.LENGTH_SHORT).show()

    // ------------------------------------------------------------------ adapter

    private inner class ReaderAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount() = rows.size
        override fun getItemViewType(position: Int) = if (rows[position] is Row.Header) 0 else 1

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val inflater = LayoutInflater.from(parent.context)
            return if (viewType == 0) {
                object : RecyclerView.ViewHolder(inflater.inflate(R.layout.item_surah_header, parent, false)) {}
            } else {
                object : RecyclerView.ViewHolder(inflater.inflate(R.layout.item_ayah, parent, false)) {}
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val view = holder.itemView
            when (val row = rows[position]) {
                is Row.Header -> {
                    view.findViewById<TextView>(R.id.tvSurahName).text = getString(R.string.surah_title, row.name)
                    view.findViewById<TextView>(R.id.tvSurahInfo).text =
                        getString(R.string.ayat_count, Quran.toArabicDigits(row.ayat))
                    val bis = view.findViewById<TextView>(R.id.tvBismillah)
                    if (row.bismillah != null) {
                        bis.visibility = View.VISIBLE
                        bis.text = QuranFont.display(this@QuranReaderActivity, row.bismillah)
                        bis.typeface = quranTypeface
                    } else {
                        bis.visibility = View.GONE
                    }
                }
                is Row.AyahRow -> {
                    val tv = view as TextView
                    tv.textSize = fontSize.toFloat()

                    // Use the selected Quran font without artificial bold styling
                    tv.paint.isFakeBoldText = false
                    tv.setTypeface(quranTypeface, Typeface.NORMAL)
                    val primary = MaterialColors.getColor(tv, com.google.android.material.R.attr.colorPrimary)
                    tv.setLineSpacing(0f, lineSpacing)
                    val shown = QuranFont.show(this@QuranReaderActivity, row.ayah.text)
                    val sb = SpannableStringBuilder(shown.text)
                    // Expand whitespace visually only. Do not alter any Quran character or diacritic.
                    val wordScale = AppSettings.wordSpacing(this@QuranReaderActivity)
                    if (wordScale > 1.001f) {
                        for (i in 0 until sb.length) {
                            if (sb[i] == ' ') sb.setSpan(ScaleXSpan(wordScale), i, i+1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        }
                    }
                    if (showNumbers) {
                        val start = sb.length
                        sb.append(" \u06DD") // placeholder, drawn as a numbered ring by AyahMarkSpan
                        sb.setSpan(
                            AyahMarkSpan(Quran.toArabicDigits(row.ayah.ayah), primary),
                            start + 1, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                        )
                    }
                    val sajda = sajdas[row.ayah.ayah]
                    if (sajda != null) {
                        // A visible sign for prostration ayat: "۩ سجدة واجبة" / "۩ سجدة مستحبة" under the ayah.
                        val obligatory = sajda == "obligatory"
                        val color = if (obligatory)
                            MaterialColors.getColor(tv, androidx.appcompat.R.attr.colorError, primary)
                        else primary
                        val from = sb.length
                        sb.append("\n\u06E9 ").append(
                            getString(if (obligatory) R.string.sajda_obligatory else R.string.sajda_recommended)
                        )
                        sb.setSpan(ForegroundColorSpan(color), from, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        sb.setSpan(StyleSpan(Typeface.BOLD), from, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        sb.setSpan(RelativeSizeSpan(0.62f), from, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        sb.setSpan(
                            AlignmentSpan.Standard(Layout.Alignment.ALIGN_CENTER),
                            from + 1, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                        )
                    }
                    // A line above the words of prostration, exactly as marked in the reference mushaf.
                    for (r0 in SajdaMarks.ranges(row.ayah.surah, row.ayah.ayah, row.ayah.text)) {
                        val r = shown.range(r0) ?: continue
                        sb.setSpan(OverlineSpan(tv.currentTextColor), r.first, r.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                    tv.text = sb
                    if (row.ayah.ayah == highlightAyah || row.ayah.ayah == playingAyah) {
                        tv.setBackgroundColor(
                            MaterialColors.getColor(tv, com.google.android.material.R.attr.colorPrimaryContainer)
                        )
                    } else {
                        tv.background = null
                    }
                    tv.setOnClickListener { showAyahMenu(row.ayah) }
                    tv.setOnLongClickListener {
                        showAyahMenu(row.ayah)
                        true
                    }
                }
            }
        }
    }

    companion object {
        const val EXTRA_KHATMAH = "khatmah_mode"
        const val EXTRA_SURAH = "surah"
        const val EXTRA_AYAH = "ayah"
        private const val STATE_SURAH = "state_surah"
        private const val STATE_AYAH = "state_ayah"
        private const val MIN_SIZE = 20
        private const val MAX_SIZE = 48
        private const val READ_DWELL_MS = 3000L
    }
}
