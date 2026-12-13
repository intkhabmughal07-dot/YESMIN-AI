package com.yesmin.ai

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import com.yesmin.ai.ai.Engine
import com.yesmin.ai.data.*
import com.yesmin.ai.device.*
import com.yesmin.ai.voice.VoiceEngine
import kotlinx.coroutines.*

class YesminApp : Application() {
    lateinit var db: AppDb
    lateinit var settingsRepo: SettingsRepo
    lateinit var keys: KeyStore
    lateinit var voice: VoiceEngine
    lateinit var engine: Engine
    lateinit var device: DeviceController
    lateinit var router: CommandRouter
    lateinit var screenAssist: ScreenAssistant
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onCreate() {
        super.onCreate()
        instance = this
        db = AppDb.get(this); settingsRepo = SettingsRepo(this); keys = KeyStore(this)
        voice = VoiceEngine(this); device = DeviceController(this)
        engine = Engine(this); router = CommandRouter(this); screenAssist = ScreenAssistant(this)
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("reminders", "Reminders", NotificationManager.IMPORTANCE_HIGH))
        nm.createNotificationChannel(NotificationChannel("status", "Screen access status", NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel("assist", "Screen assistant answers", NotificationManager.IMPORTANCE_DEFAULT))
    }
    companion object { lateinit var instance: YesminApp }
}
