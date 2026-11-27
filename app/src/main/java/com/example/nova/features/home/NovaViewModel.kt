package com.example.nova.features.home

import android.app.Application
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.nova.core.common.NovaAppContainer
import com.example.nova.core.database.AutomationHistoryEntity
import com.example.nova.core.database.ChatMessageEntity
import com.example.nova.core.database.ChatSessionEntity
import com.example.nova.core.database.MemoryFactEntity
import com.example.nova.core.database.NovaThemeMode
import com.example.nova.core.database.ReminderEntity
import com.example.nova.core.database.UserPreferences
import com.example.nova.core.permissions.PermissionSnapshot
import com.example.nova.engines.audio.AudioOwner
import com.example.nova.engines.audio.AudioSessionState
import com.example.nova.engines.gemini.AiStreamEvent
import com.example.nova.engines.gemini.ConnectionTestResult
import com.example.nova.engines.vosk.VoskDownloadState
import com.example.nova.engines.vosk.VoskModelInfo
import com.example.nova.engines.vosk.command.OfflineProcessingResult
import com.example.nova.services.automation.AutomationOutcome
import com.example.nova.services.automation.InstalledAppInfo
import com.example.nova.services.automation.PendingSensitiveAction
import com.example.nova.services.notifications.NovaNotificationListenerService
import com.example.nova.services.screen.ScreenCaptureService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class NovaOrbState {
    IDLE,
    LISTENING,
    THINKING,
    SPEAKING,
    ERROR
}

internal fun resolveNovaStatusLabel(
    audioState: AudioSessionState,
    isThinking: Boolean,
    isOnline: Boolean,
    hasError: Boolean
): String = when {
    hasError || audioState == AudioSessionState.ERROR -> "Error"
    audioState == AudioSessionState.CONNECTING_LIVE -> "Connecting..."
    audioState == AudioSessionState.LISTENING_LIVE ||
        audioState == AudioSessionState.LISTENING_OFFLINE -> "Listening..."
    audioState == AudioSessionState.SPEAKING -> "Speaking..."
    isThinking -> "Thinking..."
    !isOnline -> "Offline"
    else -> "Ready"
}

@OptIn(ExperimentalCoroutinesApi::class)
class NovaViewModel(application: Application) : AndroidViewModel(application) {

    private val container = NovaAppContainer.getInstance(application)
    private val repository = container.novaRepository
    private val prefsRepo = container.preferencesRepository
    private val audioController = container.audioSessionController
    private val ttsEngine = container.ttsEngine
    private val voskEngine = container.voskEngine
    private val offlineCommandProcessor = container.offlineCommandProcessor
    private val aiEngine = container.aiEngine
    private val commandRouter = container.commandRouter
    private val appLauncher = container.appLauncher
    private val automationHistoryManager = container.automationHistoryManager
    private val permissionManager = container.permissionManager
    private val secureVault = container.secureVault

    val preferences: StateFlow<UserPreferences> = container.preferencesState

    private val _activeSessionId = MutableStateFlow<Long?>(null)
    val activeSessionId: StateFlow<Long?> = _activeSessionId.asStateFlow()

    private val _historySearchQuery = MutableStateFlow("")
    val historySearchQuery: StateFlow<String> = _historySearchQuery.asStateFlow()

