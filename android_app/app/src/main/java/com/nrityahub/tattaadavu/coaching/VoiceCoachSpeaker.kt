package com.nrityahub.tattaadavu.coaching

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.util.Locale

/**
 * Android TextToSpeech wrapper with English locale fallbacks and transient audio ducking
 * so coaching cues remain audible alongside Thalam & Sollukattu playback.
 */
class VoiceCoachSpeaker(context: Context) {

    companion object {
        private const val TAG = "VoiceCoachSpeaker"
    }

    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var tts: TextToSpeech? = null
    private var isInitialized = false
    private var isMuted = false
    private var focusRequest: AudioFocusRequest? = null

    private val speechAudioAttrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    init {
        tts = TextToSpeech(appContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val selectedLocale = selectBestEnglishLocale(tts)
                tts?.setAudioAttributes(speechAudioAttrs)
                tts?.setSpeechRate(0.95f)
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        runCatching { Log.i(TAG, "TTS started utterance=$utteranceId") }
                    }

                    override fun onDone(utteranceId: String?) {
                        abandonTransientFocus()
                        runCatching { Log.i(TAG, "TTS finished utterance=$utteranceId") }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        abandonTransientFocus()
                        runCatching { Log.w(TAG, "TTS error utterance=$utteranceId") }
                    }
                })
                isInitialized = true
                runCatching { Log.i(TAG, "VoiceCoach initialized locale=${selectedLocale ?: "default"}") }
            } else {
                runCatching { Log.w(TAG, "TextToSpeech init failed status=$status") }
            }
        }
    }

    private fun selectBestEnglishLocale(engine: TextToSpeech?): Locale? {
        if (engine == null) return null
        val candidates = listOf(
            Locale.forLanguageTag("en-IN"),
            Locale.US,
            Locale.UK,
            Locale.ENGLISH,
            Locale.getDefault()
        )
        for (loc in candidates) {
            val res = runCatching { engine.setLanguage(loc) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
            if (res != TextToSpeech.LANG_MISSING_DATA && res != TextToSpeech.LANG_NOT_SUPPORTED) {
                return loc
            }
        }
        return null
    }

    fun setMuted(muted: Boolean) {
        isMuted = muted
        if (muted) {
            stop()
        }
    }

    fun speak(message: String): Boolean {
        if (!isInitialized || isMuted || message.isBlank()) return false
        requestTransientDuckFocus()
        val id = "coach_${System.currentTimeMillis()}"
        val res = tts?.speak(message, TextToSpeech.QUEUE_FLUSH, null, id) ?: TextToSpeech.ERROR
        runCatching { Log.i(TAG, "speak('$message') result=$res id=$id") }
        return res == TextToSpeech.SUCCESS
    }

    fun stop() {
        tts?.stop()
        abandonTransientFocus()
    }

    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
        tts = null
        isInitialized = false
        abandonTransientFocus()
    }

    private fun requestTransientDuckFocus() {
        val am = audioManager ?: return
        val req = focusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(speechAudioAttrs)
            .setAcceptsDelayedFocusGain(false)
            .build()
            .also { focusRequest = it }
        runCatching { am.requestAudioFocus(req) }
    }

    private fun abandonTransientFocus() {
        val am = audioManager ?: return
        val req = focusRequest ?: return
        runCatching { am.abandonAudioFocusRequest(req) }
    }
}
