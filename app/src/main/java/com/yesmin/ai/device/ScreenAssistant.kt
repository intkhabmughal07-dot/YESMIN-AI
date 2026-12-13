package com.yesmin.ai.device

import android.app.Notification
import android.app.NotificationManager
import android.widget.Toast
import com.yesmin.ai.YesminApp
import com.yesmin.ai.ai.Attachment
import com.yesmin.ai.ai.toJpeg
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

class ScreenAssistant(private val app: YesminApp) {

    suspend fun run(question: String = ""): String {
        val svc = YesminAccessibilityService.instance
            ?: return "Enable YESMIN's Accessibility Service first (Settings → Permissions)."
        return try {
            val s = app.settingsRepo.flow.first()
            val bmp = svc.captureClean()
            val ui = svc.screenText()
            val q = question.ifBlank { "Explain what is on my screen in simple words and tell me what I can do here." }
            val atts = bmp?.let { listOf(Attachment("image/jpeg", it.toJpeg())) } ?: emptyList()
            val reply = app.engine.chat("screen", q + "\n\n[Visible UI elements]\n" + ui, atts, q + if (bmp != null) "\n📷 screenshot attached" else "")
            app.voice.speak(reply, s)
            notify(reply)
            reply
        } catch (e: Exception) {
            val m = e.message ?: "Screen assist failed"; notify(m); m
        }
    }

    suspend fun runDelayed(question: String = "", seconds: Int = 6) {
        Toast.makeText(app, "Switch to the screen you want help with… capturing in $seconds s", Toast.LENGTH_LONG).show()
        delay(seconds * 1000L)
        run(question)
    }

    private fun notify(text: String) {
        val n = Notification.Builder(app, "assist").setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("YESMIN").setContentText(text.take(100)).setStyle(Notification.BigTextStyle().bigText(text.take(1500)))
            .setAutoCancel(true).build()
        app.getSystemService(NotificationManager::class.java).notify(1002, n)
    }
}
