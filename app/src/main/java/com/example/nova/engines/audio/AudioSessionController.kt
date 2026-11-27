package com.example.nova.engines.audio

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class AudioSessionState {
    IDLE,
    LISTENING_OFFLINE,
    CONNECTING_LIVE,
    LISTENING_LIVE,
    SPEAKING,
    INTERRUPTED,
    ERROR
}

enum class AudioOwner {
    NONE,
    VOSK_OFFLINE,
    GEMINI_LIVE,
    TTS_SPEAKER
}

/**
 * Centralized single-owner microphone & audio session coordinator.
 * Ensures Vosk offline recognition and Gemini Live never compete for microphone ownership,
 * and ensures TTS / Live playback cannot overlap or stick in a listening state.
 */
class AudioSessionController {

    private val mutex = Mutex()

    private val _state = MutableStateFlow(AudioSessionState.IDLE)
    val state: StateFlow<AudioSessionState> = _state.asStateFlow()

    private val _activeOwner = MutableStateFlow(AudioOwner.NONE)
    val activeOwner: StateFlow<AudioOwner> = _activeOwner.asStateFlow()

    private val _amplitude = MutableStateFlow(0f)
    val amplitude: StateFlow<Float> = _amplitude.asStateFlow()

    private val _isMuted = MutableStateFlow(false)
    val isMuted: StateFlow<Boolean> = _isMuted.asStateFlow()

    private val _statusDetail = MutableStateFlow("Ready")
    val statusDetail: StateFlow<String> = _statusDetail.asStateFlow()

    private var releaseCallbacks = mutableMapOf<AudioOwner, suspend () -> Unit>()

    fun registerReleaseHandler(owner: AudioOwner, onRelease: suspend () -> Unit) {
        releaseCallbacks[owner] = onRelease
    }

    suspend fun acquireOwnership(
        owner: AudioOwner,
        initialState: AudioSessionState,
        detail: String
    ) {
        val callbacksToStop = mutableListOf<suspend () -> Unit>()
        mutex.withLock {
            val current = _activeOwner.value
            if (current != AudioOwner.NONE && current != owner) {
                releaseCallbacks[current]?.let { callbacksToStop.add(it) }
            }
            if (owner == AudioOwner.GEMINI_LIVE || owner == AudioOwner.VOSK_OFFLINE) {
                releaseCallbacks[AudioOwner.TTS_SPEAKER]?.let { callbacksToStop.add(it) }
            }
            _activeOwner.value = owner
            _state.value = initialState
            _statusDetail.value = detail
        }
        callbacksToStop.forEach { runCatching { it() } }
    }

    suspend fun updateState(
        owner: AudioOwner,
        newState: AudioSessionState,
        detail: String? = null
    ) {
        mutex.withLock {
            if (_activeOwner.value == owner || owner == AudioOwner.NONE) {
                _state.value = newState
                if (detail != null) {
                    _statusDetail.value = detail
                }
                if (newState == AudioSessionState.IDLE || newState == AudioSessionState.ERROR) {
                    _activeOwner.value = AudioOwner.NONE
                    _amplitude.value = 0f
                }
            }
        }
    }

    suspend fun releaseOwnership(owner: AudioOwner, nextState: AudioSessionState = AudioSessionState.IDLE) {
        mutex.withLock {
            if (_activeOwner.value == owner) {
                _activeOwner.value = AudioOwner.NONE
                _state.value = nextState
                _amplitude.value = 0f
                if (nextState == AudioSessionState.IDLE) {
                    _statusDetail.value = "Ready"
                }
            }
        }
    }

    suspend fun interruptAll(detail: String = "Interrupted") {
        val callbacks = releaseCallbacks.values.toList()
        mutex.withLock {
            _activeOwner.value = AudioOwner.NONE
            _state.value = AudioSessionState.INTERRUPTED
            _amplitude.value = 0f
            _statusDetail.value = detail
        }
        callbacks.forEach { runCatching { it() } }
        mutex.withLock {
            if (_state.value == AudioSessionState.INTERRUPTED) {
                _state.value = AudioSessionState.IDLE
                _statusDetail.value = "Ready"
            }
        }
    }

    fun updateAmplitude(level: Float) {
        _amplitude.value = level.coerceIn(0f, 1f)
    }

    fun setMuted(muted: Boolean) {
        _isMuted.value = muted
    }

    fun toggleMute(): Boolean {
        val next = !_isMuted.value
        _isMuted.value = next
        return next
    }
}
