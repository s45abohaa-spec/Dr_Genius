package com.drgenius.pomodoro

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.util.Locale
import java.util.TimeZone

private val NAVY = 0xFF0D1B2A.toInt()
private val CARD = 0xFF1B2B3F.toInt()
private val GOLD = 0xFFE9B949.toInt()
private val TEAL = 0xFF2EC4B6.toInt()
private val BLUE = 0xFF5FA8FF.toInt()
private val RED = 0xFFFF6B6B.toInt()
private val MUTED = 0xFF9FB3C8.toInt()
private const val W = -2
private const val M = -1

class MainActivity : Activity() {
    private lateinit var content: FrameLayout
    private val navButtons = ArrayList<TextView>()
    private val handler = Handler(Looper.getMainLooper())
    private var tab = 0
    private var statsPeriod = 1
    private var askedExact = false

    private var timerView: TimerView? = null
    private var phaseLabel: TextView? = null
    private var mainBtn: Button? = null
    private var goalLabel: TextView? = null

    private val tick = object : Runnable {
        override fun run() {
            Engine.complete(this@MainActivity)
            updateTimer()
            if (Store.running(this@MainActivity)) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            handler.postDelayed(this, 500)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = NAVY
        window.navigationBarColor = CARD
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(NAVY)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        content = FrameLayout(this)
        root.addView(content, LinearLayout.LayoutParams(M, 0, 1f))
        val nav = LinearLayout(this).apply { setBackgroundColor(CARD) }
        val names = listOf("⏱️ المؤقّت", "📊 الإحصائيات", "⚙️ المواد والإعدادات")
        names.forEachIndexed { i, n ->
            val t = tv(n, 13f, MUTED, true).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(14), 0, dp(14))
                setOnClickListener { show(i) }
            }
            navButtons.add(t)
            nav.addView(t, LinearLayout.LayoutParams(0, W, 1f))
        }
        root.addView(nav, LinearLayout.LayoutParams(M, W))
        setContentView(root)
        show(0)
    }

    override fun onResume() {
        super.onResume()
        handler.post(tick)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(tick)
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    // ---------- helpers ----------
    private fun tv(t: String, size: Float, color: Int = Color.WHITE, bold: Boolean = false) =
        TextView(this).apply {
            text = t
            textSize = size
            setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }

    private fun bg(color: Int, r: Int = 14) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(r).toFloat()
    }

    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = bg(CARD, 16)
        setPadding(dp(16), dp(14), dp(16), dp(14))
    }

    private fun lp(w: Int, h: Int, top: Int = 0) =
        LinearLayout.LayoutParams(w, h).apply { topMargin = dp(top) }

    private fun btn(t: String, fill: Int, txt: Int, onClick: () -> Unit) = Button(this).apply {
        text = t
        isAllCaps = false
        setTextColor(txt)
        background = bg(fill, 24)
        textSize = 16f
        setOnClickListener { onClick() }
    }

    private fun column() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(16), dp(16), dp(16))
    }

    private fun scroll(v: View) = ScrollView(this).apply { addView(v) }

    private fun field(h: String, value: String, number: Boolean) = EditText(this).apply {
        setText(value)
        setHint(h)
        setTextColor(Color.WHITE)
        setHintTextColor(MUTED)
        background = bg(NAVY, 10)
        setPadding(dp(12), dp(10), dp(12), dp(10))
        if (number) inputType = InputType.TYPE_CLASS_NUMBER
        setSingleLine()
    }

    private fun dayIdx(t: Long) = (t + TimeZone.getDefault().getOffset(t)) / 86_400_000L

    private fun show(i: Int) {
        tab = i
        timerView = null
        phaseLabel = null
        mainBtn = null
        goalLabel = null
        navButtons.forEachIndexed { k, t -> t.setTextColor(if (k == i) GOLD else MUTED) }
        content.removeAllViews()
        content.addView(
            when (i) {
                0 -> timerPage()
                1 -> statsPage()
                else -> settingsPage()
            }
        )
    }

    // ---------- timer ----------
    private fun phaseColor(p: Int) = when (p) {
        0 -> GOLD
        1 -> TEAL
        else -> BLUE
    }

    private fun phaseName(p: Int) = when (p) {
        0 -> "وقت التركيز"
        1 -> "استراحة قصيرة"
        else -> "استراحة طويلة"
    }

    private fun fmt(ms: Long): String {
        val s = (ms + 999) / 1000
        return String.format(Locale.US, "%02d:%02d", s / 60, s % 60)
    }

    private fun timerPage(): View {
        val col = column().apply { gravity = Gravity.CENTER_HORIZONTAL }
        phaseLabel = tv("", 20f, GOLD, true).apply { gravity = Gravity.CENTER }
        col.addView(phaseLabel, lp(W, W))
        timerView = TimerView(this)
        col.addView(timerView, lp(dp(280), dp(280), 12))

        val sel = Store.selectedSubject(this)
        val hs = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val row = LinearLayout(this)
        for (s in Store.subjects(this)) {
            val on = s.id == sel.id
            val chip = tv(s.name, 14f, if (on) NAVY else s.color, true).apply {
                background = bg(if (on) s.color else CARD, 20)
                setPadding(dp(14), dp(8), dp(14), dp(8))
                setOnClickListener {
                    Store.setSelected(this@MainActivity, s.id)
                    show(0)
                }
            }
            row.addView(chip, LinearLayout.LayoutParams(W, W).apply { marginEnd = dp(8) })
        }
        hs.addView(row)
        col.addView(hs, lp(M, W, 8))

        val br = LinearLayout(this).apply { gravity = Gravity.CENTER }
        mainBtn = btn("ابدأ", GOLD, NAVY) { onMain() }
        br.addView(mainBtn, LinearLayout.LayoutParams(0, dp(52), 2f).apply { setMargins(dp(4), 0, dp(4), 0) })
        br.addView(
            btn("تخطي", CARD, Color.WHITE) { Engine.skip(this@MainActivity); updateTimer() },
            LinearLayout.LayoutParams(0, dp(52), 1f).apply { setMargins(dp(4), 0, dp(4), 0) }
        )
        br.addView(
            btn("إعادة", CARD, Color.WHITE) { Engine.reset(this@MainActivity); updateTimer() },
            LinearLayout.LayoutParams(0, dp(52), 1f).apply { setMargins(dp(4), 0, dp(4), 0) }
        )
        col.addView(br, lp(M, W, 16))
        goalLabel = tv("", 15f, MUTED).apply { gravity = Gravity.CENTER }
        col.addView(goalLabel, lp(M, W, 16))
        updateTimer()
        return scroll(col)
    }

    private fun onMain() {
        if (Store.running(this)) Engine.pause(this)
        else {
            ensurePerms()
            Engine.start(this)
        }
        updateTimer()
    }

    private fun ensurePerms() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 7)
        if (Build.VERSION.SDK_INT >= 31 && !askedExact) {
            val am = getSystemService(ALARM_SERVICE) as AlarmManager
            if (!am.canScheduleExactAlarms()) {
                askedExact = true
                Toast.makeText(this, "اسمح بالمنبّهات الدقيقة لينتهي المؤقّت في موعده", Toast.LENGTH_LONG).show()
                try {
                    startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")))
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun updateTimer() {
        val tvw = timerView ?: return
        val ph = Store.phase(this)
        val rem = Engine.remaining(this)
        val total = maxOf(1L, Engine.phaseMs(this, ph))
        tvw.progress = 1f - rem.toFloat() / total
        tvw.arcColor = phaseColor(ph)
        tvw.timeText = fmt(rem)
        tvw.subText = if (ph == 0) "جلسة ${Store.cycle(this) + 1} من 4" else "ارتاح شوية"
        tvw.invalidate()
        phaseLabel?.text = phaseName(ph)
        phaseLabel?.setTextColor(phaseColor(ph))
        val running = Store.running(this)
        mainBtn?.text = if (running) "إيقاف مؤقت" else if (rem < total) "استكمال" else "ابدأ"
        mainBtn?.background = bg(if (running) RED else phaseColor(ph), 24)
        val today = dayIdx(System.currentTimeMillis())
        val n = Store.sessions(this).count { dayIdx(it.end) == today }
        goalLabel?.text = "جلسات اليوم: $n / ${Store.goal(this)}"
    }

    // ---------- stats ----------
    private fun statCard(big: String, small: String) = card().apply {
        addView(tv(big, 22f, GOLD, true).apply { gravity = Gravity.CENTER }, lp(M, W))
        addView(tv(small, 13f, MUTED).apply { gravity = Gravity.CENTER }, lp(M, W, 2))
    }

    private fun barRow(name: String, color: Int, sec: Long, max: Long): View {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val head = LinearLayout(this)
        head.addView(tv(name, 14f), LinearLayout.LayoutParams(0, W, 1f))
        head.addView(tv(fmtDur(sec), 14f, color, true))
        box.addView(head, lp(M, W))
        val pct = maxOf(3, (sec * 100 / maxOf(1L, max)).toInt())
        val bar = LinearLayout(this).apply {
            weightSum = 100f
            background = bg(NAVY, 6)
        }
        bar.addView(View(this).apply { background = bg(color, 6) }, LinearLayout.LayoutParams(0, dp(10), pct.toFloat()))
        bar.addView(View(this), LinearLayout.LayoutParams(0, dp(10), (100 - pct).toFloat()))
        box.addView(bar, lp(M, W, 4))
        return box
    }

    private fun statsPage(): View {
        val col = column()
        val all = Store.sessions(this)
        val today = dayIdx(System.currentTimeMillis())
        val days = all.map { dayIdx(it.end) }.toSet()
        var streak = 0
        var d = if (days.contains(today)) today else today - 1
        while (days.contains(d)) {
            streak++
            d--
        }
        val todayCount = all.count { dayIdx(it.end) == today }

        val top = LinearLayout(this)
        top.addView(statCard("🔥 $streak", "أيام متتالية"), LinearLayout.LayoutParams(0, W, 1f).apply { marginEnd = dp(6) })
        top.addView(
            statCard("🍅 $todayCount / ${Store.goal(this)}", "جلسات اليوم"),
            LinearLayout.LayoutParams(0, W, 1f).apply { marginStart = dp(6) }
        )
        col.addView(top, lp(M, W))

        val labels = listOf("اليوم", "7 أيام", "30 يوم")
        val ranges = listOf(0, 6, 29)
        val chips = LinearLayout(this).apply { gravity = Gravity.CENTER }
        labels.forEachIndexed { i, l ->
            val on = i == statsPeriod
            chips.addView(
                tv(l, 14f, if (on) NAVY else Color.WHITE, true).apply {
                    gravity = Gravity.CENTER
                    background = bg(if (on) GOLD else CARD, 20)
                    setPadding(dp(16), dp(8), dp(16), dp(8))
                    setOnClickListener {
                        statsPeriod = i
                        show(1)
                    }
                },
                LinearLayout.LayoutParams(0, W, 1f).apply { setMargins(dp(4), 0, dp(4), 0) }
            )
        }
        col.addView(chips, lp(M, W, 16))

        val lo = today - ranges[statsPeriod]
        val inRange = all.filter { dayIdx(it.end) >= lo }
        val totalSec = inRange.sumOf { it.sec.toLong() }
        val sum = card()
        sum.addView(tv(fmtDur(totalSec), 28f, GOLD, true).apply { gravity = Gravity.CENTER }, lp(M, W))
        sum.addView(tv("${inRange.size} جلسة تركيز", 14f, MUTED).apply { gravity = Gravity.CENTER }, lp(M, W, 2))
        col.addView(sum, lp(M, W, 12))

        val bySubj = card()
        bySubj.addView(tv("حسب المادة", 16f, Color.WHITE, true), lp(M, W))
        if (inRange.isEmpty()) {
            bySubj.addView(tv("لا توجد جلسات في هذه الفترة", 14f, MUTED), lp(M, W, 8))
        } else {
            val known = Store.subjects(this).associateBy { it.id }
            val sums = inRange.groupBy { it.subj }.mapValues { e -> e.value.sumOf { it.sec.toLong() } }
                .toList().sortedByDescending { it.second }
            val max = sums.first().second
            for ((id, sec) in sums) {
                val s = known[id]
                bySubj.addView(barRow(s?.name ?: "مادة محذوفة", s?.color ?: MUTED, sec, max), lp(M, W, 12))
            }
        }
        col.addView(bySubj, lp(M, W, 12))

        val week = card()
        week.addView(tv("آخر 7 أيام (بالدقائق)", 16f, Color.WHITE, true), lp(M, W))
        val bars = BarsView(this)
        val names = arrayOf("الأحد", "الإثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت")
        for (i in 0 until 7) {
            val day = today - 6 + i
            bars.values[i] = all.filter { dayIdx(it.end) == day }.sumOf { it.sec.toLong() }
            bars.labels[i] = names[((day + 4) % 7).toInt()]
        }
        week.addView(bars, lp(M, dp(170), 8))
        col.addView(week, lp(M, W, 12))
        return scroll(col)
    }

    // ---------- settings ----------
    private fun settingsPage(): View {
        val col = column()

        val sc = card()
        sc.addView(tv("المواد", 18f, GOLD, true), lp(M, W))
        val list = Store.subjects(this)
        for (s in list) {
            val r = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            r.addView(tv("● ${s.name}", 16f, s.color, true), LinearLayout.LayoutParams(0, W, 1f))
            r.addView(tv("حذف", 14f, RED, true).apply {
                setPadding(dp(12), dp(8), dp(12), dp(8))
                setOnClickListener {
                    Store.saveSubjects(this@MainActivity, list.filter { it.id != s.id })
                    show(2)
                }
            })
            sc.addView(r, lp(M, W, 6))
        }
        val nameField = field("اسم مادة جديدة (تشريح، باثولوجي...)", "", false)
        sc.addView(nameField, lp(M, W, 12))
        sc.addView(btn("إضافة مادة", TEAL, NAVY) {
            val n = nameField.text.toString().trim()
            if (n.isNotEmpty()) {
                val color = Store.palette[list.size % Store.palette.size]
                Store.saveSubjects(this@MainActivity, list + Subject(System.currentTimeMillis().toString(), n, color))
                show(2)
            }
        }, lp(M, dp(48), 8))
        col.addView(sc, lp(M, W))

        val dc = card()
        dc.addView(tv("المدد (بالدقائق)", 18f, GOLD, true), lp(M, W))
        fun row(label: String, value: Int): EditText {
            val r = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            r.addView(tv(label, 15f), LinearLayout.LayoutParams(0, W, 1f))
            val f = field("", value.toString(), true).apply { gravity = Gravity.CENTER }
            r.addView(f, LinearLayout.LayoutParams(dp(90), W))
            dc.addView(r, lp(M, W, 10))
            return f
        }
        val fFocus = row("جلسة التركيز", Store.focusMin(this))
        val fShort = row("الاستراحة القصيرة", Store.shortMin(this))
        val fLong = row("الاستراحة الطويلة (بعد 4 جلسات)", Store.longMin(this))
        val fGoal = row("الهدف اليومي (جلسات)", Store.goal(this))
        dc.addView(btn("حفظ", GOLD, NAVY) {
            val f = fFocus.text.toString().toIntOrNull()?.coerceIn(1, 180) ?: 25
            val s = fShort.text.toString().toIntOrNull()?.coerceIn(1, 60) ?: 5
            val l = fLong.text.toString().toIntOrNull()?.coerceIn(1, 90) ?: 15
            val g = fGoal.text.toString().toIntOrNull()?.coerceIn(1, 30) ?: 8
            Store.saveSettings(this@MainActivity, f, s, l, g)
            Toast.makeText(this@MainActivity, "تم الحفظ", Toast.LENGTH_SHORT).show()
            show(2)
        }, lp(M, dp(48), 14))
        col.addView(dc, lp(M, W, 12))

        col.addView(btn("إعدادات البطارية (عشان التنبيه ما يتأخرش)", CARD, Color.WHITE) {
            try {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            } catch (_: Exception) {
            }
        }, lp(M, dp(48), 12))
        return scroll(col)
    }
}
