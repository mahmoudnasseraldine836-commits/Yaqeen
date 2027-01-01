package com.rakaat.counter

import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.ImageButton
import com.google.android.material.checkbox.MaterialCheckBox
import android.widget.EditText
import android.text.TextWatcher
import android.text.Editable
import android.widget.TextView
import androidx.fragment.app.Fragment
import com.google.android.material.color.MaterialColors

/** List of duas; tapping one opens the reader. */
class DuasFragment : Fragment(R.layout.fragment_duas) {

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val list = view.findViewById<LinearLayout>(R.id.duaList)
        val inflater = LayoutInflater.from(requireContext())
        val dp = resources.displayMetrics.density
        val all = Duas.list(requireContext())
        val search = EditText(requireContext()).apply {
            hint = "ابحث عن دعاء أو زيارة"
            textSize = 16f
            setSingleLine(true)
            setPadding((12 * dp).toInt(), (8 * dp).toInt(), (12 * dp).toInt(), (8 * dp).toInt())
        }
        val favoritesOnly = MaterialCheckBox(requireContext()).apply {
            setText(R.string.dua_favorites_only)
            textSize = 15f
            minHeight = (44 * dp).toInt()
        }
        val controls = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            addView(search, LinearLayout.LayoutParams(-1, -2))
            addView(favoritesOnly, LinearLayout.LayoutParams(-1, -2))
        }
        (list.parent as? LinearLayout)?.addView(
            controls, 0, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = (10 * dp).toInt() }
        )
        fun update(query: String) {
            list.removeAllViews()
            var lastCategory: String? = null
            val favorites = DuaFavorites.ids(requireContext())
            val term = query.trim()
            val filtered = all.filter { item ->
                (!favoritesOnly.isChecked || item.id in favorites) &&
                    (item.title.contains(term, ignoreCase = true) || item.category.contains(term, ignoreCase = true))
            }
            for (item in filtered) {
                if (item.category != lastCategory) {
                    lastCategory = item.category
                    list.addView(TextView(requireContext()).apply {
                        text = item.category
                        textSize = 18f
                        setTypeface(typeface, Typeface.BOLD)
                        setTextColor(MaterialColors.getColor(this, com.google.android.material.R.attr.colorPrimary))
                        setPadding((4 * dp).toInt(), (if (list.childCount == 0) 0 else (16 * dp).toInt()), 0, (10 * dp).toInt())
                    })
                }
                val row = inflater.inflate(R.layout.item_dua, list, false)
                row.findViewById<TextView>(R.id.tvDuaTitle).text = item.title
                val favoriteButton = row.findViewById<ImageButton>(R.id.btnDuaFavorite)
                fun updateStar() {
                    val marked = DuaFavorites.contains(requireContext(), item.id)
                    favoriteButton.setImageResource(
                        if (marked) android.R.drawable.btn_star_big_on else android.R.drawable.btn_star_big_off
                    )
                    favoriteButton.contentDescription = getString(
                        if (marked) R.string.dua_remove_favorite else R.string.dua_add_favorite
                    )
                }
                updateStar()
                favoriteButton.setOnClickListener {
                    val wasFavorite = DuaFavorites.contains(requireContext(), item.id)
                    DuaFavorites.set(requireContext(), item.id, !wasFavorite)
                    if (favoritesOnly.isChecked) update(search.text.toString()) else updateStar()
                }
                row.setOnClickListener {
                    startActivity(Intent(requireContext(), DuaActivity::class.java).putExtra(DuaActivity.EXTRA_ID, item.id))
                }
                list.addView(row)
            }
            if (filtered.isEmpty()) list.addView(TextView(requireContext()).apply {
                text = if (favoritesOnly.isChecked && term.isEmpty()) getString(R.string.dua_empty_favorites)
                       else "لا توجد نتائج مطابقة"
                textSize = 16f
                setPadding((8 * dp).toInt(), (18 * dp).toInt(), (8 * dp).toInt(), (18 * dp).toInt())
            })
        }
        update("")
        favoritesOnly.setOnCheckedChangeListener { _, _ -> update(search.text.toString()) }
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { update(s.toString()) }
            override fun afterTextChanged(s: Editable?) {}
        })
    }
}
