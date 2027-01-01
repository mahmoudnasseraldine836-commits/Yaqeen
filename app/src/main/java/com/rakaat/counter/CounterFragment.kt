package com.rakaat.counter

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.GridLayout
import android.widget.TextView
import androidx.fragment.app.Fragment
import com.google.android.material.card.MaterialCardView

/**
 * Step 1 of the counter: the person picks the prayer here, then the counter opens full screen.
 */
class CounterFragment : Fragment(R.layout.fragment_counter_picker) {

    private lateinit var cardResume: MaterialCardView
    private lateinit var tvResume: TextView

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        cardResume = view.findViewById(R.id.cardResume)
        tvResume = view.findViewById(R.id.tvResume)
        val grid = view.findViewById<GridLayout>(R.id.gridPrayers)

        val titles = resources.getStringArray(R.array.prayer_titles)
        val rakaat = resources.getIntArray(R.array.prayer_rakaat)

        for (i in titles.indices) {
            val card = layoutInflater.inflate(R.layout.item_prayer_card, grid, false)
            card.findViewById<TextView>(R.id.tvCardNumber).text = rakaat[i].toString()
            card.findViewById<TextView>(R.id.tvCardName).text = titles[i]
            card.findViewById<TextView>(R.id.tvCardSub).text = rakaatLabel(rakaat[i])

            val lp = GridLayout.LayoutParams(
                GridLayout.spec(GridLayout.UNDEFINED),
                GridLayout.spec(GridLayout.UNDEFINED, 1f)
            )
            lp.width = 0
            val margin = (6 * resources.displayMetrics.density).toInt()
            lp.setMargins(margin, margin, margin, margin)
            card.layoutParams = lp

            card.setOnClickListener {
                CounterState.start(i)
                openCounter()
            }
            grid.addView(card)
        }

        cardResume.setOnClickListener { openCounter() }
    }

    override fun onStart() {
        super.onStart()
        CounterState.restore(requireContext().applicationContext)
        renderResume()
    }

    // Shows "continue" when a prayer is in progress, so leaving the counter by mistake loses nothing.
    private fun renderResume() {
        if (CounterState.inProgress) {
            val titles = resources.getStringArray(R.array.prayer_titles)
            tvResume.text = getString(R.string.resume_prefix) + " " +
                titles[CounterState.prayerIndex] + " · " +
                getString(R.string.rakaa_label) + " " + CounterState.rakaa
            cardResume.visibility = View.VISIBLE
        } else {
            cardResume.visibility = View.GONE
        }
    }

    private fun openCounter() {
        startActivity(Intent(requireContext(), CounterActivity::class.java))
    }

    private fun rakaatLabel(n: Int): String =
        if (n == 2) getString(R.string.rakaatan) else getString(R.string.rakaat_n, n)
}
