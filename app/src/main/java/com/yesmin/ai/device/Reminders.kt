package com.yesmin.ai.device

import android.app.*
import android.content.*
import com.yesmin.ai.MainActivity
import com.yesmin.ai.YesminApp
import com.yesmin.ai.data.Reminder

object ReminderScheduler {
    private fun pi(ctx: Context, id: Long, text: String) = PendingIntent.getBroadcast(
        ctx, id.toInt(), Intent(ctx, ReminderReceiver::class.java).putExtra("text", text).putExtra("id", id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    fun schedule(ctx: Context, id: Long, text: String, at: Long) {
        // Inexact-while-idle alarm: no special exact-alarm permission needed (may fire a few minutes late in Doze).
        ctx.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi(ctx, id, text))
    }
    fun cancel(ctx: Context, id: Long) { ctx.getSystemService(AlarmManager::class.java).cancel(pi(ctx, id, "")) }
    suspend fun create(app: YesminApp, text: String, at: Long): Long {
        val id = app.db.reminders().insert(Reminder(text = text, triggerAt = at)); schedule(app, id, text, at); return id
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val text = i.getStringExtra("text") ?: return
        val open = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(c, "reminders").setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle("YESMIN reminder").setContentText(text).setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(open).setAutoCancel(true).build()
        c.getSystemService(NotificationManager::class.java).notify(i.getLongExtra("id", 0).toInt() + 2000, n)
    }
}
