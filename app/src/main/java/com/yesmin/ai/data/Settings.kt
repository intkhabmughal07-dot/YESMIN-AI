
package com.yesmin.ai.data

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

val Context.dataStore by preferencesDataStore("yesmin_settings")

data class AppSettings(
    val provider: String = "gemini",
    val model: String = "gemini-3.8-flash",
    val temperature: Float = 0.9f,
    val responseLength: Int = 1,
    val memoryEnabled: Boolean = true,
    val userName: String = "",
    val nickname: String = "jaan",
    val romantic: Float = 0.7f,
    val playful: Float = 0.7f,
    val serious: Float = 0.3f,
    val customInstructions: String = "",
    val language: String = "auto",
    val voiceName: String = "",
    val speechRate: Float = 1f,
    val pitch: Float = 1.1f,
    val autoSpeak: Boolean = true,
    val wakeWord: Boolean = false,
    val accent: Int = 0,
    val city: String = "Delhi",
    val favouriteMusic: String = "",
    val bubble: Boolean = false
) {
    val maxTokens: Int
        get() = listOf(1024, 2048, 4096, 8192)[responseLength.coerceIn(0, 3)]
}

object K {
    val provider = stringPreferencesKey("provider")
    val model = stringPreferencesKey("model")

    val temp = floatPreferencesKey("temp")
    val len = intPreferencesKey("len")
    val mem = booleanPreferencesKey("mem")

    val userName = stringPreferencesKey("userName")
    val nick = stringPreferencesKey("nick")

    val romantic = floatPreferencesKey("romantic")
    val playful = floatPreferencesKey("playful")
    val serious = floatPreferencesKey("serious")

    val custom = stringPreferencesKey("custom")
    val lang = stringPreferencesKey("lang")

    val voice = stringPreferencesKey("voice")
    val rate = floatPreferencesKey("rate")
    val pitch = floatPreferencesKey("pitch")

    val autoSpeak = booleanPreferencesKey("autoSpeak")
    val wake = booleanPreferencesKey("wake")

    val accent = intPreferencesKey("accent")
    val city = stringPreferencesKey("city")

    val music = stringPreferencesKey("music")
    val bubble = booleanPreferencesKey("bubble")
}

private fun normalizeGeminiModel(model: String): String {
    return when (model.trim()) {
        "",
        "gemini-2.5-flash",
        "gemini-2.5-pro",
        "gemini-2.5-flash-lite" -> "gemini-3.8-flash"

        else -> model.trim()
    }
}

class SettingsRepo(private val ctx: Context) {

    val flow: Flow<AppSettings> = ctx.dataStore.data.map { p ->

        val d = AppSettings()

        AppSettings(
            provider = p[K.provider] ?: d.provider,
            model = normalizeGeminiModel(p[K.model] ?: d.model),

            temperature = p[K.temp] ?: d.temperature,
            responseLength = p[K.len] ?: d.responseLength,
            memoryEnabled = p[K.mem] ?: d.memoryEnabled,

            userName = p[K.userName] ?: d.userName,
            nickname = p[K.nick] ?: d.nickname,

            romantic = p[K.romantic] ?: d.romantic,
            playful = p[K.playful] ?: d.playful,
            serious = p[K.serious] ?: d.serious,

            customInstructions = p[K.custom] ?: d.customInstructions,
            language = p[K.lang] ?: d.language,

            voiceName = p[K.voice] ?: d.voiceName,
            speechRate = p[K.rate] ?: d.speechRate,
            pitch = p[K.pitch] ?: d.pitch,

            autoSpeak = p[K.autoSpeak] ?: d.autoSpeak,
            wakeWord = p[K.wake] ?: d.wakeWord,

            accent = p[K.accent] ?: d.accent,
            city = p[K.city] ?: d.city,

            favouriteMusic = p[K.music] ?: d.favouriteMusic,
            bubble = p[K.bubble] ?: d.bubble
        )
    }

    suspend fun <T> set(k: Preferences.Key<T>, v: T) {
        ctx.dataStore.edit { preferences ->
            preferences[k] = v
        }
    }
}

class KeyStore(private val ctx: Context) {

    private val prefs by lazy {

        fun create() = EncryptedSharedPreferences.create(
            ctx,
            "yesmin_secure",
            MasterKey.Builder(ctx)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build(),
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )

        try {
            create()
        } catch (e: Exception) {
            ctx.deleteSharedPreferences("yesmin_secure")
            create()
        }
    }

    fun get(provider: String): String {
        return prefs.getString("key_$provider", "") ?: ""
    }

    fun set(provider: String, key: String) {
        prefs.edit()
            .putString("key_$provider", key)
            .apply()
    }

    fun clear(provider: String) {
        prefs.edit()
            .remove("key_$provider")
            .apply()
    }
}
