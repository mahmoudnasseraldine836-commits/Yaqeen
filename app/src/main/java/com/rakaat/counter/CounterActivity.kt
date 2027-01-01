package com.rakaat.counter

import android.content.Context
import android.content.SharedPreferences
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.progressindicator.LinearProgressIndicator

/**
 * The rak'ah counter, full screen. Mode (sensor / touch), sounds, undo and reset live in the
 * settings sheet (gear icon) so nothing distracts the person during prayer.
 */
class CounterActivity : AppCompatActivity(), SensorEventListener {

    private lateinit var prefs: SharedPreferences
    private lateinit var sensorManager: SensorManager
    private var proximitySensor: Sensor? = null
    private var proximityWakeLock: PowerManager.WakeLock? = null

    private lateinit var tvTitle: TextView
    private lateinit var tvSubtitle: TextView
    private lateinit var tvCount: TextView
    private lateinit var tvStatus: TextView
    private lateinit var tvDetail: TextView
    private lateinit var tvTashahhud: TextView
    private lateinit var btnTouch: MaterialButton
    private lateinit var progressRakaat: LinearProgressIndicator

    private var proximityMode = true
    private var soundOn = true

    private var gotFirstEvent = false
    private var wasNear = false
    private var nearStart = 0L
    private var lastFarTime = 0L
    private var nearIgnored = true

    private val uiHandler = Handler(Looper.getMainLooper())
    private var tashahhudKey = ""
    private var tashahhudDismissed = ""
    private val hideTashahhud = Runnable {
        tashahhudDismissed = tashahhudKey
        tvTashahhud.visibility = View.INVISIBLE
    }
    private lateinit var llFinished: View
    private var toneGenerator: ToneGenerator? = null

    private val target: Int
        get() = resources.getIntArray(R.array.prayer_rakaat)[CounterState.prayerIndex]

    private val finished: Boolean
        get() = CounterState.rakaa >= target && CounterState.sujood >= 2

    override fun onCreate(savedInstanceState: Bundle?) {
        Themes.apply(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_counter)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enterFullScreen()

        prefs = getSharedPreferences("settings", Context.MODE_PRIVATE)
        CounterState.restore(this)
        proximityMode = prefs.getBoolean("counter_proximity", true)
        soundOn = prefs.getBoolean("counter_sound", true)

        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        proximitySensor = sensorManager.getDefaultSensor(Sensor.TYPE_PROXIMITY)

        // Same mechanism phone calls use: screen off when near, on again when far.
        val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        if (powerManager.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) {
            proximityWakeLock = powerManager.newWakeLock(
                PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "rakaat:proximity"
            ).apply { setReferenceCounted(false) }
        }

        tvTitle = findViewById(R.id.tvTitle)
        tvSubtitle = findViewById(R.id.tvSubtitle)
        tvCount = findViewById(R.id.tvCount)
        tvStatus = findViewById(R.id.tvStatus)
        tvDetail = findViewById(R.id.tvDetail)
        tvTashahhud = findViewById(R.id.tvTashahhud)
        btnTouch = findViewById(R.id.btnTouch)
        progressRakaat = findViewById(R.id.progressRakaat)

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<View>(R.id.btnSettings).setOnClickListener { showSettingsSheet() }
        btnTouch.setOnClickListener { onTouchTap() }

        llFinished = findViewById(R.id.llFinished)
        findViewById<View>(R.id.btnBackToList).setOnClickListener { finish() }
        findViewById<View>(R.id.btnNextPrayer).setOnClickListener { startNextPrayer() }
        bindPrayer()

        // No proximity sensor on this device: only touch mode is possible.
        if (proximitySensor == null) {
            proximityMode = false
            Toast.makeText(this, R.string.no_sensor, Toast.LENGTH_LONG).show()
        } else if (proximityWakeLock == null && proximityMode) {
            Toast.makeText(this, R.string.no_screen_off, Toast.LENGTH_LONG).show()
        }

        render()
    }

    private fun bindPrayer() {
        val titles = resources.getStringArray(R.array.prayer_titles)
        val n = target
        tvTitle.text = getString(R.string.prayer_title_format, titles[CounterState.prayerIndex])
        tvSubtitle.text = if (n == 2) getString(R.string.rakaatan) else getString(R.string.rakaat_n, n)
    }

