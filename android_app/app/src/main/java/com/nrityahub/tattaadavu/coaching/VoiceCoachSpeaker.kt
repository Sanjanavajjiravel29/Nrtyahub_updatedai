package com.nrityahub.tattaadavu.coaching

import android.content.Context
import android.media.AudioAttributes
import android.speech.tts.TextToSpeech
import java.util.Locale

/**
 * Lightweight Android TextToSpeech wrapper for non-distracting spoken dance cues.
 */
class VoiceCoachSpeaker(context: Context) {

    private var tts: TextToSpeech? = null
    private var isInitialized = false
    private var isMuted = false

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val langRes = tts?.setLanguage(Locale.US)
                if (langRes != TextToSpeech.LANG_MISSING_DATA && langRes != TextToSpeech.LANG_NOT_SUPPORTED) {
                    tts?.setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANT)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    tts?.setSpeechRate(0.95f)
                    isInitialized = true
                }
            }
        }
    }

    fun setMuted(muted: Boolean) {
        isMuted = muted
        if (muted) {
            stop()
        }
    }

    fun speak(message: String) {
        if (!isInitialized || isMuted || message.isBlank()) return
        tts?.speak(message, TextToSpeech.QUEUE_FLUSH, null, "coach_${System.currentTimeMillis()}")
    }

    fun stop() {
        tts?.stop()
    }

    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
        tts = null
        isInitialized = false
    }
}