    val sessions: StateFlow<List<ChatSessionEntity>> = _historySearchQuery
        .flatMapLatest { query -> repository.searchSessions(query) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val messages: StateFlow<List<ChatMessageEntity>> = _activeSessionId
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else repository.observeMessages(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val memories: StateFlow<List<MemoryFactEntity>> = repository.observeMemories()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val reminders: StateFlow<List<ReminderEntity>> = repository.observeReminders()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val automationHistory: StateFlow<List<AutomationHistoryEntity>> = automationHistoryManager.history
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppInfo>> = _installedApps.asStateFlow()

    private val _navigationEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val navigationEvents: SharedFlow<String> = _navigationEvents.asSharedFlow()

    private var announcedNotificationKeys = mutableSetOf<String>()

    val audioState: StateFlow<AudioSessionState> = audioController.state
    val audioOwner: StateFlow<AudioOwner> = audioController.activeOwner
    val audioAmplitude: StateFlow<Float> = audioController.amplitude
    val isMuted: StateFlow<Boolean> = audioController.isMuted
    val statusDetail: StateFlow<String> = audioController.statusDetail

    val partialTranscript: StateFlow<String> = voskEngine.partialTranscript
    val voskEngineLabel: StateFlow<String> = voskEngine.activeEngineLabel
    val voskDownloadState: StateFlow<VoskDownloadState> = voskEngine.downloadState
    val lastOfflineCommand = offlineCommandProcessor.lastMatchedCommand
    val supportedOfflineCommands = offlineCommandProcessor.supportedCommands

    val isScreenSharing: StateFlow<Boolean> = ScreenCaptureService.isSharing
    val latestScreenBitmap: StateFlow<Bitmap?> = ScreenCaptureService.latestFrame

    private val _isThinking = MutableStateFlow(false)
    val isThinking: StateFlow<Boolean> = _isThinking.asStateFlow()

    private val _streamingReply = MutableStateFlow("")
    val streamingReply: StateFlow<String> = _streamingReply.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private val _pendingSensitiveAction = MutableStateFlow<PendingSensitiveAction?>(null)
    val pendingSensitiveAction: StateFlow<PendingSensitiveAction?> = _pendingSensitiveAction.asStateFlow()

    private val _permissionSnapshot = MutableStateFlow(permissionManager.snapshot())
    val permissionSnapshot: StateFlow<PermissionSnapshot> = _permissionSnapshot.asStateFlow()

    private val _visionAnalysisText = MutableStateFlow("")
    val visionAnalysisText: StateFlow<String> = _visionAnalysisText.asStateFlow()

    private val _isVisionAnalyzing = MutableStateFlow(false)
    val isVisionAnalyzing: StateFlow<Boolean> = _isVisionAnalyzing.asStateFlow()

    private val _screenAnalysisText = MutableStateFlow("")
    val screenAnalysisText: StateFlow<String> = _screenAnalysisText.asStateFlow()

    private val _isScreenAnalyzing = MutableStateFlow(false)
    val isScreenAnalyzing: StateFlow<Boolean> = _isScreenAnalyzing.asStateFlow()

    private val _connectionTestResult = MutableStateFlow<ConnectionTestResult?>(null)
    val connectionTestResult: StateFlow<ConnectionTestResult?> = _connectionTestResult.asStateFlow()

    private val _isTestingConnection = MutableStateFlow(false)
    val isTestingConnection: StateFlow<Boolean> = _isTestingConnection.asStateFlow()

    private val _voskModels = MutableStateFlow(voskEngine.availableModels())
    val voskModels: StateFlow<List<VoskModelInfo>> = _voskModels.asStateFlow()

    private val connectivityManager =
        application.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val _isOnline = MutableStateFlow(checkCurrentConnectivity())
    val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            _isOnline.value = checkCurrentConnectivity()
        }

        override fun onLost(network: Network) {
            _isOnline.value = checkCurrentConnectivity()
        }

        override fun onCapabilitiesChanged(
            network: Network,
            networkCapabilities: NetworkCapabilities
        ) {
            _isOnline.value = checkCurrentConnectivity()
        }
    }

