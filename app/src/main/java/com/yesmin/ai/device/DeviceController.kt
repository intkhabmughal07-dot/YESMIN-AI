package com.yesmin.ai.device

import android.content.*
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.provider.Settings
import kotlin.math.roundToInt

/** Only uses public Android APIs and intents. Anything sensitive needs a permission the user grants in system UI. */
class DeviceController(private val ctx: Context) {
    private val pm = ctx.packageManager
    private var torch = false

    private fun start(i: Intent): Boolean = try { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true } catch (e: Exception) { false }

    fun installedApps(): List<Pair<String, String>> =
        pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map { it.loadLabel(pm).toString() to it.activityInfo.packageName }.distinctBy { it.second }.sortedBy { it.first.lowercase() }

    private val webFallback = mapOf("youtube" to "https://www.youtube.com", "instagram" to "https://www.instagram.com",
        "whatsapp" to "https://web.whatsapp.com", "chrome" to "https://www.google.com")

    fun launchApp(nameRaw: String): Boolean {
        val q = nameRaw.lowercase().replace(Regex("\\b(the|app|application)\\b"), "").trim()
        if (q.isEmpty()) return false
        if (q.startsWith("setting")) return start(Intent(Settings.ACTION_SETTINGS))
        val apps = installedApps()
        val hit = apps.firstOrNull { it.first.lowercase() == q } ?: apps.firstOrNull { it.first.lowercase().contains(q) }
            ?: apps.firstOrNull { q.contains(it.first.lowercase()) && it.first.length > 3 }
        if (hit != null) pm.getLaunchIntentForPackage(hit.second)?.let { return start(it) }
        webFallback[q]?.let { return openUrl(it) }
        return false
    }

    fun openUrl(url: String) = start(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    fun openTarget(t: String) = if (t.startsWith("http")) openUrl(t) else launchApp(t)
    fun openSettings() = start(Intent(Settings.ACTION_SETTINGS))

    /** Opens YouTube search results. Playback, ads and subscriptions stay under YouTube's own control. */
    fun youtube(query: String) {
        val i = Intent(Intent.ACTION_SEARCH).setPackage("com.google.android.youtube").putExtra("query", query)
        if (!start(i)) openUrl("https://www.youtube.com/results?search_query=" + Uri.encode(query))
    }

    fun flashlight(on: Boolean?): Boolean? = try {
        val cm = ctx.getSystemService(CameraManager::class.java)
        val id = cm.cameraIdList.first { cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
        torch = on ?: !torch; cm.setTorchMode(id, torch); torch
    } catch (e: Exception) { null }

    private val am get() = ctx.getSystemService(AudioManager::class.java)
    fun volumePercent(): Int = (am.getStreamVolume(AudioManager.STREAM_MUSIC) * 100f / am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)).roundToInt()
    fun volume(action: String, pct: Int? = null): Int {
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        when {
            pct != null -> am.setStreamVolume(AudioManager.STREAM_MUSIC, (max * pct.coerceIn(0, 100) / 100f).roundToInt(), AudioManager.FLAG_SHOW_UI)
            action == "up" -> am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
            action == "down" -> am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
            action == "mute" -> am.setStreamVolume(AudioManager.STREAM_MUSIC, 0, AudioManager.FLAG_SHOW_UI)
            action == "max" -> am.setStreamVolume(AudioManager.STREAM_MUSIC, max, AudioManager.FLAG_SHOW_UI)
        }
        return volumePercent()
    }

    /** Returns new percent, or null if the user still has to grant "Modify system settings". */
    fun brightness(action: String, pct: Int?): Int? {
        if (!Settings.System.canWrite(ctx)) {
            start(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${ctx.packageName}"))); return null
        }
        val cr = ctx.contentResolver
        val cur = Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS, 128) * 100 / 255
        val new = (pct ?: when (action) { "up" -> cur + 20; "down" -> cur - 20; "max" -> 100; else -> cur }).coerceIn(1, 100)
        Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
        Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, new * 255 / 100)
        return new
    }
}
