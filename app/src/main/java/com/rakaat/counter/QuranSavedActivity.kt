package com.rakaat.counter

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Saved reading positions, bookmarks and favourites. Tap one to go straight to that ayah. */
class QuranSavedActivity : AppCompatActivity() {

    private var currentType = UserDb.POSITION
    private lateinit var list: LinearLayout
    private lateinit var tvEmpty: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        Themes.apply(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_quran_saved)
        list = findViewById(R.id.savedList)
        tvEmpty = findViewById(R.id.tvEmpty)
        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }

        val toggle = findViewById<MaterialButtonToggleGroup>(R.id.toggleTabs)
        toggle.check(R.id.tabPositions)
        toggle.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            currentType = when (checkedId) {
                R.id.tabBookmarks -> UserDb.BOOKMARK
                R.id.tabFavorites -> UserDb.FAVORITE
                else -> UserDb.POSITION
            }
            render()
        }
        render()
    }

    private fun render() {
        list.removeAllViews()
        val marks = UserDb.list(this, currentType)
        tvEmpty.visibility = if (marks.isEmpty()) View.VISIBLE else View.GONE
        tvEmpty.setText(
            when (currentType) {
                UserDb.BOOKMARK -> R.string.empty_bookmarks
                UserDb.FAVORITE -> R.string.empty_favorites
                else -> R.string.empty_positions
            }
        )
        val inflater = LayoutInflater.from(this)
        val fmt = SimpleDateFormat("yyyy/MM/dd  HH:mm", Locale.US)
        for (m in marks) {
            val item = inflater.inflate(R.layout.item_saved, list, false)
            val surahName = Quran.surah(this, m.surah)?.name ?: ""
            val ref = getString(R.string.ayah_ref, surahName, Quran.toArabicDigits(m.ayah))
            item.findViewById<TextView>(R.id.tvSavedTitle).text = if (m.name.isNotEmpty()) m.name else ref
            item.findViewById<TextView>(R.id.tvSavedSub).text =
                (if (m.name.isNotEmpty()) ref + "  •  " else "") + fmt.format(Date(m.created))
            item.findViewById<TextView>(R.id.tvSavedText).text = Quran.ayah(this, m.surah, m.ayah)?.text ?: ""
            item.setOnClickListener {
                startActivity(
                    Intent(this, QuranReaderActivity::class.java)
                        .putExtra(QuranReaderActivity.EXTRA_SURAH, m.surah)
                        .putExtra(QuranReaderActivity.EXTRA_AYAH, m.ayah)
                )
            }
            item.findViewById<View>(R.id.btnDeleteSaved).setOnClickListener {
                MaterialAlertDialogBuilder(this)
                    .setMessage(R.string.confirm_delete)
                    .setPositiveButton(R.string.delete) { _, _ ->
                        UserDb.remove(this, m.id)
                        render()
                    }
                    .setNegativeButton(R.string.cancel, null)
                    .show()
            }
            list.addView(item)
        }
    }
}
