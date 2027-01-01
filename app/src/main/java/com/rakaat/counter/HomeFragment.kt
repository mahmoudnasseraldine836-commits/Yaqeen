package com.rakaat.counter

import android.Manifest
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.fragment.app.Fragment
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.textfield.MaterialAutoCompleteTextView
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class HomeFragment : Fragment(R.layout.fragment_home) {

    private lateinit var prefs: SharedPreferences
    private lateinit var tvDate: TextView
    private lateinit var tvNextName: TextView
    private lateinit var tvNextTime: TextView
    private lateinit var tvCountdown: TextView
    private lateinit var tvLocation: TextView
    private lateinit var btnLocation: MaterialButton
    private lateinit var btnAdvanced: MaterialButton
    private lateinit var actMethod: MaterialAutoCompleteTextView
    private lateinit var llTimes: LinearLayout

    private var nextTargetMillis = 0L

    // The calendar day the list was built for (year * 1000 + day of year), to refresh at 00:00.
    private var shownDay = -1

    private val handler = Handler(Looper.getMainLooper())
    private var lastHijriCheck = 0L
    private val ticker = object : Runnable {
        override fun run() {
            tick()
            val now = android.os.SystemClock.elapsedRealtime()
            if (now - lastHijriCheck >= 60_000L) {
                lastHijriCheck = now
                HijriCalendar.refresh(requireContext()) { if (view != null && isAdded) renderDate() }
            }
            handler.postDelayed(this, 1000L)
        }
    }

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        if (result.values.any { it }) {
            fetchLocation(silent = false)
        } else {
            toast(R.string.location_denied)
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        prefs = PrayerSchedule.prefs(requireContext())
        tvDate = view.findViewById(R.id.tvDate)
        tvDate.setOnClickListener { startActivity(android.content.Intent(requireContext(), HijriCalendarActivity::class.java)) }
        tvNextName = view.findViewById(R.id.tvNextName)
        tvNextTime = view.findViewById(R.id.tvNextTime)
        tvCountdown = view.findViewById(R.id.tvCountdown)
        tvLocation = view.findViewById(R.id.tvLocation)
        btnLocation = view.findViewById(R.id.btnLocation)
        btnAdvanced = view.findViewById(R.id.btnAdvanced)
        actMethod = view.findViewById(R.id.actMethod)
        llTimes = view.findViewById(R.id.llTimes)

        setupMethodDropdown()
        view.findViewById<View>(R.id.tileCounter).setOnClickListener { (activity as? MainActivity)?.navigateTo(R.id.nav_counter) }
        view.findViewById<View>(R.id.tileTasbeeh).setOnClickListener { (activity as? MainActivity)?.navigateTo(R.id.nav_tasbeeh) }
        view.findViewById<View>(R.id.tileDuas).setOnClickListener { (activity as? MainActivity)?.navigateTo(R.id.nav_duas) }
        view.findViewById<View>(R.id.tileQuran).setOnClickListener { (activity as? MainActivity)?.navigateTo(R.id.nav_quran) }
        btnLocation.setOnClickListener { fetchLocation(silent = false) }
        btnAdvanced.setOnClickListener { showCalcSheet() }

        renderLocation()
        renderTimes()
        maybeAutoLocate()
    }

    override fun onStart() {
        super.onStart()
        handler.post(ticker)
        HijriCalendar.refresh(requireContext()) {
            if (view != null && isAdded) renderDate()
        }
    }

    override fun onStop() {
        super.onStop()
        handler.removeCallbacks(ticker)
    }

    // ---------------------------------------------------------------- calculation settings

    private fun setupMethodDropdown() {
        val names = resources.getStringArray(R.array.calc_methods)
        // Some devices filter the list by the text already in the field, which showed a single
        // method. This adapter always shows every method.
        actMethod.setAdapter(AllItemsAdapter(requireContext(), names.toList()))
        showMethodName()
        actMethod.setOnItemClickListener { _, _, position, _ ->
            if (position == PrayerSchedule.METHOD_CUSTOM) seedCustomFromCurrent()
            prefs.edit().putInt("method", position).apply()
            onCalcChanged()
        }
    }

    private fun showMethodName() {
        val names = resources.getStringArray(R.array.calc_methods)
        val method = PrayerSchedule.load(requireContext()).method.coerceIn(0, names.size - 1)
        actMethod.setText(names[method], false)
    }

    /** Copies the angles that are active now into the "custom" slot (first time only, or when forced). */
    private fun seedCustomFromCurrent(force: Boolean = false) {
        if (!force && prefs.contains("c_fajr")) return
        val cfg = PrayerSchedule.load(requireContext()).config
        prefs.edit()
            .putString("c_fajr", cfg.fajrAngle.toString())
            .putString("c_maghrib", cfg.maghribAngle.toString())
            .putString("c_isha", cfg.ishaAngle.toString())
            .putInt("c_mid_shift", cfg.midnightShiftMin)
            .putInt("midnight_mode", if (cfg.midnightFromSunrise) 1 else 0)
            .apply()
    }

    private fun onCalcChanged() {
        renderTimes()
        context?.let { PrayerWidgetProvider.refreshAll(it) }
    }

    private fun showCalcSheet() {
        val ctx = requireContext()
        val dialog = BottomSheetDialog(ctx)
        val sheet = layoutInflater.inflate(R.layout.sheet_calc, null)
        val llAngles = sheet.findViewById<LinearLayout>(R.id.llAngles)
        val llAdjust = sheet.findViewById<LinearLayout>(R.id.llAdjust)
        val toggleMidnight = sheet.findViewById<MaterialButtonToggleGroup>(R.id.toggleMidnight)
        val btnResetCalc = sheet.findViewById<MaterialButton>(R.id.btnResetCalc)

        // Angles: editing any of them switches to the "custom" method.
        fun changeAngle(key: String, delta: Double, min: Double, max: Double, read: (CalcConfig) -> Double) {
            val s = PrayerSchedule.load(ctx)
            if (s.method != PrayerSchedule.METHOD_CUSTOM) {
                seedCustomFromCurrent(force = true)
                prefs.edit().putInt("method", PrayerSchedule.METHOD_CUSTOM).apply()
                showMethodName()
            }
            val current = read(PrayerSchedule.load(ctx).config)
            val updated = Math.round((current + delta) * 10.0) / 10.0
            prefs.edit().putString(key, updated.coerceIn(min, max).toString()).apply()
            onCalcChanged()
        }

        fun angleText(v: Double) = String.format(Locale.US, "%.1f°", v)

        addStepper(
            llAngles, getString(R.string.angle_fajr),
            { angleText(PrayerSchedule.load(ctx).config.fajrAngle) }
        ) { dir -> changeAngle("c_fajr", dir * 0.5, 10.0, 22.0) { it.fajrAngle } }

        addStepper(
            llAngles, getString(R.string.angle_maghrib),
            { angleText(PrayerSchedule.load(ctx).config.maghribAngle) }
        ) { dir -> changeAngle("c_maghrib", dir * 0.1, 0.0, 8.0) { it.maghribAngle } }

        addStepper(
            llAngles, getString(R.string.angle_isha),
            { angleText(PrayerSchedule.load(ctx).config.ishaAngle) }
        ) { dir -> changeAngle("c_isha", dir * 0.5, 8.0, 20.0) { it.ishaAngle } }

        // Midnight definition
        toggleMidnight.check(
            if (prefs.getInt("midnight_mode", 0) == 1) R.id.btnMidSunrise else R.id.btnMidFajr
        )
        // The Lebanese preset has its own fixed midnight rule, so the toggle is locked for it.
        val lockMidnight = PrayerSchedule.load(ctx).method == PrayerSchedule.METHOD_LEBANON
        for (i in 0 until toggleMidnight.childCount) toggleMidnight.getChildAt(i).isEnabled = !lockMidnight
        toggleMidnight.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            prefs.edit().putInt("midnight_mode", if (checkedId == R.id.btnMidSunrise) 1 else 0).apply()
            onCalcChanged()
        }

        // Minute adjustments for each time
        for (i in 0 until PrayerSchedule.EV_COUNT) {
            addStepper(
                llAdjust, getString(PrayerSchedule.NAME_RES[i]),
                {
                    val v = prefs.getInt("adj_$i", 0)
                    if (v > 0) "+$v" else v.toString()
                }
            ) { dir ->
                val v = (prefs.getInt("adj_$i", 0) + dir).coerceIn(-30, 30)
                prefs.edit().putInt("adj_$i", v).apply()
                onCalcChanged()
            }
        }

        btnResetCalc.setOnClickListener {
            val e = prefs.edit()
            for (k in listOf("c_fajr", "c_maghrib", "c_isha", "c_mid_shift", "midnight_mode")) e.remove(k)
            for (i in 0 until PrayerSchedule.EV_COUNT) e.remove("adj_$i")
            e.putInt("method", PrayerSchedule.DEFAULT_METHOD)
            e.apply()
            showMethodName()
            onCalcChanged()
            dialog.dismiss()
        }

        dialog.setContentView(sheet)
        dialog.behavior.skipCollapsed = true
        dialog.behavior.state = com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED
        dialog.show()
    }

    private fun addStepper(
        container: LinearLayout,
        label: String,
        value: () -> String,
        onStep: (Int) -> Unit
    ) {
        val row = layoutInflater.inflate(R.layout.item_stepper, container, false)
        val tvValue = row.findViewById<TextView>(R.id.tvStepValue)
        row.findViewById<TextView>(R.id.tvStepLabel).text = label
        tvValue.text = value()
        row.findViewById<View>(R.id.btnStepMinus).setOnClickListener {
            onStep(-1)
            tvValue.text = value()
        }
        row.findViewById<View>(R.id.btnStepPlus).setOnClickListener {
            onStep(1)
            tvValue.text = value()
        }
        container.addView(row)
    }

    // ---------------------------------------------------------------- location

    private fun hasLocationPermission(): Boolean {
        val ctx = requireContext()
        return ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
    }

    private fun maybeAutoLocate() {
        if (hasLocationPermission()) {
            val saved = prefs.contains("lat")
            val last = prefs.getLong("loc_time", 0L)
            val stale = System.currentTimeMillis() - last > 6L * 3600L * 1000L
            if (!saved || stale) fetchLocation(silent = true)
        } else if (!prefs.getBoolean("asked", false)) {
            prefs.edit().putBoolean("asked", true).apply()
            permissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                    Manifest.permission.ACCESS_FINE_LOCATION
                )
            )
        }
    }

    private fun fetchLocation(silent: Boolean) {
        val ctx = context ?: return

        if (!hasLocationPermission()) {
            permissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                    Manifest.permission.ACCESS_FINE_LOCATION
                )
            )
            return
        }

        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        if (!LocationManagerCompat.isLocationEnabled(lm)) {
            if (!silent) toast(R.string.location_off)
            return
        }

        val fineGranted = ContextCompat.checkSelfPermission(
            ctx, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        val provider = when {
            lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
            fineGranted && lm.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
            else -> null
        }
        if (provider == null) {
            if (!silent) toast(R.string.location_off)
            return
        }

        if (!silent) tvLocation.setText(R.string.locating)

        // A typed null avoids the "overload resolution ambiguity" between the two
        // CancellationSignal classes that getCurrentLocation accepts.
        val noSignal: android.os.CancellationSignal? = null

        try {
            LocationManagerCompat.getCurrentLocation(
                lm, provider, noSignal, ContextCompat.getMainExecutor(ctx)
            ) { location ->
                if (!isAdded || view == null) return@getCurrentLocation
                if (location != null) {
                    onLocation(location.latitude, location.longitude)
                } else {
                    if (!silent) toast(R.string.location_failed)
                    renderLocation()
                }
            }
        } catch (e: SecurityException) {
            if (!silent) toast(R.string.location_denied)
            renderLocation()
        }
    }

    private fun onLocation(la: Double, lo: Double) {
        prefs.edit()
            .putString("lat", la.toString())
            .putString("lng", lo.toString())
            .putLong("loc_time", System.currentTimeMillis())
            .remove("place")
            .apply()
        renderLocation()
        onCalcChanged()
        lookupPlaceName(la, lo)
    }

    // Gets a readable city name in the background (needs the network; optional).
    private fun lookupPlaceName(la: Double, lo: Double) {
        val appContext = context?.applicationContext ?: return
        Thread {
            var name: String? = null
            try {
                if (Geocoder.isPresent()) {
                    @Suppress("DEPRECATION")
                    val list = Geocoder(appContext, Locale("ar")).getFromLocation(la, lo, 1)
                    val address = list?.firstOrNull()
                    name = address?.locality ?: address?.subAdminArea ?: address?.adminArea
                }
            } catch (_: Exception) {
            }
            val found = name
            if (found != null) {
                PrayerSchedule.prefs(appContext).edit().putString("place", found).apply()
                handler.post {
                    if (isAdded && view != null) renderLocation()
                }
            }
        }.start()
    }

    private fun renderLocation() {
        val s = PrayerSchedule.load(requireContext())
        tvLocation.text = when {
            s.place != null -> s.place
            s.hasLocation -> String.format(Locale.US, "%.2f°, %.2f°", s.lat, s.lng)
            else -> getString(R.string.location_default)
        }
    }

    // ---------------------------------------------------------------- times

    private fun renderTimes() {
        val ctx = requireContext()
        val now = Calendar.getInstance()
        shownDay = dayKey(now)
        renderDate()

        val settings = PrayerSchedule.load(ctx)
        val events = PrayerSchedule.eventsFor(settings, now)
        val next = PrayerSchedule.next(settings, now)
        nextTargetMillis = next?.targetMillis ?: 0L

        llTimes.removeAllViews()
        val inflater = LayoutInflater.from(ctx)
        for (ev in events) {
            val row = inflater.inflate(R.layout.item_prayer_time, llTimes, false)
            val name = row.findViewById<TextView>(R.id.tvName)
            val time = row.findViewById<TextView>(R.id.tvTime)
            name.setText(ev.nameRes)
            time.text = PrayerSchedule.format(ctx, ev.minutes)
            if (next != null && next.index == ev.index && ev.index != PrayerSchedule.IDX_MIDNIGHT) {
                row.setBackgroundResource(R.drawable.bg_row_active)
                val color = com.google.android.material.color.MaterialColors.getColor(ctx, com.google.android.material.R.attr.colorOnPrimaryContainer, 0)
                name.setTextColor(color)
                time.setTextColor(color)
            }
            llTimes.addView(row)
        }

        if (next != null) {
            tvNextName.setText(next.nameRes)
            tvNextTime.text = getString(R.string.next_at) + " " + PrayerSchedule.format(ctx, next.minutes)
        } else {
            tvNextName.text = "—"
            tvNextTime.text = ""
        }
        tick()
    }

    private fun renderDate() {
        val gregorian = westernDigits(SimpleDateFormat("EEEE، d MMMM yyyy", Locale("ar", "LB")).format(Calendar.getInstance().time))
        val text = gregorian + "\n" + HijriCalendar.label(requireContext())
        if (tvDate.text.toString() != text) tvDate.text = text
    }

    private fun dayKey(c: Calendar): Int = c.get(Calendar.YEAR) * 1000 + c.get(Calendar.DAY_OF_YEAR)

    private var rebuilding = false

    private fun tick() {
        // The date changed (after 00:00) or the prayer time was reached: rebuild the list for the new state.
        // `rebuilding` guards against renderTimes() -> tick() -> renderTimes() recursion.
        if (!rebuilding) {
            val dayChanged = shownDay != -1 && shownDay != dayKey(Calendar.getInstance())
            val reached = nextTargetMillis != 0L && nextTargetMillis <= System.currentTimeMillis()
            if (dayChanged || reached) {
                rebuilding = true
                try { renderTimes() } finally { rebuilding = false }
                return
            }
        }
        renderDate()
        if (nextTargetMillis == 0L) {
            tvCountdown.text = "--:--:--"
            return
        }
        // Round up so the last partial second shows 00:00:01 instead of 00:00:00.
        val left = ((nextTargetMillis - System.currentTimeMillis() + 999L) / 1000L).coerceAtLeast(0L)
        tvCountdown.text = String.format(
            Locale.US, "%02d:%02d:%02d", left / 3600, (left % 3600) / 60, left % 60
        )
    }

    private fun westernDigits(s: String): String {
        val sb = StringBuilder()
        for (c in s) {
            sb.append(if (c in '٠'..'٩') '0' + (c - '٠') else c)
        }
        return sb.toString()
    }

    private fun toast(res: Int) {
        context?.let { Toast.makeText(it, res, Toast.LENGTH_LONG).show() }
    }
}

/** Dropdown adapter that never filters, so all the items are always listed. */
class AllItemsAdapter(context: android.content.Context, private val items: List<String>) :
    ArrayAdapter<String>(context, android.R.layout.simple_dropdown_item_1line, items) {
    override fun getFilter(): android.widget.Filter = object : android.widget.Filter() {
        override fun performFiltering(constraint: CharSequence?): FilterResults =
            FilterResults().apply { values = items; count = items.size }

        override fun publishResults(constraint: CharSequence?, results: FilterResults?) {
            notifyDataSetChanged()
        }
    }
}
