package com.yesmin.ai.ui

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.yesmin.ai.YesminApp
import com.yesmin.ai.ai.*
import com.yesmin.ai.data.ChatMessage
import com.yesmin.ai.data.K
import com.yesmin.ai.device.YesminAccessibilityService
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

enum class Status(val label: String) { IDLE("Online"), LISTENING("Listening…"), THINKING("Thinking…"), SPEAKING("Speaking…") }

class MainViewModel(app: Application) : AndroidViewModel(app) {
    val a = app as YesminApp
    val settings = a.settingsRepo.flow.stateIn(viewModelScope, SharingStarted.Eagerly, com.yesmin.ai.data.AppSettings())
    val status = MutableStateFlow(Status.IDLE)
    val level = MutableStateFlow(0f)
    val partial = MutableStateFlow("")
    val mode = MutableStateFlow("companion")
    val continuous = MutableStateFlow(false)
    val events = MutableSharedFlow<String>(extraBufferCapacity = 8)   // "mic" = ask for mic permission, else a toast text
    val models = MutableStateFlow<List<String>>(emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val messages: StateFlow<List<ChatMessage>> = mode.flatMapLatest { a.db.chat().observe(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val recent: StateFlow<List<ChatMessage>> = a.db.chat().observe("companion")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun setMode(m: String) { mode.value = m }

    fun send(text: String, voice: Boolean = false, att: Attachment? = null, attName: String? = null) {
        val t = text.trim()
        if (t.isEmpty() && att == null) return
        a.voice.stop()
        viewModelScope.launch {
            val s = settings.value; val m = mode.value
            status.value = Status.THINKING
            try {
                val shown = if (attName != null) "$t\n📎 $attName".trim() else t
                val local = if (m == "companion" && att == null) a.router.handle(t, s) else null
                val reply = if (local != null) {
                    if (!local.saved) a.engine.saveLocal(m, t, local.reply); local.reply
                } else a.engine.chat(m, t.ifEmpty { "Please analyze this." }, listOfNotNull(att), shown)
                respond(reply, voice || (s.autoSpeak && m in setOf("companion", "music", "screen")))
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) {
                events.tryEmit(e.message ?: "Something went wrong")
                status.value = Status.IDLE; continuous.value = false
            }
        }
    }

    private fun respond(reply: String, speak: Boolean) {
        if (speak) { status.value = Status.SPEAKING; a.voice.speak(reply, settings.value) { afterSpeak() } } else afterSpeak()
    }
    private fun afterSpeak() { status.value = Status.IDLE; level.value = 0f; if (continuous.value) startListening() }

    fun speakText(t: String) { a.voice.stop(); status.value = Status.SPEAKING; a.voice.speak(t, settings.value) { status.value = Status.IDLE } }

    fun startListening() {
        if (ContextCompat.checkSelfPermission(a, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) { events.tryEmit("mic"); return }
        if (!a.voice.recognitionAvailable()) { events.tryEmit("Speech recognition isn't available on this device."); return }
        a.voice.stop(); status.value = Status.LISTENING; partial.value = ""
        val lang = if (settings.value.language == "hi") "hi-IN" else "en-IN"
        a.voice.listen(lang, { partial.value = it }, { level.value = it }, { txt -> partial.value = ""; level.value = 0f; handleVoice(txt) }) { code ->
            level.value = 0f; partial.value = ""
            val quiet = code == SpeechRecognizer.ERROR_NO_MATCH || code == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
            if (quiet && continuous.value) {
                status.value = Status.IDLE
                viewModelScope.launch { delay(600); if (continuous.value && status.value == Status.IDLE) startListening() }
            } else if (code != SpeechRecognizer.ERROR_CLIENT) {
                status.value = Status.IDLE
                if (!quiet) { continuous.value = false; events.tryEmit("Voice error ($code). Check microphone permission / Google speech service.") }
            }
        }
    }

    private fun handleVoice(txt: String) {
        val low = txt.lowercase().trim()
        if (Regex("^(stop|bas|ruko|chup|band karo|bye|goodbye)( yesmin)?$").matches(low)) { continuous.value = false; status.value = Status.IDLE; return }
        if (settings.value.wakeWord && continuous.value && !Regex("yesmin|yasmin|yes min|यस्मिन|यास्मिन").containsMatchIn(low)) { startListening(); return }
        send(txt, voice = true)
    }

    fun orbTap() = when (status.value) {
        Status.LISTENING -> { a.voice.stop(); status.value = Status.IDLE; level.value = 0f }
        Status.SPEAKING -> interrupt()
        Status.THINKING -> {}
        Status.IDLE -> startListening()
    }
    fun interrupt() { a.voice.stop(); status.value = Status.IDLE; level.value = 0f; if (continuous.value) startListening() }
    fun toggleContinuous() {
        val v = !continuous.value; continuous.value = v
        if (v && status.value == Status.IDLE) startListening()
        if (!v && (status.value == Status.LISTENING || status.value == Status.SPEAKING)) { a.voice.stop(); status.value = Status.IDLE }
    }

    // ---- settings / AI brain ----
    fun <T> set(k: Preferences.Key<T>, v: T) { viewModelScope.launch { a.settingsRepo.set(k, v) } }
    fun hasKey() = a.keys.get(settings.value.provider).isNotBlank()
    fun keyHint(): String = a.keys.get(settings.value.provider).let { if (it.length > 6) "••••••••" + it.takeLast(4) else "" }
    fun saveKey(k: String) { a.keys.set(settings.value.provider, k.trim()); events.tryEmit("API key saved securely on this device") }
    fun deleteKey() { a.keys.clear(settings.value.provider); events.tryEmit("API key deleted") }

    fun testConnection() = viewModelScope.launch {
        try {
            val s = settings.value; val p = Providers.get(s.provider); val key = a.keys.get(p.id)
            if (key.isBlank()) { events.tryEmit("Enter and save your API key first"); return@launch }
            p.generate(key, s.model, AiRequest("Reply with the single word OK.", listOf(AiTurn("user", "ping")), temperature = 0f, maxTokens = 256))
            events.tryEmit("✅ Connected to ${p.name} (${s.model})")
        } catch (e: Exception) { events.tryEmit("❌ ${e.message}") }
    }
    fun refreshModels() = viewModelScope.launch {
        try {
            val s = settings.value; val key = a.keys.get(s.provider)
            if (key.isBlank()) { events.tryEmit("Save your API key first"); return@launch }
            models.value = Providers.get(s.provider).listModels(key)
            events.tryEmit("Found ${models.value.size} models")
        } catch (e: Exception) { events.tryEmit("❌ ${e.message}") }
    }
    fun setBubble(on: Boolean) {
        set(K.bubble, on)
        val svc = YesminAccessibilityService.instance
        if (on && svc == null) events.tryEmit("Enable the Accessibility Service first")
        if (on) svc?.showBubble() else svc?.hideBubble()
    }
    fun clearAllChats() { viewModelScope.launch { a.db.chat().clear() } }
    fun clearModeChat() { viewModelScope.launch { a.db.chat().clearMode(mode.value) } }
}