    val orbState: StateFlow<NovaOrbState> = combine(
        audioController.state,
        _isThinking,
        _lastError
    ) { audio, thinking, err ->
        when {
            audio == AudioSessionState.ERROR || err != null -> NovaOrbState.ERROR
            audio == AudioSessionState.SPEAKING -> NovaOrbState.SPEAKING
            audio == AudioSessionState.LISTENING_LIVE ||
                audio == AudioSessionState.LISTENING_OFFLINE -> NovaOrbState.LISTENING
            audio == AudioSessionState.CONNECTING_LIVE || thinking -> NovaOrbState.THINKING
            else -> NovaOrbState.IDLE
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, NovaOrbState.IDLE)

    val assistantStatusText: StateFlow<String> = combine(
        audioController.state,
        _isThinking,
        _isOnline,
        _lastError
    ) { audio, thinking, online, err ->
        resolveNovaStatusLabel(
            audioState = audio,
            isThinking = thinking,
            isOnline = online,
            hasError = err != null
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, "Ready")

    init {
        runCatching {
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            connectivityManager.registerNetworkCallback(request, networkCallback)
        }
        viewModelScope.launch {
            val session = repository.getOrCreateActiveSession()
            _activeSessionId.value = session.id
        }
        viewModelScope.launch {
            preferences.collect { prefs ->
                ttsEngine.configure(prefs.language, prefs.speechSpeed)
            }
        }
        viewModelScope.launch {
            NovaNotificationListenerService.notifications.collect { activeList ->
                val prefs = preferences.value
                if (!prefs.announceNotificationsAutomatically || !prefs.notificationsEnabled) {
                    announcedNotificationKeys = activeList.map { it.key }.toMutableSet()
                    return@collect
                }
                val allowed = prefs.allowedNotificationPackages
                val fresh = activeList.filter { item ->
                    !announcedNotificationKeys.contains(item.key) &&
                        (allowed.isEmpty() || allowed.contains(item.packageName))
                }
                announcedNotificationKeys.addAll(activeList.map { it.key })
                if (fresh.isNotEmpty() &&
                    audioController.state.value == AudioSessionState.IDLE &&
                    !audioController.isMuted.value
                ) {
                    val item = fresh.first()
                    ttsEngine.speak("Notification from ${item.appName}: ${item.title}. ${item.text}")
                }
            }
        }
        refreshInstalledApps()
    }

    private fun checkCurrentConnectivity(): Boolean {
        return runCatching {
            val active = connectivityManager.activeNetwork ?: return false
            val caps = connectivityManager.getNetworkCapabilities(active) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }.getOrDefault(true)
    }

    fun refreshPermissions() {
        _permissionSnapshot.value = permissionManager.snapshot()
    }

    fun clearError() {
        _lastError.value = null
        viewModelScope.launch {
            if (audioController.state.value == AudioSessionState.ERROR) {
                audioController.releaseOwnership(AudioOwner.NONE)
            }
        }
    }

    fun consumeSnackbar() {
        _snackbarMessage.value = null
    }

    fun showSnackbar(message: String) {
        _snackbarMessage.value = message
    }

    fun regenerateReply(assistantMessageId: Long) {
        val currentMessages = messages.value
        val targetIndex = currentMessages.indexOfFirst { it.id == assistantMessageId }
        val precedingUser = if (targetIndex > 0) {
            currentMessages.subList(0, targetIndex).lastOrNull { it.role == "user" }
        } else {
            currentMessages.lastOrNull { it.role == "user" }
        }
        val prompt = precedingUser?.content?.removePrefix("[Image] ")?.trim()
        if (!prompt.isNullOrBlank()) {
            sendUserMessage(prompt, source = "regenerate")
        }
    }

    fun sendUserMessage(text: String, source: String = "text") {
        val cleaned = text.trim()
        if (cleaned.isBlank()) return
        _lastError.value = null

        viewModelScope.launch {
            val sessionId = _activeSessionId.value ?: repository.getOrCreateActiveSession().id
                .also { _activeSessionId.value = it }

            repository.appendMessage(sessionId, role = "user", content = cleaned, source = source)

            // If Gemini Live is currently active, forward text into the live session too
            if (audioController.activeOwner.value == AudioOwner.GEMINI_LIVE) {
                aiEngine.sendLiveTextPrompt(cleaned)
                return@launch
            }

            // 1. Fast path: local natural device command routing
            val localOutcome = commandRouter.tryHandleNaturalCommand(cleaned, source = source)
            if (localOutcome != null && localOutcome.handled) {
                handleAutomationOutcome(sessionId, localOutcome)
                return@launch
            }

            // 2. Cloud Gemini streaming response
            streamCloudResponse(sessionId = sessionId, prompt = cleaned, source = source)
        }
    }

    private suspend fun streamCloudResponse(
        sessionId: Long,
        prompt: String,
        source: String
    ) {
        _isThinking.value = true
        _streamingReply.value = ""
        val historySnapshot = repository.getMessagesSnapshot(sessionId)
        val memorySnapshot = repository.getMemoriesSnapshot()

        aiEngine.streamTextReply(
            prompt = prompt,
            history = historySnapshot.dropLast(1),
            memories = memorySnapshot,
            prefs = preferences.value
        ).collect { event ->
            when (event) {
                is AiStreamEvent.Thinking -> _isThinking.value = true
                is AiStreamEvent.Chunk -> _streamingReply.value = event.accumulatedText
                is AiStreamEvent.ActionExecuted -> {
                    if (event.outcome.requiresConfirmation != null) {
                        _pendingSensitiveAction.value = event.outcome.requiresConfirmation
                    }
                    event.outcome.navigationTarget?.let { _navigationEvents.tryEmit(it) }
                    if (event.outcome.ocrRequestedOnScreen) {
                        analyzeCurrentScreen("Extract and transcribe all visible text from this screen accurately.")
                    }
                }
                is AiStreamEvent.Completed -> {
                    _isThinking.value = false
                    _streamingReply.value = ""
                    repository.appendMessage(
                        sessionId = sessionId,
                        role = "assistant",
                        content = event.finalText,
                        source = source,
                        commandBadge = event.commandBadge
                    )
                    if (preferences.value.autoSpeakResponses && !audioController.isMuted.value) {
                        ttsEngine.speak(event.finalText)
                    }
                }
                is AiStreamEvent.Error -> {
                    _isThinking.value = false
                    _streamingReply.value = ""
                    _lastError.value = event.message
                }
            }
        }
    }

    fun sendImageMessage(imageUri: Uri, prompt: String) {
        val cleanPrompt = prompt.trim().ifBlank {
            "Describe what is in this image clearly and helpfully."
        }
        _lastError.value = null

        viewModelScope.launch {
            val sessionId = _activeSessionId.value ?: repository.getOrCreateActiveSession().id
                .also { _activeSessionId.value = it }

            repository.appendMessage(
                sessionId = sessionId,
                role = "user",
                content = "[Image] $cleanPrompt",
                source = "chat_image"
            )

            _isThinking.value = true
            val bitmap = withContext(Dispatchers.IO) { decodeScaledBitmap(imageUri) }
            if (bitmap == null) {
                _isThinking.value = false
                _lastError.value = "Could not load the selected image."
                return@launch
            }

            val memories = repository.getMemoriesSnapshot()
            val result = aiEngine.analyzeImage(bitmap, cleanPrompt, preferences.value, memories)
            _isThinking.value = false

            result.fold(
                onSuccess = { reply ->
                    repository.appendMessage(
                        sessionId = sessionId,
                        role = "assistant",
                        content = reply,
                        source = "chat_image",
                        commandBadge = "IMAGE"
                    )
                    if (preferences.value.autoSpeakResponses && !audioController.isMuted.value) {
                        ttsEngine.speak(reply)
                    }
                },
                onFailure = { err ->
                    _lastError.value = err.localizedMessage ?: "Failed to analyze attached image."
                }
            )
        }
    }

    private fun decodeScaledBitmap(uri: Uri, maxDimension: Int = 1280): Bitmap? {
        val resolver = getApplication<Application>().contentResolver
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            val maxRaw = maxOf(bounds.outWidth, bounds.outHeight)
            var sampleSize = 1
            while (maxRaw > 0 && maxRaw / sampleSize > maxDimension) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, decodeOpts) }
        }.getOrNull()
    }

    private suspend fun handleAutomationOutcome(
        sessionId: Long,
        outcome: AutomationOutcome,
        source: String = "automation"
    ) {
        if (outcome.requiresConfirmation != null) {
            _pendingSensitiveAction.value = outcome.requiresConfirmation
        }
        outcome.navigationTarget?.let { _navigationEvents.tryEmit(it) }
        if (outcome.ocrRequestedOnScreen) {
            analyzeCurrentScreen("Extract and transcribe all visible text from this screen accurately.")
        }
        repository.appendMessage(
            sessionId = sessionId,
            role = "assistant",
            content = outcome.spokenResponse,
            source = source,
            commandBadge = outcome.commandName
        )
        if (preferences.value.autoSpeakResponses && !audioController.isMuted.value) {
            ttsEngine.speak(outcome.spokenResponse)
        }
    }

    fun confirmSensitiveAction() {
        val action = _pendingSensitiveAction.value ?: return
        _pendingSensitiveAction.value = null
        val resultMsg = commandRouter.confirmAndExecuteSensitiveAction(action)
        viewModelScope.launch {
            val sessionId = _activeSessionId.value ?: return@launch
            repository.appendMessage(
                sessionId = sessionId,
                role = "assistant",
                content = resultMsg,
                source = "automation",
                commandBadge = "CONFIRMED"
            )
            if (preferences.value.autoSpeakResponses && !audioController.isMuted.value) {
                ttsEngine.speak(resultMsg)
            }
        }
    }

    fun dismissSensitiveAction() {
        _pendingSensitiveAction.value = null
        _snackbarMessage.value = "Action cancelled."
    }

    fun toggleLiveVoice() {
        refreshPermissions()
        if (!_permissionSnapshot.value.microphoneGranted) {
            _lastError.value = "Microphone permission is required for voice conversations."
            return
        }
        _lastError.value = null
        viewModelScope.launch {
            if (audioController.activeOwner.value == AudioOwner.GEMINI_LIVE) {
                aiEngine.stopLiveSession()
            } else {
                val sessionId = _activeSessionId.value ?: repository.getOrCreateActiveSession().id
                    .also { _activeSessionId.value = it }
                val memorySnapshot = repository.getMemoriesSnapshot()
                aiEngine.startLiveSession(
                    prefs = preferences.value,
                    memories = memorySnapshot,
                    onTranscriptUpdate = { role, chunk ->
                        viewModelScope.launch {
                            repository.appendMessage(sessionId, role, chunk, source = "voice_live")
                        }
                    },
                    onActionExecuted = { outcome ->
                        viewModelScope.launch {
                            if (outcome.requiresConfirmation != null) {
                                _pendingSensitiveAction.value = outcome.requiresConfirmation
                            }
                            outcome.navigationTarget?.let { _navigationEvents.tryEmit(it) }
                            if (outcome.ocrRequestedOnScreen) {
                                analyzeCurrentScreen("Extract and transcribe all visible text from this screen accurately.")
                            }
                            repository.appendMessage(
                                sessionId = sessionId,
                                role = "assistant",
                                content = outcome.spokenResponse,
                                source = "voice_live",
                                commandBadge = outcome.commandName
                            )
                        }
                    },
                    onError = { err ->
                        _lastError.value = err
                    }
                )
            }
        }
    }

    fun toggleOfflineVoice() {
        refreshPermissions()
        if (!_permissionSnapshot.value.microphoneGranted) {
            _lastError.value = "Microphone permission is required for offline speech recognition."
            return
        }
        _lastError.value = null
        viewModelScope.launch {
            if (audioController.activeOwner.value == AudioOwner.VOSK_OFFLINE) {
                offlineCommandProcessor.stopCommandListening()
            } else {
                val onlineNow = _isOnline.value
                offlineCommandProcessor.startCommandListening(
                    languageCode = preferences.value.voskLanguage,
                    isOnline = onlineNow,
                    useFocusedGrammar = !onlineNow,
                    onProcessed = { transcript, result ->
                        viewModelScope.launch {
                            val cleaned = transcript.trim()
                            if (cleaned.isBlank()) return@launch
                            val sessionId = _activeSessionId.value
                                ?: repository.getOrCreateActiveSession().id.also { _activeSessionId.value = it }

                            repository.appendMessage(
                                sessionId = sessionId,
                                role = "user",
                                content = cleaned,
                                source = "voice_offline"
                            )

                            when (result) {
                                is OfflineProcessingResult.Executed -> {
                                    handleAutomationOutcome(
                                        sessionId = sessionId,
                                        outcome = result.outcome,
                                        source = "voice_offline"
                                    )
                                }
                                is OfflineProcessingResult.UnmatchedOffline -> {
                                    repository.appendMessage(
                                        sessionId = sessionId,
                                        role = "assistant",
                                        content = result.guidance,
                                        source = "voice_offline",
                                        commandBadge = "OFFLINE"
                                    )
                                    if (preferences.value.autoSpeakResponses && !audioController.isMuted.value) {
                                        ttsEngine.speak(result.guidance)
                                    }
                                }
                                is OfflineProcessingResult.ForwardToCloud -> {
                                    streamCloudResponse(
                                        sessionId = sessionId,
                                        prompt = result.transcript,
                                        source = "voice_offline"
                                    )
                                }
                            }
                        }
                    },
                    onError = { err ->
                        _lastError.value = err
                    }
                )
            }
        }
    }

    fun stopAllSpeechAndListening() {
        viewModelScope.launch {
            audioController.interruptAll("Stopped")
            _isThinking.value = false
        }
    }

    fun toggleMute() {
        val nowMuted = audioController.toggleMute()
        if (nowMuted) {
            ttsEngine.stopImmediately()
        }
        _snackbarMessage.value = if (nowMuted) "Microphone & TTS muted" else "Audio unmuted"
    }

    fun speakMessage(text: String) {
        ttsEngine.speak(text, flush = true)
    }

    fun stopSpeaking() {
        ttsEngine.stopImmediately()
    }

    // Camera Vision
    fun analyzeCameraFrame(bitmap: Bitmap, question: String) {
        val prompt = question.trim().ifBlank {
            "Describe what you see in this scene clearly, highlight key objects or readable text, and offer helpful insights."
        }
        viewModelScope.launch {
            _isVisionAnalyzing.value = true
            _visionAnalysisText.value = ""
            val mems = repository.getMemoriesSnapshot()
            val res = aiEngine.analyzeImage(bitmap, prompt, preferences.value, mems)
            _isVisionAnalyzing.value = false
            res.fold(
                onSuccess = { text ->
                    _visionAnalysisText.value = text
                    val sessionId = _activeSessionId.value ?: repository.getOrCreateActiveSession().id
                    repository.appendMessage(sessionId, "user", "[Camera Vision] $prompt", source = "vision")
                    repository.appendMessage(sessionId, "assistant", text, source = "vision", commandBadge = "VISION")
                    if (preferences.value.autoSpeakResponses && !audioController.isMuted.value) {
                        ttsEngine.speak(text)
                    }
                },
                onFailure = { err ->
                    _visionAnalysisText.value = "Error: ${err.localizedMessage ?: "Failed to analyze image."}"
                }
            )
        }
    }

    // Screen Sharing & Screen Analysis
    fun startScreenSharing(resultCode: Int, data: Intent) {
        val intent = Intent(getApplication(), ScreenCaptureService::class.java).apply {
            action = ScreenCaptureService.ACTION_START
            putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, resultCode)
            putExtra(ScreenCaptureService.EXTRA_RESULT_DATA, data)
        }
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            getApplication<Application>().startForegroundService(intent)
        } else {
            getApplication<Application>().startService(intent)
        }
        _snackbarMessage.value = "Screen sharing started."
    }

    fun stopScreenSharing() {
        ScreenCaptureService.stop(getApplication())
        _snackbarMessage.value = "Screen sharing stopped."
    }

    fun analyzeCurrentScreen(question: String) {
        val frame = latestScreenBitmap.value
        if (frame == null) {
            _screenAnalysisText.value = "No captured screen frame yet. Start screen sharing first."
            return
        }
        val prompt = question.trim().ifBlank {
            "Explain the visible screen content, extract key text, summarize UI elements, and answer clearly."
        }
        viewModelScope.launch {
            _isScreenAnalyzing.value = true
            val mems = repository.getMemoriesSnapshot()
            val res = aiEngine.analyzeImage(frame, prompt, preferences.value, mems)
            _isScreenAnalyzing.value = false
            res.fold(
                onSuccess = { text ->
                    _screenAnalysisText.value = text
                    val sessionId = _activeSessionId.value ?: repository.getOrCreateActiveSession().id
                    repository.appendMessage(sessionId, "user", "[Screen Analysis] $prompt", source = "screen")
                    repository.appendMessage(sessionId, "assistant", text, source = "screen", commandBadge = "SCREEN")
                    if (preferences.value.autoSpeakResponses && !audioController.isMuted.value) {
                        ttsEngine.speak(text)
                    }
                },
                onFailure = { err ->
                    _screenAnalysisText.value = "Error: ${err.localizedMessage ?: "Screen analysis failed."}"
                }
            )
        }
    }

    // History & Memory
    fun selectSession(sessionId: Long) {
        _activeSessionId.value = sessionId
    }

    fun createNewSession() {
        viewModelScope.launch {
            val created = repository.createNewSession("New Conversation")
            _activeSessionId.value = created.id
        }
    }

    fun updateHistorySearch(query: String) {
        _historySearchQuery.value = query
    }

    fun deleteSession(sessionId: Long) {
        viewModelScope.launch {
            repository.deleteSession(sessionId)
            if (_activeSessionId.value == sessionId) {
                _activeSessionId.value = repository.getOrCreateActiveSession().id
            }
        }
    }

    fun clearAllHistory() {
        viewModelScope.launch {
            repository.clearAllSessions()
            _activeSessionId.value = repository.createNewSession("New Conversation").id
            _snackbarMessage.value = "Conversation history cleared."
        }
    }

    fun addMemory(category: String, content: String) {
        viewModelScope.launch {
            repository.saveMemory(category, content)
            _snackbarMessage.value = "Saved to NOVA memory."
        }
    }

    fun deleteMemory(id: Long) {
        viewModelScope.launch { repository.deleteMemory(id) }
    }

    fun clearAllMemories() {
        viewModelScope.launch {
            repository.clearAllMemories()
            _snackbarMessage.value = "Assistant memory cleared."
        }
    }

    fun toggleReminder(id: Long, completed: Boolean) {
        viewModelScope.launch { repository.toggleReminder(id, completed) }
    }

    fun deleteReminder(id: Long) {
        viewModelScope.launch { repository.deleteReminder(id) }
    }

    // Settings & AI Configuration
    fun setLanguage(lang: String) = viewModelScope.launch { prefsRepo.setLanguage(lang) }
    fun setThemeMode(mode: NovaThemeMode) = viewModelScope.launch { prefsRepo.setThemeMode(mode) }
    fun setVoiceName(voice: String) = viewModelScope.launch { prefsRepo.setVoiceName(voice) }
    fun setSpeechSpeed(speed: Float) = viewModelScope.launch { prefsRepo.setSpeechSpeed(speed) }
    fun setTextModel(model: String) = viewModelScope.launch { prefsRepo.setTextModel(model) }
    fun setLiveModel(model: String) = viewModelScope.launch { prefsRepo.setLiveModel(model) }
    fun setUseCustomApiKey(enabled: Boolean) = viewModelScope.launch { prefsRepo.setUseCustomApiKey(enabled) }
    fun setAutoSpeak(enabled: Boolean) = viewModelScope.launch { prefsRepo.setAutoSpeakResponses(enabled) }
    fun setPreferOfflineSpeech(enabled: Boolean) = viewModelScope.launch { prefsRepo.setPreferOfflineSpeech(enabled) }
    fun setAutoListenOnLaunch(enabled: Boolean) = viewModelScope.launch { prefsRepo.setAutoListenOnLaunch(enabled) }
    fun setNotificationsEnabled(enabled: Boolean) = viewModelScope.launch { prefsRepo.setNotificationsEnabled(enabled) }
    fun setVoskLanguage(code: String) = viewModelScope.launch { prefsRepo.setVoskLanguage(code) }
    fun setBatterySaverMode(enabled: Boolean) = viewModelScope.launch { prefsRepo.setBatterySaverMode(enabled) }
    fun setAccessibilityAutomationEnabled(enabled: Boolean) = viewModelScope.launch {
        prefsRepo.setAccessibilityAutomationEnabled(enabled)
    }
    fun setAnnounceNotificationsAutomatically(enabled: Boolean) = viewModelScope.launch {
        prefsRepo.setAnnounceNotificationsAutomatically(enabled)
    }
    fun toggleNotificationAllowedPackage(packageName: String) = viewModelScope.launch {
        val current = preferences.value.allowedNotificationPackages.toMutableSet()
        if (!current.add(packageName)) {
            current.remove(packageName)
        }
        prefsRepo.setAllowedNotificationPackages(current)
    }
    fun clearNotificationPackageFilter() = viewModelScope.launch {
        prefsRepo.setAllowedNotificationPackages(emptySet())
    }
    fun clearAutomationHistory() = viewModelScope.launch {
        automationHistoryManager.clear()
        _snackbarMessage.value = "Automation history cleared."
    }
    fun refreshInstalledApps() = viewModelScope.launch(Dispatchers.IO) {
        _installedApps.value = appLauncher.getInstalledApps()
    }
    fun executeQuickControl(commandId: String, args: Map<String, String> = emptyMap()) {
        viewModelScope.launch {
            val outcome = commandRouter.executeCommand(commandId, args, rawInput = commandId, source = "settings")
            _snackbarMessage.value = outcome.spokenResponse
            if (outcome.requiresConfirmation != null) {
                _pendingSensitiveAction.value = outcome.requiresConfirmation
            }
        }
    }

    fun saveCustomApiKey(apiKey: String) {
        secureVault.saveCustomGeminiApiKey(apiKey)
        _snackbarMessage.value = if (apiKey.isBlank()) {
            "Custom API key removed; using Firebase AI Logic."
        } else {
            "Custom API key encrypted and saved in Keystore."
        }
    }

    fun hasCustomApiKey(): Boolean = secureVault.hasCustomGeminiApiKey()

    fun testAiConnection() {
        viewModelScope.launch {
            _isTestingConnection.value = true
            _connectionTestResult.value = aiEngine.testConnection(preferences.value)
            _isTestingConnection.value = false
        }
    }

    fun downloadVoskModel(info: VoskModelInfo) {
        viewModelScope.launch {
            voskEngine.downloadModel(info)
            _voskModels.value = voskEngine.availableModels()
        }
    }

    fun importVoskZip(uri: Uri, code: String) {
        viewModelScope.launch {
            voskEngine.importModelZip(uri, code)
            _voskModels.value = voskEngine.availableModels()
        }
    }

    fun deleteVoskModel(code: String) {
        voskEngine.deleteModel(code)
        _voskModels.value = voskEngine.availableModels()
    }

    fun wipeAllUserData() {
        viewModelScope.launch {
            repository.clearAllData()
            secureVault.wipeAllSecrets()
            prefsRepo.resetDefaults()
            _activeSessionId.value = repository.createNewSession("New Conversation").id
            _snackbarMessage.value = "All local data and encrypted secrets wiped."
        }
    }

    fun triggerSosConfirmation() {
        _pendingSensitiveAction.value =
            PendingSensitiveAction.EmergencySos(preferences.value.sosEmergencyNumber)
    }

    fun openSystemPermissionScreen(type: String) {
        val intent = when (type) {
            "write_settings" -> permissionManager.openWriteSettingsIntent()
            "notification_listener" -> permissionManager.openNotificationListenerIntent()
            "notification_policy" -> permissionManager.openNotificationPolicyIntent()
            "accessibility" -> permissionManager.openAccessibilitySettingsIntent()
            else -> permissionManager.openAppSettingsIntent()
        }
        getApplication<Application>().startActivity(intent)
    }

    override fun onCleared() {
        super.onCleared()
        runCatching { connectivityManager.unregisterNetworkCallback(networkCallback) }
        ttsEngine.shutdown()
    }
}
