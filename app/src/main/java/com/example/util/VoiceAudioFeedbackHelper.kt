package com.example.util

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Lifecycle-safe audio chime + bilingual Bengali/English TTS confirmation helper
 * for rush-hour POS voice billing. Notifies caller cleanly when speech finishes so
 * continuous hands-free listening resumes without capturing its own spoken output.
 */
class VoiceAudioFeedbackHelper(context: Context) {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private var toneGenerator: ToneGenerator? = runCatching {
        ToneGenerator(AudioManager.STREAM_MUSIC, 85)
    }.getOrNull()

    @Volatile
    private var ttsReady = false

    @Volatile
    private var released = false

    private val pendingCallbacks = ConcurrentHashMap<String, Runnable>()

    private var tts: TextToSpeech? = runCatching {
        TextToSpeech(appContext) { status ->
            if (!released && status == TextToSpeech.SUCCESS) {
                ttsReady = true
                tts?.setSpeechRate(1.08f)
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}

                    override fun onDone(utteranceId: String?) {
                        completeUtterance(utteranceId)
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        completeUtterance(utteranceId)
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        completeUtterance(utteranceId)
                    }
                })
            }
        }
    }.onFailure { err ->
        Log.w(TAG, "TextToSpeech unavailable: ${err.message}")
    }.getOrNull()

    private fun completeUtterance(utteranceId: String?) {
        if (utteranceId.isNullOrBlank()) return
        val callback = pendingCallbacks.remove(utteranceId) ?: return
        mainHandler.removeCallbacks(callback)
        mainHandler.post(callback)
    }

    fun playSuccessTone(isBatch: Boolean = false) {
        if (released) return
        runCatching {
            val tone = if (isBatch) ToneGenerator.TONE_PROP_BEEP2 else ToneGenerator.TONE_PROP_BEEP
            val duration = if (isBatch) 180 else 110
            toneGenerator?.startTone(tone, duration)
        }
    }

    fun playUndoTone() {
        if (released) return
        runCatching {
            toneGenerator?.startTone(ToneGenerator.TONE_PROP_ACK, 100)
        }
    }

    fun playErrorTone() {
        if (released) return
        runCatching {
            toneGenerator?.startTone(ToneGenerator.TONE_PROP_NACK, 140)
        }
    }

    /**
     * Speaks a short confirmation in Bengali (`bn-IN`) or English (`en-IN`).
     * Always invokes [onComplete] on the main thread — even if TTS is disabled,
     * unavailable, or times out — so continuous hands-free listening never stalls.
     */
    fun speakConfirmation(
        text: String,
        isBn: Boolean,
        enabled: Boolean,
        onComplete: () -> Unit = {}
    ) {
        if (released || !enabled || text.isBlank() || !ttsReady || tts == null) {
            mainHandler.post(onComplete)
            return
        }
        val engine = tts ?: run {
            mainHandler.post(onComplete)
            return
        }

        val targetLocale = if (isBn) Locale("bn", "IN") else Locale("en", "IN")
        val langSupport = runCatching { engine.setLanguage(targetLocale) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
        if (langSupport == TextToSpeech.LANG_MISSING_DATA || langSupport == TextToSpeech.LANG_NOT_SUPPORTED) {
            // Fall back to Indian English if Bengali voice pack is not installed on device
            val fallbackSupport = runCatching { engine.setLanguage(Locale("en", "IN")) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
            if (fallbackSupport == TextToSpeech.LANG_MISSING_DATA || fallbackSupport == TextToSpeech.LANG_NOT_SUPPORTED) {
                mainHandler.post(onComplete)
                return
            }
        }

        val utteranceId = "voice_pos_${UUID.randomUUID()}"
        val doneGuard = Runnable {
            if (pendingCallbacks.remove(utteranceId) != null && !released) {
                onComplete()
            }
        }
        pendingCallbacks[utteranceId] = doneGuard
        // Safety ceiling so continuous mic loop always resumes within 4s even if TTS callback stalls
        mainHandler.postDelayed(doneGuard, 4_000L)

        val speakResult = runCatching {
            engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        }.getOrDefault(TextToSpeech.ERROR)

        if (speakResult == TextToSpeech.ERROR) {
            completeUtterance(utteranceId)
        }
    }

    fun stopSpeaking() {
        pendingCallbacks.values.forEach { mainHandler.removeCallbacks(it) }
        pendingCallbacks.clear()
        runCatching { tts?.stop() }
    }

    fun release() {
        released = true
        stopSpeaking()
        runCatching {
            toneGenerator?.release()
            toneGenerator = null
        }
        runCatching {
            tts?.shutdown()
            tts = null
        }
    }

    companion object {
        private const val TAG = "VoiceAudioFeedback"
    }
}
