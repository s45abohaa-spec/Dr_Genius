package com.drgenius.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (!Scheduler.isEnabled(ctx)) return
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "تذكير الرمش", NotificationManager.IMPORTANCE_HIGH)
            )
        }
        val open = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("Dr. Genius 👀")
            .setContentText("ارمش بعينيك وانظر بعيدًا عن الموبايل 20 ثانية")
            .setStyle(NotificationCompat.BigTextStyle()
                .bigText("ارمش بعينيك عدة مرات وانظر بعيدًا عن الموبايل لمسافة بعيدة لمدة 20 ثانية."))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try { nm.notify(1001, n) } catch (_: SecurityException) {}
        Scheduler.scheduleNext(ctx)
    }

    companion object { const val CHANNEL = "blink_reminder" }
}
