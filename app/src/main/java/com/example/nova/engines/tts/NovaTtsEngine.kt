package com.example.nova.engines.tts

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.example.nova.engines.audio.AudioOwner
import com.example.nova.engines.audio.AudioSessionController
import com.example.nova.engines.audio.AudioSessionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID

private const val TAG = "NovaTtsEngine"

/**
 * Centralized Text-to-Speech engine supporting English (India), Hindi, and Hinglish,
 * duplicate playback guard, speech speed configuration, and immediate interruption.
 */
class NovaTtsEngine(
    context: Context,
    private val audioSessionController: AudioSessionController
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var tts: TextToSpeech? = null
    private var isInitialized = false
    private var pulseJob: Job? = null

    private var currentSpeed = 1.0f
    private var preferredLanguageMode = "Hinglish (Auto)"
    private var lastSpokenText = ""
    private var lastSpokenAt = 0L

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _currentUtteranceText = MutableStateFlow("")
    val currentUtteranceText: StateFlow<String> = _currentUtteranceText.asStateFlow()

    init {
        audioSessionController.registerReleaseHandler(AudioOwner.TTS_SPEAKER) {
            stopImmediately()
        }
        initTts()
    }

    private fun initTts() {
        tts = TextToSpeech(appContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                isInitialized = true
                applyLanguageLocale(Locale("en", "IN"))
                tts?.setSpeechRate(currentSpeed)
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        _isSpeaking.value = true
                        startAmplitudePulse()
                    }

                    override fun onDone(utteranceId: String?) {
                        onSpeechFinished()
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        onSpeechFinished()
                    }

                    override fun onStop(utteranceId: String?, interrupted: Boolean) {
                        onSpeechFinished()
                    }
                })
            } else {
                Log.e(TAG, "TextToSpeech initialization failed with status=$status")
            }
        }
    }

    fun configure(languageMode: String, speed: Float) {
        preferredLanguageMode = languageMode
        currentSpeed = speed.coerceIn(0.6f, 1.8f)
        tts?.setSpeechRate(currentSpeed)
    }

    fun speak(text: String, flush: Boolean = true) {
        val cleaned = text
            .replace(Regex("[*_`#>]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (cleaned.isBlank() || !isInitialized) return

        val now = System.currentTimeMillis()
        if (cleaned == lastSpokenText && now - lastSpokenAt < 1800L && _isSpeaking.value) {
            return // Prevent duplicate playback
        }
        lastSpokenText = cleaned
        lastSpokenAt = now

        scope.launch {
            if (audioSessionController.activeOwner.value == AudioOwner.GEMINI_LIVE) {
                return@launch // Live audio owns speaker during active Live session
            }
            audioSessionController.acquireOwnership(
                owner = AudioOwner.TTS_SPEAKER,
                initialState = AudioSessionState.SPEAKING,
                detail = "Speaking"
            )
            selectBestLocaleForText(cleaned)
            _currentUtteranceText.value = cleaned
            val queueMode = if (flush) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            val params = Bundle().apply {
                putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, UUID.randomUUID().toString())
            }
            tts?.speak(cleaned, queueMode, params, params.getString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID))
        }
    }

    fun stopImmediately() {
        pulseJob?.cancel()
        runCatching { tts?.stop() }
        _isSpeaking.value = false
        _currentUtteranceText.value = ""
        audioSessionController.updateAmplitude(0f)
        scope.launch {
            audioSessionController.releaseOwnership(AudioOwner.TTS_SPEAKER)
        }
    }

    fun shutdown() {
        stopImmediately()
        runCatching { tts?.shutdown() }
        tts = null
        isInitialized = false
    }

    private fun selectBestLocaleForText(text: String) {
        val hasDevanagari = text.any { it in '\u0900'..'\u097F' }
        val targetLocale = when {
            hasDevanagari || preferredLanguageMode.startsWith("Hindi") -> Locale("hi", "IN")
            else -> Locale("en", "IN")
        }
        applyLanguageLocale(targetLocale)
    }

    private fun applyLanguageLocale(locale: Locale) {
        val engine = tts ?: return
        val result = engine.setLanguage(locale)
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            engine.setLanguage(Locale.US)
        } else {
            // Prefer a warm natural female-sounding voice if available on device
            runCatching {
                val matching = engine.voices
                    ?.filter { it.locale.language == locale.language && !it.isNetworkConnectionRequired }
                    ?.sortedByDescending { it.quality }
                    ?.firstOrNull()
                if (matching != null) {
                    engine.voice = matching
                }
            }
        }
    }

    private fun startAmplitudePulse() {
        pulseJob?.cancel()
        pulseJob = scope.launch {
            var phase = 0.0
            while (isActive && _isSpeaking.value) {
                phase += 0.45
                val amp = (0.35 + 0.45 * kotlin.math.abs(kotlin.math.sin(phase))).toFloat()
                audioSessionController.updateAmplitude(amp)
                delay(60L)
            }
        }
    }

    private fun onSpeechFinished() {
        pulseJob?.cancel()
        _isSpeaking.value = false
        _currentUtteranceText.value = ""
        audioSessionController.updateAmplitude(0f)
        scope.launch {
            audioSessionController.releaseOwnership(AudioOwner.TTS_SPEAKER)
        }
    }
}
