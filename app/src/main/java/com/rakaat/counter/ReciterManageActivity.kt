package com.rakaat.counter

import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.util.concurrent.Executors

/**
 * "إدارة القرّاء والتسجيلات": built-in and custom reciters, their saved recordings, storage use, and the import
 * of a custom reciter's files (files / folder / ZIP). Deleting recordings or clearing the cache never touches
 * the Quran text, bookmarks, khatmah or any other user data.
 */
class ReciterManageActivity : AppCompatActivity() {

    private lateinit var box: LinearLayout
    private val io = Executors.newSingleThreadExecutor()
    private val ui = Handler(Looper.getMainLooper())
    @Volatile private var cancelled = false
    private var pendingId: String? = null
    private var progressDialog: AlertDialog? = null
    private var progressText: TextView? = null

    private val pickFiles = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        val r = pending() ?: return@registerForActivityResult
        if (uris.isEmpty()) return@registerForActivityResult
        runScan(r) { CustomImport.scan(this, CustomImport.entriesFromFiles(this, uris)) }
    }
    private val pickTree = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        val r = pending() ?: return@registerForActivityResult
        if (tree == null) return@registerForActivityResult
        runScan(r) {
            val (entries, truncated) = CustomImport.entriesFromTree(this, tree) { cancelled }
            CustomImport.scan(this, entries).also { it.truncated = truncated }
        }
    }
    private val pickZip = registerForActivityResult(ActivityResultContracts.OpenDocument()) { zip ->
        val r = pending() ?: return@registerForActivityResult
        if (zip == null) return@registerForActivityResult
        runScan(r) {
            val (entries, manifest, truncated) = CustomImport.entriesFromZip(this, zip) { cancelled }
            CustomImport.scan(this, entries, manifest).also { it.truncated = truncated }
        }
    }

    private fun pending(): Reciters.Reciter? = Reciters.list(this).firstOrNull { it.id == pendingId }

    override fun onCreate(savedInstanceState: Bundle?) {
        Themes.apply(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_reciters)
        pendingId = savedInstanceState?.getString("pending")
        box = findViewById(R.id.recContainer)
        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        render()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("pending", pendingId)
    }

    override fun onDestroy() {
        super.onDestroy()
        cancelled = true
        progressDialog?.dismiss()
        ui.removeCallbacksAndMessages(null)
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun toast(res: Int) = Toast.makeText(this, res, Toast.LENGTH_SHORT).show()
    private fun digits(n: Long) = Quran.toArabicDigits(n.toInt())

    // ------------------------------------------------------------------ main list

    private fun render() {
        box.removeAllViews()

        // ---- storage summary
        val total = AudioStore.total(this)
        text(getString(R.string.rec_storage), 16f, true, primary = true, top = 0)
        text(
            getString(
                R.string.rec_storage_sum, digits(total.ayat.toLong()), AudioStore.format(this, total.bytes),
                AudioStore.format(this, AudioStore.cacheBytes(this))
            ), 14f
        )
        box.addView(button(R.string.rec_clear_cache) {
            AudioStore.clearCache(this); toast(R.string.rec_cache_cleared); render()
        })
        box.addView(button(R.string.rec_delete_all) {
            confirm(getString(R.string.rec_delete_all_msg)) { AudioStore.deleteAll(this); render() }
        })

        // ---- reciters
        text(getString(R.string.rec_list), 16f, true, primary = true, top = 20)
        val def = Reciters.current(this).id
        for (r in Reciters.list(this)) {
            val st = AudioStore.stats(this, r)
            val sub = StringBuilder()
            sub.append(
                if (r.custom) getString(R.string.rec_custom) else getString(R.string.rec_online)
            ).append(" · ").append(getString(R.string.rec_saved, digits(st.ayat.toLong()), AudioStore.format(this, st.bytes)))
            if (st.bad > 0) sub.append(" · ").append(getString(R.string.rec_bad, digits(st.bad.toLong())))
            if (r.id == def) sub.append(" · ").append(getString(R.string.rec_default))
            box.addView(row(r.label, sub.toString()) { reciterMenu(r, st) })
        }
        box.addView(button(R.string.rec_add_custom) { askNewName() })
    }

    private fun reciterMenu(r: Reciters.Reciter, st: AudioStore.Stats) {
        val labels = ArrayList<String>()
        val actions = ArrayList<() -> Unit>()
        fun add(res: Int, a: () -> Unit) { labels.add(getString(res)); actions.add(a) }

        add(R.string.rec_make_default) { AppSettings.setReciterId(this, r.id); render() }
        if (r.custom) {
            add(R.string.rec_import_files) { pendingId = r.id; pickFiles.launch(arrayOf("audio/*", "application/ogg", "application/octet-stream")) }
            add(R.string.rec_import_folder) { pendingId = r.id; pickTree.launch(null) }
            add(R.string.rec_import_zip) { pendingId = r.id; pickZip.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) }
            add(R.string.rec_rename) { askRename(r) }
        }
        if (st.ayat > 0) add(R.string.rec_by_surah) { surahList(r) }
        if (st.bad > 0) add(R.string.rec_clean_bad) { AudioStore.cleanBad(this, r); render() }
        if (st.ayat > 0 || st.bad > 0) add(R.string.rec_delete_recordings) {
            confirm(getString(R.string.rec_delete_rec_msg, r.label)) { AudioStore.deleteRecordings(this, r); render() }
        }
        if (r.custom) add(R.string.rec_delete_reciter) {
            confirm(getString(R.string.rec_delete_reciter_msg, r.label)) {
                AudioStore.deleteRecordings(this, r)
                Reciters.removeCustom(this, r.id)
                render()
            }
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(r.label)
            .setItems(labels.toTypedArray()) { _, i -> actions[i]() }
            .show()
    }

    private fun surahList(r: Reciters.Reciter) {
        val map = AudioStore.bySurah(this, r)
        val ids = map.keys.toList()
        val items = ids.map { id ->
            (Quran.surah(this, id)?.name ?: id.toString()) + " — " +
                getString(R.string.rec_ayat_n, Quran.toArabicDigits(map[id] ?: 0))
        }.toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.rec_by_surah)
            .setItems(items) { _, i ->
                confirm(getString(R.string.rec_delete_surah_msg, items[i])) {
                    AudioStore.deleteSurah(this, r, ids[i]); render()
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    // ------------------------------------------------------------------ custom reciter dialogs

    private fun nameInput(initial: String): EditText = EditText(this).apply {
        setText(initial)
        inputType = InputType.TYPE_CLASS_TEXT
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        setPadding(dp(24), dp(16), dp(24), dp(16))
    }

    private fun askNewName() {
        val input = nameInput("")
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.rec_add_custom)
            .setMessage(R.string.rec_name_hint)
            .setView(input)
            .setPositiveButton(R.string.rec_create) { _, _ ->
                val name = input.text.toString().trim()
                if (name.isEmpty()) { toast(R.string.rec_name_empty); return@setPositiveButton }
                Reciters.addCustom(this, name)
                render()
                toast(R.string.rec_created)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun askRename(r: Reciters.Reciter) {
        val input = nameInput(r.nameAr)
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.rec_rename)
            .setView(input)
            .setPositiveButton(R.string.save) { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty()) { Reciters.renameCustom(this, r.id, name); render() }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    // ------------------------------------------------------------------ import: scan -> review -> copy

    private fun busy(message: String): AlertDialog {
        val pb = ProgressBar(this).apply { isIndeterminate = true }
        val tv = TextView(this).apply { text = message; textSize = 15f }
        progressText = tv
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(20), dp(24), dp(8))
            addView(pb); addView(tv)
        }
        cancelled = false
        val d = MaterialAlertDialogBuilder(this)
            .setView(col)
            .setCancelable(false)
            .setNegativeButton(R.string.cancel) { _, _ -> cancelled = true }
            .create()
        d.show()
        progressDialog = d
        return d
    }

    private fun runScan(r: Reciters.Reciter, work: () -> CustomImport.Scan) {
        val d = busy(getString(R.string.rec_scanning))
        io.execute {
            val scan = try { work() } catch (e: Exception) { null }
            ui.post {
                if (isDestroyed) return@post
                d.dismiss()
                if (cancelled) return@post
                if (scan == null) toast(R.string.rec_scan_failed) else review(r, scan)
            }
        }
    }

    private fun review(r: Reciters.Reciter, scan: CustomImport.Scan) {
        val msg = StringBuilder()
        msg.append(getString(R.string.rec_review_ok, digits(scan.ok.size.toLong())))
        if (scan.unknown.isNotEmpty()) msg.append("\n").append(getString(R.string.rec_review_unknown, digits(scan.unknown.size.toLong())))
        if (scan.fullSurah > 0) msg.append("\n").append(getString(R.string.rec_review_full, digits(scan.fullSurah.toLong())))
        if (scan.truncated) msg.append("\n").append(getString(R.string.rec_review_truncated))
        val b = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.rec_review_title)
            .setMessage(msg.toString())
            .setNegativeButton(R.string.cancel, null)
        if (scan.ok.isNotEmpty()) b.setPositiveButton(R.string.rec_do_import) { _, _ -> doImport(r, scan.ok) }
        if (scan.unknown.isNotEmpty()) b.setNeutralButton(R.string.rec_assign) { _, _ -> assignList(r, scan) }
        b.show()
    }

    /** Unrecognised files: the user may name the surah and ayah by hand. Nothing is ever guessed. */
    private fun assignList(r: Reciters.Reciter, scan: CustomImport.Scan) {
        val shown = scan.unknown.take(300)
        val items = shown.map { it.path }.toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.rec_assign)
            .setItems(items) { _, i -> assignOne(r, scan, shown[i]) }
            .setPositiveButton(R.string.rec_back) { _, _ -> review(r, scan) }
            .show()
    }

    private fun assignOne(r: Reciters.Reciter, scan: CustomImport.Scan, e: CustomImport.Entry) {
        fun field(hint: Int) = EditText(this).apply {
            setHint(hint)
            inputType = InputType.TYPE_CLASS_NUMBER
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val surah = field(R.string.rec_surah_no)
        val ayah = field(R.string.rec_ayah_no)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(24), dp(12), dp(24), dp(0))
            addView(surah); addView(ayah)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(e.shortName)
            .setView(row)
            .setPositiveButton(R.string.save) { _, _ ->
                val s = surah.text.toString().toIntOrNull() ?: 0
                val a = ayah.text.toString().toIntOrNull() ?: 0
                val taken = scan.ok.any { it.surah == s && it.ayah == a }
                if (!CustomImport.valid(this, s, a)) toast(R.string.rec_invalid_ref)
                else if (taken) toast(R.string.rec_ref_taken)
                else { scan.unknown.remove(e); scan.ok.add(CustomImport.Recognized(e, s, a)) }
                review(r, scan)
            }
            .setNegativeButton(R.string.cancel) { _, _ -> review(r, scan) }
            .show()
    }

    private fun doImport(r: Reciters.Reciter, items: List<CustomImport.Recognized>) {
        val d = busy(getString(R.string.rec_importing, digits(0), digits(items.size.toLong())))
        io.execute {
            val res = CustomImport.copyIn(this, r, items, { cancelled }) { done, all ->
                ui.post {
                    progressText?.text = getString(R.string.rec_importing, digits(done.toLong()), digits(all.toLong()))
                }
            }
            ui.post {
                if (isDestroyed) return@post
                d.dismiss()
                MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.rec_result_title)
                    .setMessage(getString(R.string.rec_result, digits(res.done.toLong()), digits(res.failed.toLong())))
                    .setPositiveButton(R.string.ok, null)
                    .show()
                render()
            }
        }
    }

    // ------------------------------------------------------------------ small UI helpers

    private fun text(s: String, size: Float, bold: Boolean = false, primary: Boolean = false, top: Int = 8): TextView =
        TextView(this).apply {
            text = s
            textSize = size
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(
                MaterialColors.getColor(
                    this, if (primary) com.google.android.material.R.attr.colorPrimary
                    else com.google.android.material.R.attr.colorOnSurface
                )
            )
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(top); bottomMargin = dp(4) }
            box.addView(this)
        }

    private fun button(res: Int, onClick: () -> Unit) = MaterialButton(
        this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle
    ).apply {
        setText(res)
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8) }
        setOnClickListener { onClick() }
    }

    private fun row(title: String, sub: String, onClick: () -> Unit): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        minimumHeight = dp(56)
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(4), dp(8), dp(4), dp(8))
        val tv = android.util.TypedValue()
        context.theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true)
        setBackgroundResource(tv.resourceId)
        setOnClickListener { onClick() }
        addView(TextView(context).apply {
            text = title
            textSize = 16f
            setTextColor(MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurface))
        })
        addView(TextView(context).apply {
            text = sub
            textSize = 13f
            setTextColor(MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurfaceVariant))
        })
    }

    private fun confirm(msg: String, action: () -> Unit) {
        MaterialAlertDialogBuilder(this)
            .setMessage(msg)
            .setPositiveButton(R.string.rec_confirm_delete) { _, _ -> action() }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }
}
