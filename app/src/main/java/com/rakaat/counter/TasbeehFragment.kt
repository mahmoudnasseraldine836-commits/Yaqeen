package com.rakaat.counter

import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.fragment.app.Fragment
import com.google.android.material.button.MaterialButtonToggleGroup

class TasbeehFragment : Fragment(R.layout.fragment_tasbeeh), VolumeKeyHandler {

    // Tasbeeh of Fatima al-Zahra: 34 + 33 + 33
    private val zahraSteps = listOf(
        "الله أكبر" to 34,
        "الحمد لله" to 33,
        "سبحان الله" to 33
    )

    private lateinit var toggleKind: MaterialButtonToggleGroup
    private lateinit var tvPhrase: TextView
    private lateinit var tvCount: TextView
    private lateinit var tvProgress: TextView
    private lateinit var beads: BeadsView
    private lateinit var btnTap: Button
    private lateinit var btnReset: Button

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        view.keepScreenOn = true
        TasbeehState.load(requireContext().applicationContext)

        toggleKind = view.findViewById(R.id.toggleKind)
        tvPhrase = view.findViewById(R.id.tvPhrase)
        tvCount = view.findViewById(R.id.tvTasbeehCount)
        tvProgress = view.findViewById(R.id.tvProgress)
        beads = view.findViewById(R.id.beads)
        btnTap = view.findViewById(R.id.btnTap)
        btnReset = view.findViewById(R.id.btnTasbeehReset)

        toggleKind.check(if (TasbeehState.zahraMode) R.id.btnZahra else R.id.btnOpen)
        toggleKind.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            TasbeehState.zahraMode = checkedId == R.id.btnZahra
            TasbeehState.save(requireContext())
            render()
        }

        btnTap.setOnClickListener { tap() }
        btnReset.setOnClickListener { reset() }

        render()
    }

    // The night-mode screen shares the same counts; refresh when coming back to this page.
    override fun onResume() {
        super.onResume()
        if (view != null) render()
    }

    // Volume buttons also count, so it can be used without looking at the screen.
    override fun onVolumeKey() {
        tap()
    }

    private fun tap() {
        val ctx = requireContext()
        val s = TasbeehState
        if (!s.zahraMode) {
            s.openCount++
            if (HapticSettings.enabled(ctx, "tasbeeh")) ctx.vibrateMs(30)
        } else {
            if (s.zahraDone) return
            s.stepCount++
            val total = zahraSteps[s.stepIndex].second
            if (s.stepCount >= total) {
                if (s.stepIndex == zahraSteps.lastIndex) {
                    s.zahraDone = true
                    if (HapticSettings.enabled(ctx, "tasbeeh")) ctx.vibrateMs(600)
                } else {
                    s.stepIndex++
                    s.stepCount = 0
                    if (HapticSettings.enabled(ctx, "tasbeeh")) ctx.vibrateMs(300)
                }
            } else {
                if (HapticSettings.enabled(ctx, "tasbeeh")) ctx.vibrateMs(30)
            }
        }
        TasbeehState.save(ctx)
        render()
    }

    private fun reset() {
        val s = TasbeehState
        if (s.zahraMode) {
            s.stepIndex = 0
            s.stepCount = 0
            s.zahraDone = false
        } else {
            s.openCount = 0
        }
        TasbeehState.save(requireContext())
        render()
    }

    private fun render() {
        val s = TasbeehState
        val newCount: String
        if (!s.zahraMode) {
            tvPhrase.setText(R.string.open_tasbeeh_title)
            newCount = s.openCount.toString()
            tvProgress.text = ""
            // One ring = 33 beads; it starts over after each 33.
            val inRing = if (s.openCount > 0 && s.openCount % 33 == 0) 33 else s.openCount % 33
            beads.set(33, inRing)
            btnTap.isEnabled = true
        } else if (s.zahraDone) {
            tvPhrase.setText(R.string.zahra_done)
            newCount = "100"
            tvProgress.text = ""
            beads.set(33, 33)
            btnTap.isEnabled = false
        } else {
            val (phrase, total) = zahraSteps[s.stepIndex]
            tvPhrase.text = phrase
            newCount = s.stepCount.toString()
            tvProgress.text = getString(R.string.out_of) + " " + total
            beads.set(total, s.stepCount)
            btnTap.isEnabled = true
        }
        if (tvCount.text.toString() != newCount) {
            tvCount.text = newCount
            tvCount.pop()
        }
    }
}
