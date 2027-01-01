package com.rakaat.counter

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.fragment.app.Fragment

/** Quran index: continue reading, saved marks, search (sura names and ayah text), 114 suras. */
class QuranFragment : Fragment(R.layout.fragment_quran) {

    private lateinit var list: LinearLayout
    private lateinit var tvStatus: TextView
    private lateinit var cardContinue: View
    private lateinit var tvContinue: TextView
    private lateinit var etSearch: EditText
    private var ready = false
    private var juzMode = false
    private var surahCache: List<Quran.Surah> = emptyList()
    private var juzCache: List<Quran.Start> = emptyList()
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private var searchGen = 0
    private val searchRunnable = Runnable { runSearch() }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        list = view.findViewById(R.id.surahList)
        tvStatus = view.findViewById(R.id.tvQuranStatus)
        cardContinue = view.findViewById(R.id.cardContinue)
        tvContinue = view.findViewById(R.id.tvContinue)
        etSearch = view.findViewById(R.id.etSearch)

        view.findViewById<View>(R.id.btnSavedMarks).setOnClickListener {
            startActivity(Intent(requireContext(), QuranSavedActivity::class.java))
        }
        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (!ready) return
                handler.removeCallbacks(searchRunnable)
                if (s.isNullOrBlank()) render() else handler.postDelayed(searchRunnable, 300)
            }
        })
        view.findViewById<com.google.android.material.button.MaterialButtonToggleGroup>(R.id.toggleQuranTab)
            .addOnButtonCheckedListener { _, id, checked ->
                if (!checked) return@addOnButtonCheckedListener
                juzMode = id == R.id.btnTabJuz
                if (ready) render()
            }
        prepare()
    }

    override fun onResume() {
        super.onResume()
        if (ready) showContinue()
    }

    /** Checks the bundled text and builds the local database the first time (a second or two). */
    private fun prepare() {
        tvStatus.setText(R.string.quran_preparing)
        tvStatus.visibility = View.VISIBLE
        val app = requireContext().applicationContext
        Thread {
            val error = Quran.prepare(app)
            if (error == null) {
                try {
                    surahCache = Quran.surahs(app)
                    juzCache = Quran.juzStarts(app)
                } catch (_: Exception) {}
            }
            activity?.runOnUiThread {
                if (!isAdded) return@runOnUiThread
                if (error == null) {
                    ready = true
                    tvStatus.visibility = View.GONE
                    showContinue()
                    render()
                } else {
                    tvStatus.text = error
                }
            }
        }.start()
    }

    override fun onDestroyView() {
        handler.removeCallbacks(searchRunnable)
        searchGen++
        super.onDestroyView()
    }

    private fun showContinue() {
        val prefs = requireContext().getSharedPreferences("settings", Context.MODE_PRIVATE)
        val s = prefs.getInt("quran_last_surah", 0)
        val a = prefs.getInt("quran_last_ayah", 0)
        if (s == 0) {
            cardContinue.visibility = View.GONE
            return
        }
        val name = Quran.surah(requireContext(), s)?.name ?: return
        tvContinue.text = getString(R.string.ayah_ref, name, Quran.toArabicDigits(a))
        cardContinue.visibility = View.VISIBLE
        cardContinue.setOnClickListener { openReader(s, a) }
    }

    private fun openReader(surah: Int, ayah: Int) {
        startActivity(
            Intent(requireContext(), QuranReaderActivity::class.java)
                .putExtra(QuranReaderActivity.EXTRA_SURAH, surah)
                .putExtra(QuranReaderActivity.EXTRA_AYAH, ayah)
        )
    }

    private fun render() {
        list.removeAllViews()
        val ctx = requireContext()
        val inflater = LayoutInflater.from(ctx)
        val query = etSearch.text.toString().trim()
        val surahs = surahCache.ifEmpty { Quran.surahs(ctx) }

        if (query.isEmpty()) {
            tvStatus.visibility = View.GONE
            if (juzMode) {
                for (j in juzCache.ifEmpty { Quran.juzStarts(ctx) }) {
                    val row = inflater.inflate(R.layout.item_surah, list, false)
                    val sName = surahs.firstOrNull { it.id == j.surah }?.name ?: ""
                    row.findViewById<TextView>(R.id.tvSurahNo).text = Quran.toArabicDigits(j.index)
                    row.findViewById<TextView>(R.id.tvSurahTitle).text =
                        getString(R.string.juz_n, Quran.toArabicDigits(j.index))
                    row.findViewById<TextView>(R.id.tvSurahAyat).text = getString(
                        R.string.juz_starts, getString(R.string.ayah_ref, sName, Quran.toArabicDigits(j.ayah))
                    )
                    row.setOnClickListener { openReader(j.surah, j.ayah) }
                    list.addView(row)
                }
            } else {
                surahs.forEach { addSurahRow(inflater, it) }
            }
            return
        }

        runSearch()
    }

    /** Search the ayah text on a background thread; only the latest query is shown. */
    private fun runSearch() {
        if (!isAdded) return
        val query = etSearch.text.toString().trim()
        if (query.isEmpty()) { render(); return }
        val app = requireContext().applicationContext
        val gen = ++searchGen
        Thread {
            val q = Quran.normalize(query)
            val names = surahCache.filter { Quran.normalize(it.name).contains(q) || it.id.toString() == q }
            val texts = try { Quran.search(app, query) } catch (_: Exception) { emptyList() }
            activity?.runOnUiThread {
                if (!isAdded || gen != searchGen) return@runOnUiThread
                list.removeAllViews()
                showResults(names, texts)
            }
        }.start()
    }

    private fun showResults(byName: List<Quran.Surah>, byText: List<Quran.Ayah>) {
        val ctx = requireContext()
        val inflater = LayoutInflater.from(ctx)
        val surahs = surahCache.ifEmpty { Quran.surahs(ctx) }
        byName.forEach { addSurahRow(inflater, it) }
        for (a in byText) {
            val item = inflater.inflate(R.layout.item_search_ayah, list, false)
            val name = surahs.firstOrNull { it.id == a.surah }?.name ?: ""
            item.findViewById<TextView>(R.id.tvResultRef).text =
                getString(R.string.ayah_ref, name, Quran.toArabicDigits(a.ayah))
            item.findViewById<TextView>(R.id.tvResultText).text = a.text
            item.setOnClickListener { openReader(a.surah, a.ayah) }
            list.addView(item)
        }
        if (byName.isEmpty() && byText.isEmpty()) {
            tvStatus.setText(R.string.no_results)
            tvStatus.visibility = View.VISIBLE
        } else {
            tvStatus.visibility = View.GONE
        }
    }

    private fun addSurahRow(inflater: LayoutInflater, s: Quran.Surah) {
        val row = inflater.inflate(R.layout.item_surah, list, false)
        row.findViewById<TextView>(R.id.tvSurahNo).text = Quran.toArabicDigits(s.id)
        row.findViewById<TextView>(R.id.tvSurahTitle).text = s.name
        row.findViewById<TextView>(R.id.tvSurahAyat).text =
            getString(R.string.ayat_count, Quran.toArabicDigits(s.ayat))
        row.setOnClickListener { openReader(s.id, 0) }
        list.addView(row)
    }
}
