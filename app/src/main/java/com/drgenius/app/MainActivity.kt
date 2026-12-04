package com.drgenius.app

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
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private val navy = Color.parseColor("#0D1B2A")
    private val gold = Color.parseColor("#E9B949")
    private val teal = Color.parseColor("#2EC4B6")
    private lateinit var status: TextView
    private lateinit var toggle: Button
    private val chips = mutableMapOf<Int, Button>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = navy
        window.navigationBarColor = navy

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(navy)
            setPadding(64, 64, 64, 64)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        root.addView(text("👁️", 72f, gold))
        root.addView(text("Dr. Genius", 32f, gold, bold = true))
        root.addView(text("تذكير دوري: ارمش بعينيك وانظر بعيدًا عن الموبايل", 16f, Color.WHITE).apply {
            setPadding(0, 24, 0, 48); gravity = Gravity.CENTER
        })
        root.addView(text("كل كام دقيقة؟", 16f, Color.WHITE))
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        for (m in listOf(5, 10, 15)) {
            val b = Button(this).apply {
                text = "$m د"
                setOnClickListener { onInterval(m) }
            }
            chips[m] = b
            row.addView(b, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(8, 16, 8, 32) })
        }
        root.addView(row, LinearLayout.LayoutParams(-1, -2))
        status = text("", 18f, teal, bold = true)
        root.addView(status)
        toggle = Button(this).apply {
            textSize = 18f
            setTextColor(navy)
            setOnClickListener { onToggle() }
            setPadding(48, 24, 48, 24)
        }
        root.addView(toggle, LinearLayout.LayoutParams(-1, -2).apply { topMargin = 48 })
        root.addView(Button(this).apply {
            text = "تجنّب إيقاف النظام للتنبيهات (البطارية)"
            setOnClickListener {
                try { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) } catch (_: Exception) {}
            }
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = 24 })
        setContentView(root)
        refresh()
    }

    private fun text(s: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = s; textSize = size; setTextColor(color); gravity = Gravity.CENTER
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun onToggle() {
        if (Scheduler.isEnabled(this)) {
            Scheduler.setEnabled(this, false)
            Scheduler.cancel(this)
        } else {
            if (Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 7)
            }
            if (Build.VERSION.SDK_INT >= 31) {
                val am = getSystemService(ALARM_SERVICE) as AlarmManager
                if (!am.canScheduleExactAlarms()) {
                    Toast.makeText(this, "اسمح بالمنبّهات الدقيقة ليعمل التذكير في موعده", Toast.LENGTH_LONG).show()
                    try {
                        startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")))
                    } catch (_: Exception) {}
                }
            }
            Scheduler.setEnabled(this, true)
            Scheduler.scheduleNext(this)
        }
        refresh()
    }

    private fun onInterval(m: Int) {
        Scheduler.setMinutes(this, m)
        if (Scheduler.isEnabled(this)) { Scheduler.cancel(this); Scheduler.scheduleNext(this) }
        refresh()
    }

    override fun onResume() { super.onResume(); refresh() }

    private fun refresh() {
        val on = Scheduler.isEnabled(this)
        val min = Scheduler.minutes(this)
        status.text = if (on) "✅ التذكير شغّال (كل $min دقيقة)" else "⏸️ التذكير متوقف"
        for ((m, b) in chips) {
            val sel = m == min
            b.setTextColor(if (sel) navy else Color.WHITE)
            b.background = GradientDrawable().apply {
                cornerRadius = 40f
                setColor(if (sel) teal else Color.parseColor("#1B2B3F"))
            }
        }
        toggle.text = if (on) "إيقاف التذكير" else "تشغيل التذكير"
        toggle.background = GradientDrawable().apply {
            cornerRadius = 40f
            setColor(if (on) Color.parseColor("#FF6B6B") else gold)
        }
    }
}
