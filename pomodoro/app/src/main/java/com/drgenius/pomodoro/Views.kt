package com.drgenius.pomodoro

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View

class TimerView(c: Context) : View(c) {
    var progress = 0f
    var arcColor = 0xFFE9B949.toInt()
    var timeText = "25:00"
    var subText = ""

    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = 0xFF1B2B3F.toInt()
    }
    private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val big = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    private val small = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF9FB3C8.toInt()
        textAlign = Paint.Align.CENTER
    }

    override fun onDraw(cv: Canvas) {
        val w = width.toFloat()
        val sw = w * 0.07f
        track.strokeWidth = sw
        arc.strokeWidth = sw
        arc.color = arcColor
        val r = RectF(sw, sw, w - sw, w - sw)
        cv.drawArc(r, 0f, 360f, false, track)
        val p = progress.coerceIn(0f, 1f)
        if (p > 0f) cv.drawArc(r, -90f, 360f * p, false, arc)
        big.textSize = w * 0.22f
        val cy = w / 2f - (big.descent() + big.ascent()) / 2f
        cv.drawText(timeText, w / 2f, cy, big)
        small.textSize = w * 0.065f
        cv.drawText(subText, w / 2f, cy + w * 0.13f, small)
    }
}

class BarsView(c: Context) : View(c) {
    var values = LongArray(7)
    var labels = Array(7) { "" }
    var color = 0xFFE9B949.toInt()

    private val bar = Paint(Paint.ANTI_ALIAS_FLAG)
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }

    override fun onDraw(cv: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val slot = w / 7f
        val labelH = h * 0.22f
        val topPad = h * 0.18f
        val maxV = maxOf(1L, values.maxOrNull() ?: 0L)
        txt.textSize = h * 0.11f
        for (i in 0 until 7) {
            val x = (6 - i) * slot
            val avail = h - topPad - labelH
            val v = values[i]
            val bh = if (v > 0) maxOf(avail * v / maxV, 4f) else 0f
            bar.color = if (v > 0) color else 0xFF1B2B3F.toInt()
            val top = h - labelH - (if (v > 0) bh else 4f)
            cv.drawRoundRect(
                RectF(x + slot * 0.2f, top, x + slot * 0.8f, h - labelH), 8f, 8f, bar
            )
            txt.color = 0xFF9FB3C8.toInt()
            cv.drawText(labels[i], x + slot / 2f, h - labelH * 0.2f, txt)
            if (v > 0) {
                txt.color = 0xFFFFFFFF.toInt()
                cv.drawText("${v / 60}", x + slot / 2f, top - 6f, txt)
            }
        }
    }
}
