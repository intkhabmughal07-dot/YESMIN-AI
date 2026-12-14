package com.yesmin.ai.voice

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.os.Build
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

    private var retryCount = 0
    private var listening = false

    init {
        tts = TextToSpeech(ctx) { status ->
            ready = status == TextToSpeech.SUCCESS
        }

        tts?.setOnUtteranceProgressListener(
            object : UtteranceProgressListener() {

                override fun onStart(id: String?) {}

                override fun onDone(id: String?) {
                    main.post { fire() }
                }

                @Deprecated("Deprecated in Java")
                override fun onError(id: String?) {
                    main.post { fire() }
                }

                override fun onError(id: String?, errorCode: Int) {
                    main.post { fire() }
                }
            }
        )
    }

    private fun fire() {
        val callback = onDone
        onDone = null
        callback?.invoke()
    }

    fun voices(): List<Voice> {
        return try {
            tts?.voices
                ?.filter {
                    it.locale.language == "hi" ||
                    it.locale.language == "en"
                }
                ?.sortedBy { it.name }
                ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun clean(text: String): String {
        return text
            .replace(Regex("```[\\s\\S]*?```"), " (code is shown on screen) ")
            .replace(Regex("[*_`#>~|]"), "")
            .replace(Regex("[\\p{So}\\p{Cs}\\uFE0F\\u200D]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(3500)
    }

    fun speak(
        text: String,
        s: AppSettings,
        done: () -> Unit = {}
    ) {
        val t = tts
        val c = clean(text)

        if (t == null || !ready || c.isBlank()) {
            main.post { done() }
            return
        }

        onDone = done

        try {
            t.setSpeechRate(s.speechRate)
            t.setPitch(s.pitch)

            val hindi = c.any { it in '\u0900'..'\u097F' }

            val loc = if (hindi) {
                Locale("hi", "IN")
            } else {
                Locale("en", "IN")
            }

            if (t.setLanguage(loc) < TextToSpeech.LANG_AVAILABLE) {
                t.language = Locale.getDefault()
            }

            if (s.voiceName.isNotBlank()) {
                t.voices
                    ?.firstOrNull { it.name == s.voiceName }
                    ?.let {
                        if (it.locale.language == t.language.language) {
                            t.voice = it
                        }
                    }
            }

            t.speak(
                c,
                TextToSpeech.QUEUE_FLUSH,
                null,
                "y" + System.nanoTime()
            )

        } catch (e: Exception) {
            fire()
        }
    }

    fun recognitionAvailable(): Boolean {
        return try {
            SpeechRecognizer.isRecognitionAvailable(ctx)
        } catch (e: Exception) {
            false
        }
    }

    @SuppressLint("MissingPermission")
    fun listen(
        lang: String,
        onPartial: (String) -> Unit,
        onLevel: (Float) -> Unit,
        onFinal: (String) -> Unit,
        fail: (Int) -> Unit
    ) {
        main.post {
            retryCount = 0
            listening = true

            startRecognition(
                lang,
                onPartial,
                onLevel,
                onFinal,
                fail
            )
        }
    }

    @SuppressLint("MissingPermission")
    private fun startRecognition(
        lang: String,
        onPartial: (String) -> Unit,
        onLevel: (Float) -> Unit,
        onFinal: (String) -> Unit,
        fail: (Int) -> Unit
    ) {
        if (!listening) return

        destroyRecognizer()

        try {
            if (!SpeechRecognizer.isRecognitionAvailable(ctx)) {
                listening = false
                fail(SpeechRecognizer.ERROR_CLIENT)
                return
            }

            val r = if (
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                SpeechRecognizer.isOnDeviceRecognitionAvailable(ctx)
            ) {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(ctx)
            } else {
                SpeechRecognizer.createSpeechRecognizer(ctx)
            }

            recognizer = r

            r.setRecognitionListener(
                object : RecognitionListener {

                    override fun onReadyForSpeech(p: Bundle?) {}

                    override fun onBeginningOfSpeech() {}

                    override fun onRmsChanged(rms: Float) {
                        onLevel(
                            ((rms + 2f) / 12f).coerceIn(0f, 1f)
                        )
                    }

                    override fun onBufferReceived(b: ByteArray?) {}

                    override fun onEndOfSpeech() {}

                    override fun onError(error: Int) {

                        if (!listening) return

                        // Retry once if speech service disconnects.
                        if (
                            error == SpeechRecognizer.ERROR_SERVER_DISCONNECTED &&
                            retryCount < 1
                        ) {
                            retryCount++

                            destroyRecognizer()

                            main.postDelayed({
                                if (listening) {
                                    startRecognition(
                                        lang,
                                        onPartial,
                                        onLevel,
                                        onFinal,
                                        fail
                                    )
                                }
                            }, 700)

                            return
                        }

                        listening = false
                        destroyRecognizer()
                        fail(error)
                    }

                    override fun onResults(b: Bundle?) {

                        if (!listening) return

                        val result = b
                            ?.getStringArrayList(
                                SpeechRecognizer.RESULTS_RECOGNITION
                            )
                            ?.firstOrNull()
                            .orEmpty()

                        listening = false
                        destroyRecognizer()

                        if (result.isBlank()) {
                            fail(SpeechRecognizer.ERROR_NO_MATCH)
                        } else {
                            onFinal(result)
                        }
                    }

                    override fun onPartialResults(b: Bundle?) {

                        if (!listening) return

                        b?.getStringArrayList(
                            SpeechRecognizer.RESULTS_RECOGNITION
                        )?.firstOrNull()?.let(onPartial)
                    }

                    override fun onEvent(t: Int, b: Bundle?) {}
                }
            )

            val intent = Intent(
                RecognizerIntent.ACTION_RECOGNIZE_SPEECH
            ).apply {

                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )

                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE,
                    lang
                )

                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE,
                    lang
                )

                putExtra(
                    RecognizerIntent.EXTRA_PARTIAL_RESULTS,
                    true
                )

                putExtra(
                    RecognizerIntent.EXTRA_MAX_RESULTS,
                    3
                )

                putExtra(
                    RecognizerIntent.EXTRA_PREFER_OFFLINE,
                    false
                )
            }

            r.startListening(intent)

        } catch (e: Exception) {
            listening = false
            destroyRecognizer()
            fail(SpeechRecognizer.ERROR_CLIENT)
        }
    }

    private fun destroyRecognizer() {
        try {
            recognizer?.let {
                it.cancel()
                it.destroy()
            }
        } catch (e: Exception) {
            // Ignore cleanup errors.
        }

        recognizer = null
    }

    /** Interrupt: stop speaking and stop listening. */
    fun stop() {
        listening = false
        onDone = null

        try {
            tts?.stop()
        } catch (e: Exception) {}

        main.post {
            destroyRecognizer()
        }
    }

    fun release() {
        stop()

        try {
            tts?.shutdown()
        } catch (e: Exception) {}

        tts = null
        ready = false
    }
}
