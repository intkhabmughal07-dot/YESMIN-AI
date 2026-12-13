package com.yesmin.ai.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.yesmin.ai.data.AppSettings
import java.util.Locale

class VoiceEngine(private val ctx: Context) {
    private val main = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var ready = false
    private var recognizer: SpeechRecognizer? = null
    private var onDone: (() -> Unit)? = null

    init {
        tts = TextToSpeech(ctx) { ready = it == TextToSpeech.SUCCESS }
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) { main.post { fire() } }
            @Deprecated("Deprecated in Java") override fun onError(id: String?) { main.post { fire() } }
        })
    }
    private fun fire() { val cb = onDone; onDone = null; cb?.invoke() }

    fun voices(): List<Voice> = try {
        tts?.voices?.filter { it.locale.language == "hi" || it.locale.language == "en" }?.sortedBy { it.name } ?: emptyList()
    } catch (e: Exception) { emptyList() }

    fun clean(text: String): String = text
        .replace(Regex("```[\\s\\S]*?```"), " (code is shown on screen) ")
        .replace(Regex("[*_`#>~|]"), "")
        .replace(Regex("[\\p{So}\\p{Cs}\\uFE0F\\u200D]"), "")
        .replace(Regex("\\s+"), " ").trim().take(3500)

    fun speak(text: String, s: AppSettings, done: () -> Unit = {}) {
        val t = tts
        val c = clean(text)
        if (t == null || !ready || c.isBlank()) { main.post { done() }; return }
        onDone = done
        t.setSpeechRate(s.speechRate); t.setPitch(s.pitch)
        val hindi = c.any { it in '\u0900'..'\u097F' }
        val loc = if (hindi) Locale("hi", "IN") else Locale("en", "IN")
        if (t.setLanguage(loc) < TextToSpeech.LANG_AVAILABLE) t.language = Locale.getDefault()
        if (s.voiceName.isNotBlank()) t.voices?.firstOrNull { it.name == s.voiceName }
            ?.let { if (it.locale.language == t.language.language) t.voice = it }
        t.speak(c, TextToSpeech.QUEUE_FLUSH, null, "y" + System.nanoTime())
    }

    fun recognitionAvailable() = SpeechRecognizer.isRecognitionAvailable(ctx)

    fun listen(lang: String, onPartial: (String) -> Unit, onLevel: (Float) -> Unit, onFinal: (String) -> Unit, fail: (Int) -> Unit) {
        main.post {
            destroyRecognizer()
            val r = SpeechRecognizer.createSpeechRecognizer(ctx)
            recognizer = r
            r.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(p: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rms: Float) { onLevel(((rms + 2f) / 12f).coerceIn(0f, 1f)) }
                override fun onBufferReceived(b: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onError(e: Int) { fail(e) }
                override fun onResults(b: Bundle?) {
                    val t = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                    if (t.isBlank()) fail(SpeechRecognizer.ERROR_NO_MATCH) else onFinal(t)
                }
                override fun onPartialResults(b: Bundle?) {
                    b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let(onPartial)
                }
                override fun onEvent(t: Int, b: Bundle?) {}
            })
            r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang)
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true))
        }
    }

    private fun destroyRecognizer() { recognizer?.let { it.cancel(); it.destroy() }; recognizer = null }

    /** Interrupt: stop speaking and stop listening. */
    fun stop() { onDone = null; tts?.stop(); main.post { destroyRecognizer() } }
}