    /** After a prayer is finished: start the next one in the list order. */
    private fun startNextPrayer() {
        val count = resources.getIntArray(R.array.prayer_rakaat).size
        CounterState.start((CounterState.prayerIndex + 1) % count)
        tvCount.text = "1"
        bindPrayer()
        render()
    }

    private fun enterFullScreen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    override fun onStart() {
        super.onStart()
        updateSensorRegistration()
    }

    override fun onStop() {
        super.onStop()
        sensorManager.unregisterListener(this)
        releaseWakeLock()
    }

    override fun onDestroy() {
        super.onDestroy()
        uiHandler.removeCallbacks(hideTashahhud)
        toneGenerator?.release()
        toneGenerator = null
    }

    // ---------------------------------------------------------------- sensor

    private fun updateSensorRegistration() {
        sensorManager.unregisterListener(this)
        releaseWakeLock()
        if (proximityMode && proximitySensor != null) {
            gotFirstEvent = false
            wasNear = false
            sensorManager.registerListener(
                this, proximitySensor, SensorManager.SENSOR_DELAY_NORMAL
            )
            proximityWakeLock?.let { if (!it.isHeld) it.acquire() }
        }
    }

    private fun releaseWakeLock() {
        proximityWakeLock?.let { if (it.isHeld) it.release() }
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (!proximityMode || event.sensor.type != Sensor.TYPE_PROXIMITY) return

        val maxRange = proximitySensor?.maximumRange ?: 5f
        val near = event.values[0] < maxRange

        val now = SystemClock.elapsedRealtime()

        // The first event only tells us the current state, so we don't count it.
        if (!gotFirstEvent) {
            gotFirstEvent = true
            wasNear = near
            nearStart = now
            nearIgnored = true
            return
        }

        if (near && !wasNear) {
            nearStart = now
            // A new "near" right after a "far" is sensor flicker or hand movement, not a new sujood.
            nearIgnored = now - lastFarTime < REENTRY_MS
        } else if (!near && wasNear) {
            lastFarTime = now
            // Count the sujood when the head rises, only if it stayed near long enough.
            // The screen is off while the head is down, so nothing is lost by counting here.
            if (!nearIgnored && now - nearStart >= HOLD_MS) {
                onSujood()
                onRise()
            }
        }
        wasNear = near
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    // ---------------------------------------------------------------- counting

    /**
     * A new sujood started (head near the sensor, or a tap in touch mode).
     * The rak'ah number only changes here, when the NEXT rak'ah's first sujood begins.
     */
    private fun onSujood() {
        if (finished) return
        val s = CounterState
        if (s.sujood >= 2) {
            s.rakaa++
            s.sujood = 1
        } else {
            s.sujood++
        }
        s.signaled = false
        if (HapticSettings.enabled(this, "counter")) vibrateMs(40)
        render()
    }

    /** The head moved away after the second sujood: the rak'ah is done, give feedback once. */
    private fun onRise() {
        val s = CounterState
        if (s.sujood == 2 && !s.signaled) {
            s.signaled = true
            rakaaFeedback()
        }
    }

    private fun onTouchTap() {
        onSujood()
        if (CounterState.sujood == 2 && !CounterState.signaled) {
            CounterState.signaled = true
            rakaaFeedback()
        }
    }

    private fun rakaaFeedback() {
        if (finished) {
            if (HapticSettings.enabled(this, "counter")) vibrateMs(600)
            beep(400)
        } else {
            if (HapticSettings.enabled(this, "counter")) vibrateMs(120)
            beep(120)
        }
    }

    private fun undo() {
        val s = CounterState
        if (s.sujood > 0) {
            s.sujood--
        } else if (s.rakaa > 1) {
            s.rakaa--
            s.sujood = 2
        }
        s.signaled = s.sujood == 2
        render()
    }

    private fun resetCount() {
        CounterState.reset()
        render()
    }

    private fun render() {
        val s = CounterState
        btnTouch.visibility = if (proximityMode) View.GONE else View.VISIBLE
        btnTouch.isEnabled = !finished

        val newCount = s.rakaa.toString()
        if (tvCount.text.toString() != newCount) {
            tvCount.text = newCount
            tvCount.pop()
        }

        val completed = if (s.sujood >= 2) s.rakaa else s.rakaa - 1
        progressRakaat.max = target
        progressRakaat.setProgressCompat(completed, true)

        tvStatus.text = if (finished) {
            getString(R.string.finished)
        } else {
            getString(R.string.out_of) + " " + target
        }
        tvDetail.text = getString(R.string.sujood_label) + " " + s.sujood

        updateTashahhud()
        llFinished.visibility = if (finished) View.VISIBLE else View.GONE
        CounterState.persist(this)
    }

    /**
     * "التشهد" after the 2nd sujood of the 2nd rak'ah, "التشهد والتسليم" after the last rak'ah.
     * It hides itself after 20 seconds.
     */
    private fun updateTashahhud() {
        val s = CounterState
        val key = when {
            s.sujood >= 2 && s.rakaa >= target -> "end${s.rakaa}"
            s.sujood >= 2 && s.rakaa == 2 -> "t2"
            else -> ""
        }
        if (key.isEmpty()) {
            uiHandler.removeCallbacks(hideTashahhud)
            tashahhudKey = ""
            tashahhudDismissed = ""
            tvTashahhud.visibility = View.INVISIBLE
        } else if (key != tashahhudKey) {
            tashahhudKey = key
            tashahhudDismissed = ""
            tvTashahhud.setText(if (key == "t2") R.string.tashahhud else R.string.tashahhud_taslim)
            tvTashahhud.visibility = View.VISIBLE
            uiHandler.removeCallbacks(hideTashahhud)
            uiHandler.postDelayed(hideTashahhud, TASHAHHUD_MS)
        } else {
            tvTashahhud.visibility = if (key == tashahhudDismissed) View.INVISIBLE else View.VISIBLE
        }
    }

    // ---------------------------------------------------------------- settings sheet

    private fun showSettingsSheet() {
        val dialog = BottomSheetDialog(this)
        val sheet = layoutInflater.inflate(R.layout.sheet_counter_settings, null)

        val toggleMode = sheet.findViewById<MaterialButtonToggleGroup>(R.id.toggleMode)
        val btnSheetProximity = sheet.findViewById<MaterialButton>(R.id.btnSheetProximity)
        val tvModeDesc = sheet.findViewById<TextView>(R.id.tvModeDesc)
        val toggleSound = sheet.findViewById<MaterialButtonToggleGroup>(R.id.toggleSound)

        fun updateDesc() {
            tvModeDesc.setText(if (proximityMode) R.string.mode_desc_proximity else R.string.mode_desc_touch)
        }

        if (proximitySensor == null) btnSheetProximity.isEnabled = false

        toggleMode.check(if (proximityMode) R.id.btnSheetProximity else R.id.btnSheetTouch)
        updateDesc()
        toggleMode.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            proximityMode = checkedId == R.id.btnSheetProximity
            prefs.edit().putBoolean("counter_proximity", proximityMode).apply()
            updateSensorRegistration()
            updateDesc()
            render()
        }

        toggleSound.check(if (soundOn) R.id.btnSoundOn else R.id.btnSoundOff)
        toggleSound.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            soundOn = checkedId == R.id.btnSoundOn
            prefs.edit().putBoolean("counter_sound", soundOn).apply()
        }

        sheet.findViewById<View>(R.id.btnSheetUndo).setOnClickListener { undo() }
        sheet.findViewById<View>(R.id.btnSheetReset).setOnClickListener {
            resetCount()
            dialog.dismiss()
        }

        dialog.setContentView(sheet)
        dialog.behavior.skipCollapsed = true
        dialog.behavior.state = com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED
        dialog.show()
    }

    private fun beep(ms: Int) {
        if (!soundOn) return
        try {
            if (toneGenerator == null) {
                toneGenerator = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 80)
            }
            toneGenerator?.startTone(ToneGenerator.TONE_PROP_BEEP, ms)
        } catch (_: Exception) {
        }
    }

    companion object {
        /** "التشهد" label stays this long on screen. */
        private const val TASHAHHUD_MS = 20_000L

        /** The head must stay near the sensor at least this long to count as a sujood. */
        private const val HOLD_MS = 400L

        /** A "near" that starts less than this after a "far" is ignored (flicker). */
        private const val REENTRY_MS = 800L
    }
}
