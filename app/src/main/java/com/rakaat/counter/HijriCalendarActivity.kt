package com.rakaat.counter

import android.os.Bundle
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AlertDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.color.MaterialColors
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

class HijriCalendarActivity : AppCompatActivity() {
    private var year = 1448
    private var month = 1
    private var selected = 1
    private lateinit var root: LinearLayout
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val tick = object : Runnable { override fun run() { render(); HijriCalendar.refresh(this@HijriCalendarActivity) { if (!isFinishing && !isDestroyed) render() }; handler.postDelayed(this, 60000L) } }
    private val ar = Locale("ar", "LB")
    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
    private fun color(attr: Int) = MaterialColors.getColor(root, attr)
    private fun text(s: String, size: Float = 16f) = TextView(this).apply {
        text = s; textSize = size; gravity = Gravity.CENTER
        setTextColor(color(com.google.android.material.R.attr.colorOnSurface))
        setPadding(dp(4),dp(6),dp(4),dp(6))
    }
    private fun button(s: String, action: () -> Unit) = MaterialButton(this).apply {
        text = s
        setAllCaps(false)
        minWidth = 0
        setOnClickListener { action() }
    }
    /** Three navigation buttons must fit even with larger system/pixel fonts. */
    private fun navButton(s: String, action: () -> Unit) = button(s, action).apply {
        textSize = 14f
        setPadding(dp(2), 0, dp(2), 0)
        minHeight = dp(48)
    }
    private fun row() = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
    private fun addWeighted(r: LinearLayout, v: View) { r.addView(v, LinearLayout.LayoutParams(0, -2, 1f)) }
    override fun onCreate(savedInstanceState: Bundle?) {
        Themes.apply(this); super.onCreate(savedInstanceState)
        val current = HijriCalendar.currentMonth(this)
        year = savedInstanceState?.getInt("year") ?: current.first
        month = savedInstanceState?.getInt("month") ?: current.second
        selected = savedInstanceState?.getInt("day") ?: todayDay()
        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutDirection = View.LAYOUT_DIRECTION_RTL; setPadding(dp(12),dp(12),dp(12),dp(20)) }
        setContentView(ScrollView(this).apply { addView(root) })
        render()
        HijriCalendar.refresh(this) { if (!isFinishing && !isDestroyed) render() }
    }
    override fun onSaveInstanceState(outState: Bundle) { outState.putInt("year",year); outState.putInt("month",month); outState.putInt("day",selected); super.onSaveInstanceState(outState) }
    override fun onResume() { super.onResume(); handler.removeCallbacks(tick); handler.post(tick) }
    override fun onPause() { handler.removeCallbacks(tick); super.onPause() }
    private fun todayDay(): Int { val m = HijriCalendar.calendarMonth(this,year,month); return (HijriCalendar.today(this).toEpochDay()-m.start.toEpochDay()+1).toInt().coerceIn(1,m.days) }
    private fun move(delta: Int) { val index=year*12+month-1+delta; val y=index/12; val c=HijriCalendar.currentMonth(this); if(index < c.first*12+c.second-1 || y > 1599) return; year=y; month=index%12+1; selected=1; render() }
    private fun chooseYear() {
        val c=HijriCalendar.currentMonth(this)
        val years=(c.first..1599).map { it.toString() }.toTypedArray()
        AlertDialog.Builder(this).setTitle("اختر السنة الهجرية").setSingleChoiceItems(years,year-c.first) { d,i -> year=c.first+i; month=if(year==c.first) maxOf(month,c.second) else month; selected=1; d.dismiss(); render() }.setNegativeButton("إلغاء",null).show()
    }
    private fun civil(d: LocalDate) = d.format(DateTimeFormatter.ofPattern("EEEE، d MMMM uuuu",ar))
    private fun render() {
        val current=HijriCalendar.currentMonth(this)
        if(year*12+month < current.first*12+current.second) { year=current.first; month=current.second; selected=todayDay() }
        root.removeAllViews()
        val data=HijriCalendar.calendarMonth(this,year,month)
        selected=selected.coerceIn(1,data.days)
        val today=HijriCalendar.today(this)
        // A compact, flexible header instead of two forced half-width controls.
        val header = row()
        header.addView(navButton("رجوع") { finish() }, LinearLayout.LayoutParams(dp(76), dp(48)))
        header.addView(text("التقويم الهجري", 19f).apply {
            setTypeface(null, Typeface.BOLD)
            maxLines = 2
        }, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(navButton("المصدر") {
            val source = when (MarjaSettings.id(this)) {
                "sistani" -> "موقع السيد السيستاني – النجف، العراق"
                "khamenei" -> "شبكة المعارف – بيروت، لبنان"
                "fadlallah" -> "بينات – لبنان"
                else -> "تقويم حسابي تقديري"
            }
            AlertDialog.Builder(this).setMessage(source).setPositiveButton("حسناً", null).show()
        }, LinearLayout.LayoutParams(dp(82), dp(48)))
        root.addView(header)
        root.addView(text(MarjaSettings.label(this), 14f))

        val nav = row()
        addWeighted(nav, navButton("السابق") { move(-1) }.apply {
            isEnabled = year * 12 + month > current.first * 12 + current.second
        })
        addWeighted(nav, navButton("$year هـ") { chooseYear() })
        addWeighted(nav, navButton("التالي") { move(1) })
        root.addView(nav)

        val monthHeader = row()
        monthHeader.addView(text(HijriCalendar.monthName(month), 21f).apply {
            setTypeface(null, Typeface.BOLD)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        monthHeader.addView(navButton("اليوم") {
            val c = HijriCalendar.currentMonth(this)
            year = c.first; month = c.second; selected = todayDay(); render()
        }, LinearLayout.LayoutParams(dp(78), dp(48)))
        root.addView(monthHeader)
        if (!data.verified) root.addView(text("تقويم تقريبي – بانتظار إعلان الهلال", 13f))
        val days=row(); listOf("أحد","إثن","ثلا","أرب","خمي","جمع","سبت").forEach { addWeighted(days,text(it,12f)) }; root.addView(days)
        val offset=data.start.dayOfWeek.value%7
        val primary=color(com.google.android.material.R.attr.colorPrimary)
        val onPrimary=color(com.google.android.material.R.attr.colorOnPrimary)
        val surface=color(com.google.android.material.R.attr.colorSurface)
        for(w in 0..5) {
            val r=row()
            for(i in 0..6) {
                val day=w*7+i-offset+1
                val valid=day in 1..data.days
                val date=data.start.plusDays((day-1).toLong())
                val provisional = !data.verified || (day == 30 && (data.lastObserved == null || data.lastObserved.isBefore(date)))
                val cell=text(if(valid) "$day${if(provisional) "*" else ""}\n${date.dayOfMonth}/${date.monthValue}${if(HijriEvents.events(month,day).isNotEmpty()) " •" else ""}" else "",13f)
                cell.minHeight=dp(60)
                if(valid) {
                    if (PixelUi.isEnabled(this)) {
                        cell.background=PixelUi.frame(cell, true, active=day==selected)
                        cell.setTag(R.id.pixel_skip_decoration,true)
                    } else {
                        cell.background=GradientDrawable().apply { cornerRadius=dp(9).toFloat(); setColor(if(day==selected) primary else surface); if(date==today) setStroke(dp(2),primary) }
                    }
                    if(day==selected) cell.setTextColor(onPrimary)
                    cell.contentDescription="$day ${HijriCalendar.monthName(month)}، ${civil(date)}${if(provisional) " تقديري" else ""}"
                    cell.setOnClickListener { selected=day; render() }
                }
                r.addView(cell,LinearLayout.LayoutParams(0,dp(64),1f).apply { setMargins(dp(1),dp(1),dp(1),dp(1)) })
            }
            if ((w * 7 - offset + 1) <= data.days) root.addView(r)
        }
        if (!data.verified || (data.lastObserved == null || data.lastObserved.isBefore(data.start.plusDays(29)))) {
            root.addView(text(if (data.verified) "* اليوم الثلاثون ينتظر تأكيد بداية الشهر التالي" else "* تواريخ هذا الشهر تقديرية حتى إعلان الهلال",12f))
        }
        // Selected-day details sit immediately below the month grid, in one cohesive surface.
        val date = data.start.plusDays((selected - 1).toLong())
        val details = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(10))
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(surface)
                setStroke(dp(1), color(com.google.android.material.R.attr.colorOutline))
            }
        }
        root.addView(details, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        details.addView(text("$selected ${HijriCalendar.monthName(month)} $year هـ", 20f).apply {
            setTypeface(null, Typeface.BOLD)
        })
        details.addView(text(civil(date)))
        if (!data.verified || (selected == 30 && (data.lastObserved == null || data.lastObserved.isBefore(date)))) {
            details.addView(text("هذا التاريخ تقديري، وقد يتغير عند تحديث الهلال.", 13f))
        }
        val events = HijriEvents.events(month, selected)
        details.addView(text(if (events.isEmpty()) "لا توجد مناسبة مدرجة لهذا اليوم" else events.joinToString("\n"), 16f))
        details.addView(text("المناسبات من التقويم الشيعي المتداول؛ بعض تواريخها محل اختلاف الروايات. اختيار المرجع يغيّر مطابقتها للتاريخ الميلادي.", 12f))
        PixelUi.applyTo(root)
    }
}
