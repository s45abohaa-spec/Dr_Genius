package com.drgenius.pomodoro

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat

object Engine {
    private const val CHANNEL = "pomo_done"

    fun phaseMs(c: Context, phase: Int): Long {
        val m = when (phase) {
            0 -> Store.focusMin(c)
            1 -> Store.shortMin(c)
            else -> Store.longMin(c)
        }
        return m * 60_000L
    }

    fun remaining(c: Context): Long {
        if (Store.running(c)) return maxOf(0L, Store.endAt(c) - System.currentTimeMillis())
        val r = Store.remainingStored(c)
        return if (r < 0) phaseMs(c, Store.phase(c)) else r
    }

    fun start(c: Context) {
        if (Store.running(c)) return
        val end = System.currentTimeMillis() + remaining(c)
        Store.setState(c, Store.phase(c), Store.cycle(c), true, end, -1L)
        schedule(c, end)
    }

    fun pause(c: Context) {
        val rem = remaining(c)
        cancel(c)
        Store.setState(c, Store.phase(c), Store.cycle(c), false, 0L, rem)
    }

    fun reset(c: Context) {
        cancel(c)
        Store.setState(c, Store.phase(c), Store.cycle(c), false, 0L, -1L)
    }

    fun skip(c: Context) {
        cancel(c)
        advance(c, false)
    }

    /** Finishes the running phase if its time is up. Safe to call from anywhere (idempotent). */
    fun complete(c: Context): Boolean {
        if (!Store.running(c)) return false
        if (System.currentTimeMillis() < Store.endAt(c) - 500) return false
        val ph = Store.phase(c)
        if (ph == 0) {
            Store.addSession(
                c, Session(Store.endAt(c), (phaseMs(c, 0) / 1000).toInt(), Store.selectedSubject(c).id)
            )
        }
        advance(c, ph == 0)
        notifyDone(c, ph)
        return true
    }

    /** Re-arms the alarm after a reboot. */
    fun restore(c: Context) {
        if (!Store.running(c)) return
        if (!complete(c)) schedule(c, Store.endAt(c))
    }

    private fun advance(c: Context, counted: Boolean) {
        val ph = Store.phase(c)
        var cyc = Store.cycle(c)
        val next: Int
        if (ph == 0) {
            if (counted) cyc += 1
            if (cyc >= 4) {
                cyc = 0
                next = 2
            } else next = 1
        } else next = 0
        Store.setState(c, next, cyc, false, 0L, -1L)
    }

    private fun pending(c: Context): PendingIntent = PendingIntent.getBroadcast(
        c, 11, Intent(c, AlarmReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun schedule(c: Context, at: Long) {
        val am = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val exactOk = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
        if (exactOk) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending(c))
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending(c))
    }

    private fun cancel(c: Context) {
        (c.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pending(c))
    }

    private fun notifyDone(c: Context, finished: Int) {
        val nm = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            val ch = NotificationChannel(CHANNEL, "انتهاء الجلسة", NotificationManager.IMPORTANCE_HIGH)
            ch.enableVibration(true)
            ch.vibrationPattern = longArrayOf(0, 500, 200, 500, 200, 800)
            nm.createNotificationChannel(ch)
        }
        val next = Store.phase(c)
        val title: String
        val text: String
        if (finished == 0) {
            title = "انتهت جلسة التركيز 🍅"
            text = if (next == 2) "أحسنت! خُذ استراحة طويلة ${Store.longMin(c)} دقيقة"
            else "أحسنت! خُذ استراحة ${Store.shortMin(c)} دقائق"
        } else {
            title = "انتهت الاستراحة ⏰"
            text = "يلا نبدأ جلسة تركيز جديدة"
        }
        val open = PendingIntent.getActivity(
            c, 0, Intent(c, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n = NotificationCompat.Builder(c, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(title)
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            nm.notify(2001, n)
        } catch (_: SecurityException) {
        }
    }
}
