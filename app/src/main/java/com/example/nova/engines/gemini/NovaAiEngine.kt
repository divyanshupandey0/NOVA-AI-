package com.example.nova.engines.gemini

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.util.Base64
import android.util.Log
import com.example.nova.core.common.NovaConfig
import com.example.nova.core.database.ChatMessageEntity
import com.example.nova.core.database.MemoryFactEntity
import com.example.nova.core.database.UserPreferences
import com.example.nova.core.network.NetworkModule
import com.example.nova.core.security.SecureVault
import com.example.nova.engines.audio.AudioOwner
import com.example.nova.engines.audio.AudioSessionController
import com.example.nova.engines.audio.AudioSessionState
import com.example.nova.services.automation.AutomationOutcome
import com.example.nova.services.automation.CommandRouter
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.FunctionCallPart
import com.google.firebase.ai.type.FunctionResponsePart
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.InlineData
import com.google.firebase.ai.type.InlineDataPart
import com.google.firebase.ai.type.LiveServerContent
import com.google.firebase.ai.type.LiveServerToolCall
import com.google.firebase.ai.type.LiveSession
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.TextPart
import com.google.firebase.ai.type.Voice
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.liveGenerationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import kotlin.math.sqrt

private const val TAG = "NovaAiEngine"

sealed interface AiStreamEvent {
    data object Thinking : AiStreamEvent
    data class Chunk(val accumulatedText: String) : AiStreamEvent
    data class Completed(val finalText: String, val commandBadge: String? = null) : AiStreamEvent
    data class ActionExecuted(val outcome: AutomationOutcome) : AiStreamEvent
    data class Error(val message: String) : AiStreamEvent
}

data class ConnectionTestResult(
    val success: Boolean,
    val providerLabel: String,
    val latencyMs: Long,
    val message: String
)

/**
 * Modular Gemini AI engine supporting:
 * 1. Firebase AI Logic (`Firebase.ai`) with App Check (zero client-side API key needed).
 * 2. Optional user-supplied API key HTTPS mode when configured in Settings -> AI & API.
 * 3. Gemini Live real-time bidirectional 16kHz/24kHz audio-to-audio with Aoede voice,
 *    barge-in interruption handling, automatic reconnection, and function calling.
 */
@OptIn(PublicPreviewAPI::class)
class NovaAiEngine(
    private val context: Context,
    private val secureVault: SecureVault,
    private val audioSessionController: AudioSessionController,
    private val commandRouter: CommandRouter,
    private val onMemorySaved: suspend (category: String, content: String) -> Unit
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var liveSession: LiveSession? = null
    private var liveReceiveJob: Job? = null
    private var liveAudioSendJob: Job? = null
    private var audioRecord: AudioRecord? = null
    private var audioTrack: AudioTrack? = null
    private var activeLivePrefs: UserPreferences? = null

    private val _liveTranscript = MutableStateFlow("")
    val liveTranscript: StateFlow<String> = _liveTranscript.asStateFlow()

    private val _liveStatus = MutableStateFlow("Live standby")
    val liveStatus: StateFlow<String> = _liveStatus.asStateFlow()

    init {
        audioSessionController.registerReleaseHandler(AudioOwner.GEMINI_LIVE) {
            stopLiveSessionInternal()
        }
    }

    fun streamTextReply(
        prompt: String,
        history: List<ChatMessageEntity>,
        memories: List<MemoryFactEntity>,
        prefs: UserPreferences
    ): Flow<AiStreamEvent> = flow {
        emit(AiStreamEvent.Thinking)

        val systemInstructionText = buildSystemPrompt(prefs, memories)

        // Optional user-configured custom API key path
        val customKey = secureVault.getCustomGeminiApiKey()
        if (prefs.useCustomApiKey && customKey.isNotBlank()) {
            val result = callCustomKeyRest(
                apiKey = customKey,
                modelName = prefs.textModel,
                systemPrompt = systemInstructionText,
                history = history,
                userPrompt = prompt
            )
            result.fold(
                onSuccess = { text -> emit(AiStreamEvent.Completed(text)) },
                onFailure = { err -> emit(AiStreamEvent.Error(err.localizedMessage ?: "Custom API call failed.")) }
            )
            return@flow
        }

        // Primary path: Firebase AI Logic (`Firebase.ai`)
        try {
            val model = Firebase.ai.generativeModel(
                modelName = prefs.textModel,
                generationConfig = generationConfig {
                    temperature = 0.7f
                },
                systemInstruction = content { text(systemInstructionText) },
                tools = NovaTools.allTools()
            )

            val chatHistory = history.takeLast(14).map { msg ->
                val role = if (msg.role == "user") "user" else "model"
                content(role) { text(msg.content) }
            }
            val chat = model.startChat(history = chatHistory)
            val accumulated = StringBuilder()
            var executedBadge: String? = null

            withTimeout(60_000L) {
                chat.sendMessageStream(prompt).collect { chunk ->
                    val calls = chunk.functionCalls
                    if (calls.isNotEmpty()) {
                        for (call in calls) {
                            val outcome = dispatchFunctionCall(call)
                            emit(AiStreamEvent.ActionExecuted(outcome))
                            executedBadge = outcome.commandName
                            if (accumulated.isEmpty()) {
                                accumulated.append(outcome.spokenResponse)
                                emit(AiStreamEvent.Chunk(accumulated.toString()))
                            }
                        }
                    }
                    val piece = chunk.text.orEmpty()
                    if (piece.isNotEmpty()) {
                        accumulated.append(piece)
                        emit(AiStreamEvent.Chunk(accumulated.toString()))
                    }
                }
            }

            if (accumulated.isNotBlank()) {
                emit(AiStreamEvent.Completed(accumulated.toString(), executedBadge))
            } else {
                emit(AiStreamEvent.Error("NOVA received an empty response. Please try again."))
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Firebase AI request timed out", e)
            emit(AiStreamEvent.Error("Request timed out after 60 seconds. Check your network and try again."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Firebase AI generation failed", e)
            emit(AiStreamEvent.Error(e.localizedMessage ?: "AI generation failed."))
        }
    }

    suspend fun analyzeImage(
        bitmap: Bitmap,
        prompt: String,
        prefs: UserPreferences,
        memories: List<MemoryFactEntity>
    ): Result<String> = withContext(Dispatchers.IO) {
        val scaled = scaleBitmapForPayload(bitmap)
        val systemText = buildSystemPrompt(prefs, memories)

        val customKey = secureVault.getCustomGeminiApiKey()
        if (prefs.useCustomApiKey && customKey.isNotBlank()) {
            return@withContext callCustomKeyVision(
                apiKey = customKey,
                modelName = prefs.textModel,
                systemPrompt = systemText,
                prompt = prompt,
                bitmap = scaled
            )
        }

        try {
            val model = Firebase.ai.generativeModel(
                modelName = prefs.textModel,
                systemInstruction = content { text(systemText) }
            )
            val response = withTimeout(60_000L) {
                model.generateContent(
                    content {
                        image(scaled)
                        text(prompt)
                    }
                )
            }
            val text = response.text
            if (!text.isNullOrBlank()) {
                Result.success(text)
            } else {
                Result.failure(IllegalStateException("Model returned an empty visual analysis."))
            }
        } catch (e: TimeoutCancellationException) {
            Result.failure(IllegalStateException("Visual analysis timed out after 60 seconds."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Vision analysis failed", e)
            Result.failure(e)
        }
    }

    suspend fun testConnection(prefs: UserPreferences): ConnectionTestResult =
        withContext(Dispatchers.IO) {
            val start = System.currentTimeMillis()
            val customKey = secureVault.getCustomGeminiApiKey()
            if (prefs.useCustomApiKey && customKey.isNotBlank()) {
                val res = callCustomKeyRest(
                    apiKey = customKey,
                    modelName = prefs.textModel,
                    systemPrompt = "Reply with only: OK",
                    history = emptyList(),
                    userPrompt = "Ping"
                )
                val elapsed = System.currentTimeMillis() - start
                return@withContext res.fold(
                    onSuccess = {
                        ConnectionTestResult(
                            success = true,
                            providerLabel = "Custom Gemini API Key (${prefs.textModel})",
                            latencyMs = elapsed,
                            message = "Connected successfully in ${elapsed}ms."
                        )
                    },
                    onFailure = { err ->
                        ConnectionTestResult(
                            success = false,
                            providerLabel = "Custom Gemini API Key",
                            latencyMs = elapsed,
                            message = err.localizedMessage ?: "Connection failed"
                        )
                    }
                )
            }

            try {
                val model = Firebase.ai.generativeModel(modelName = prefs.textModel)
                val response = withTimeout(30_000L) {
                    model.generateContent("Reply with only: NOVA_READY")
                }
                val elapsed = System.currentTimeMillis() - start
                val reply = response.text.orEmpty().trim()
                ConnectionTestResult(
                    success = reply.isNotBlank(),
                    providerLabel = "Firebase AI Logic (${prefs.textModel})",
                    latencyMs = elapsed,
                    message = if (reply.isNotBlank()) {
                        "Verified in ${elapsed}ms ($reply)."
                    } else {
                        "Empty response received."
                    }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val elapsed = System.currentTimeMillis() - start
                Log.e(TAG, "Connection test failed", e)
                ConnectionTestResult(
                    success = false,
                    providerLabel = "Firebase AI Logic (${prefs.textModel})",
                    latencyMs = elapsed,
                    message = e.localizedMessage ?: "Connection error"
                )
            }
        }

    @SuppressLint("MissingPermission")
    suspend fun startLiveSession(
        prefs: UserPreferences,
        memories: List<MemoryFactEntity>,
        onTranscriptUpdate: (role: String, text: String) -> Unit,
        onActionExecuted: (AutomationOutcome) -> Unit,
        onError: (String) -> Unit
    ) {
        activeLivePrefs = prefs
        audioSessionController.acquireOwnership(
            owner = AudioOwner.GEMINI_LIVE,
            initialState = AudioSessionState.CONNECTING_LIVE,
            detail = "Connecting Live (${prefs.voiceName})..."
        )
        _liveStatus.value = "Connecting to ${prefs.liveModel}..."
        _liveTranscript.value = ""

        try {
            val systemPrompt = buildSystemPrompt(prefs, memories)
            val liveModel = Firebase.ai(backend = GenerativeBackend.googleAI()).liveModel(
                modelName = prefs.liveModel,
                generationConfig = liveGenerationConfig {
                    responseModality = ResponseModality.AUDIO
                    speechConfig = SpeechConfig(voice = Voice(prefs.voiceName))
                },
                systemInstruction = content { text(systemPrompt) },
                tools = NovaTools.allTools()
            )

            val session = withTimeout(25_000L) {
                liveModel.connect()
            }
            liveSession = session
            audioSessionController.updateState(
                AudioOwner.GEMINI_LIVE,
                AudioSessionState.LISTENING_LIVE,
                "Live • ${prefs.voiceName}"
            )
            _liveStatus.value = "Live Connected (${prefs.voiceName})"

            startAudioPlaybackTrack()
            startMicrophoneStreaming(session, onError)
            startReceivingLoop(session, onTranscriptUpdate, onActionExecuted, onError)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start Gemini Live session", e)
            stopLiveSessionInternal()
            audioSessionController.releaseOwnership(AudioOwner.GEMINI_LIVE, AudioSessionState.ERROR)
            val msg = e.localizedMessage ?: "Unable to connect Gemini Live."
            _liveStatus.value = "Live Error: $msg"
            onError(msg)
        }
    }

    @SuppressLint("MissingPermission")
    private fun startMicrophoneStreaming(
        session: LiveSession,
        onError: (String) -> Unit
    ) {
        liveAudioSendJob?.cancel()
        liveAudioSendJob = scope.launch {
            val sampleRate = 16000
            val minBuffer = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(3200)

            val recorder = AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuffer * 2
            )
            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                onError("Microphone initialization failed for Live audio.")
                return@launch
            }
            audioRecord = recorder
            recorder.startRecording()

            val buffer = ByteArray(1280) // 40ms chunks at 16kHz 16-bit mono
            try {
                while (isActive && liveSession === session) {
                    val read = recorder.read(buffer, 0, buffer.size)
                    if (read > 0) {
                        if (audioSessionController.isMuted.value) {
                            audioSessionController.updateAmplitude(0f)
                            delay(35L)
                            continue
                        }
                        val rms = computeNormalizedRms(buffer, read)
                        if (audioSessionController.state.value == AudioSessionState.LISTENING_LIVE) {
                            audioSessionController.updateAmplitude(rms)
                        }
                        val chunk = buffer.copyOf(read)
                        runCatching {
                            session.sendAudioRealtime(InlineData(chunk, "audio/pcm"))
                        }
                    }
                }
            } finally {
                runCatching {
                    recorder.stop()
                    recorder.release()
                }
                if (audioRecord === recorder) audioRecord = null
            }
        }
    }

    private fun startReceivingLoop(
        session: LiveSession,
        onTranscriptUpdate: (String, String) -> Unit,
        onActionExecuted: (AutomationOutcome) -> Unit,
        onError: (String) -> Unit
    ) {
        liveReceiveJob?.cancel()
        liveReceiveJob = scope.launch {
            var retryAttempts = 0
            while (isActive && liveSession === session) {
                try {
                    session.receive().collect { message ->
                        retryAttempts = 0
                        when (message) {
                            is LiveServerContent -> {
                                if (message.interrupted) {
                                    // Barge-in detected: stop stale audio playback immediately
                                    flushPlaybackTrack()
                                    audioSessionController.updateState(
                                        AudioOwner.GEMINI_LIVE,
                                        AudioSessionState.LISTENING_LIVE,
                                        "Listening..."
                                    )
                                }

                                val inputTranscript = message.inputTranscription?.text
                                if (!inputTranscript.isNullOrBlank()) {
                                    onTranscriptUpdate("user", inputTranscript)
                                }

                                val outputTranscript = message.outputTranscription?.text
                                if (!outputTranscript.isNullOrBlank()) {
                                    _liveTranscript.value = (_liveTranscript.value + " " + outputTranscript).trim()
                                    onTranscriptUpdate("assistant", outputTranscript)
                                }

                                message.content?.parts?.forEach { part ->
                                    when (part) {
                                        is InlineDataPart -> {
                                            val audioBytes = part.inlineData
                                            if (audioBytes.isNotEmpty()) {
                                                audioSessionController.updateState(
                                                    AudioOwner.GEMINI_LIVE,
                                                    AudioSessionState.SPEAKING,
                                                    "NOVA Speaking"
                                                )
                                                audioSessionController.updateAmplitude(
                                                    computeNormalizedRms(audioBytes, audioBytes.size)
                                                )
                                                writePlaybackAudio(audioBytes)
                                            }
                                        }
                                        is TextPart -> {
                                            val text = part.text
                                            if (text.isNotBlank() && !part.isThought) {
                                                _liveTranscript.value = (_liveTranscript.value + " " + text).trim()
                                                onTranscriptUpdate("assistant", text)
                                            }
                                        }
                                    }
                                }

                                if (message.turnComplete) {
                                    audioSessionController.updateState(
                                        AudioOwner.GEMINI_LIVE,
                                        AudioSessionState.LISTENING_LIVE,
                                        "Live • Listening"
                                    )
                                    audioSessionController.updateAmplitude(0.12f)
                                }
                            }
                            is LiveServerToolCall -> {
                                for (call in message.functionCalls) {
                                    val outcome = dispatchFunctionCall(call)
                                    onActionExecuted(outcome)
                                    val toolReply = FunctionResponsePart(
                                        name = call.name,
                                        response = JsonObject(
                                            mapOf(
                                                "handled" to JsonPrimitive(outcome.handled),
                                                "command" to JsonPrimitive(outcome.commandName),
                                                "message" to JsonPrimitive(outcome.spokenResponse)
                                            )
                                        )
                                    )
                                    runCatching { session.sendFunctionResponse(listOf(toolReply)) }
                                }
                            }
                            else -> Unit
                        }
                    }
                    break
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "Live receive stream error", e)
                    if (retryAttempts < 1 && isActive && liveSession === session) {
                        retryAttempts++
                        _liveStatus.value = "Reconnecting Live..."
                        delay(1000L)
                    } else {
                        stopLiveSessionInternal()
                        audioSessionController.releaseOwnership(
                            AudioOwner.GEMINI_LIVE,
                            AudioSessionState.ERROR
                        )
                        onError("Live connection dropped: ${e.localizedMessage ?: "network error"}")
                        break
                    }
                }
            }
        }
    }

    suspend fun sendLiveTextPrompt(text: String) {
        val session = liveSession ?: return
        runCatching { session.send(text) }
    }

    suspend fun sendLiveVideoFrame(bitmap: Bitmap) {
        val session = liveSession ?: return
        val scaled = scaleBitmapForPayload(bitmap, maxDim = 768)
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 75, out)
        runCatching {
            session.sendVideoRealtime(InlineData(out.toByteArray(), "image/jpeg"))
        }
    }

    suspend fun stopLiveSession() {
        stopLiveSessionInternal()
        audioSessionController.releaseOwnership(AudioOwner.GEMINI_LIVE)
        _liveStatus.value = "Live standby"
    }

    private suspend fun stopLiveSessionInternal() {
        liveAudioSendJob?.cancel()
        liveAudioSendJob = null
        liveReceiveJob?.cancel()
        liveReceiveJob = null
        val session = liveSession
        liveSession = null
        runCatching { session?.close() }
        runCatching {
            audioRecord?.stop()
            audioRecord?.release()
        }
        audioRecord = null
        runCatching {
            audioTrack?.pause()
            audioTrack?.flush()
            audioTrack?.release()
        }
        audioTrack = null
    }

    private fun startAudioPlaybackTrack() {
        val sampleRate = 24000
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4800)

        audioTrack = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .build()
            )
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setBufferSizeInBytes(minBuf * 2)
            .build()
            .apply { play() }
    }

    private fun writePlaybackAudio(bytes: ByteArray) {
        val track = audioTrack ?: return
        runCatching {
            if (track.playState != AudioTrack.PLAYSTATE_PLAYING) {
                track.play()
            }
            track.write(bytes, 0, bytes.size)
        }
    }

    private fun flushPlaybackTrack() {
        val track = audioTrack ?: return
        runCatching {
            track.pause()
            track.flush()
            track.play()
        }
    }

    private suspend fun dispatchFunctionCall(call: FunctionCallPart): AutomationOutcome {
        return when (call.name) {
            "executeDeviceAction" -> {
                val cmd = call.args["command"]?.jsonPrimitive?.content.orEmpty()
                val target = call.args["target"]?.jsonPrimitive?.content.orEmpty()
                val msg = call.args["message"]?.jsonPrimitive?.content.orEmpty()
                val valueArg = call.args["value"]?.jsonPrimitive?.content.orEmpty()
                val argsMap = buildMap {
                    put("app_name", target)
                    put("query", target)
                    put("target", target)
                    put("recipient", target)
                    put("contact", target)
                    put("city", target)
                    put("section", target)
                    put("message", msg)
                    put("text", msg.ifBlank { target })
                    put("label", msg)
                    put("action", msg.ifBlank { target })
                    if (valueArg.isNotBlank()) {
                        put("percent", valueArg.filter { it.isDigit() })
                        put("direction", valueArg)
                        put("state", valueArg)
                    }
                }
                commandRouter.executeCommand(
                    command = cmd,
                    args = argsMap,
                    rawInput = listOf(cmd, target, msg, valueArg).filter { it.isNotBlank() }.joinToString(" "),
                    source = "gemini_tool"
                )
            }
            "saveMemoryFact" -> {
                val category = call.args["category"]?.jsonPrimitive?.content ?: "note"
                val fact = call.args["content"]?.jsonPrimitive?.content.orEmpty()
                onMemorySaved(category, fact)
                AutomationOutcome(true, "MEMORY_SAVED", "Got it, I'll remember that: $fact")
            }
            "createReminder" -> {
                val title = call.args["title"]?.jsonPrimitive?.content ?: "Reminder"
                val minutes = call.args["minutes"]?.jsonPrimitive?.content ?: "15"
                commandRouter.executeCommand(
                    "SET_REMINDER",
                    mapOf("title" to title, "minutes" to minutes)
                )
            }
            "getWeather" -> {
                val city = call.args["city"]?.jsonPrimitive?.content ?: "New Delhi"
                commandRouter.executeCommand("WEATHER", mapOf("city" to city))
            }
            "webSearch" -> {
                val query = call.args["query"]?.jsonPrimitive?.content.orEmpty()
                commandRouter.executeCommand("WEB_SEARCH", mapOf("query" to query))
            }
            else -> AutomationOutcome(false, call.name, "Unsupported tool call.")
        }
    }

    private fun buildSystemPrompt(
        prefs: UserPreferences,
        memories: List<MemoryFactEntity>
    ): String {
        val memorySection = if (memories.isEmpty()) {
            "No saved user memories yet."
        } else {
            memories.take(15).joinToString("\n") { "- [${it.category}] ${it.content}" }
        }
        return """
${NovaConfig.NOVA_SYSTEM_PROMPT}

Preferred Language Setting: ${prefs.language}
Preferred Voice Persona: ${prefs.voiceName} (warm, soft, conversational Indian-English/Hindi/Hinglish tone).
Saved Assistant Memory:
$memorySection
        """.trim()
    }

    private fun computeNormalizedRms(pcm16: ByteArray, length: Int): Float {
        if (length < 2) return 0f
        var sumSq = 0.0
        var samples = 0
        var i = 0
        while (i + 1 < length) {
            val lo = pcm16[i].toInt() and 0xFF
            val hi = pcm16[i + 1].toInt()
            val sample = (hi shl 8) or lo
            sumSq += sample * sample.toDouble()
            samples++
            i += 2
        }
        if (samples == 0) return 0f
        val rms = sqrt(sumSq / samples) / 32768.0
        return (rms * 5.0).toFloat().coerceIn(0f, 1f)
    }

    private fun scaleBitmapForPayload(bitmap: Bitmap, maxDim: Int = 1024): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= maxDim && h <= maxDim) return bitmap
        val ratio = minOf(maxDim.toFloat() / w, maxDim.toFloat() / h)
        return Bitmap.createScaledBitmap(
            bitmap,
            (w * ratio).toInt().coerceAtLeast(1),
            (h * ratio).toInt().coerceAtLeast(1),
            true
        )
    }

    private suspend fun callCustomKeyRest(
        apiKey: String,
        modelName: String,
        systemPrompt: String,
        history: List<ChatMessageEntity>,
        userPrompt: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val contents = JSONArray()
            history.takeLast(10).forEach { msg ->
                contents.put(
                    JSONObject().apply {
                        put("role", if (msg.role == "user") "user" else "model")
                        put("parts", JSONArray().put(JSONObject().put("text", msg.content)))
                    }
                )
            }
            contents.put(
                JSONObject().apply {
                    put("role", "user")
                    put("parts", JSONArray().put(JSONObject().put("text", userPrompt)))
                }
            )
            val bodyJson = JSONObject().apply {
                put(
                    "system_instruction",
                    JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt)))
                )
                put("contents", contents)
            }
            val url =
                "https://generativelanguage.googleapis.com/v1beta/models/$modelName:generateContent"
            val req = Request.Builder()
                .url(url)
                .header("x-goog-api-key", apiKey)
                .post(bodyJson.toString().toRequestBody("application/json".toMediaType()))
                .build()
            NetworkModule.okHttpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Gemini API HTTP ${resp.code}: $raw")
                }
                val parsed = JSONObject(raw)
                val candidates = parsed.optJSONArray("candidates")
                    ?: throw IllegalStateException("No candidates returned")
                val parts = candidates.getJSONObject(0).getJSONObject("content").getJSONArray("parts")
                parts.getJSONObject(0).getString("text")
            }
        }
    }

    private suspend fun callCustomKeyVision(
        apiKey: String,
        modelName: String,
        systemPrompt: String,
        prompt: String,
        bitmap: Bitmap
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
            val b64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)

            val parts = JSONArray()
                .put(
                    JSONObject().put(
                        "inline_data",
                        JSONObject().apply {
                            put("mime_type", "image/jpeg")
                            put("data", b64)
                        }
                    )
                )
                .put(JSONObject().put("text", prompt))

            val bodyJson = JSONObject().apply {
                put(
                    "system_instruction",
                    JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt)))
                )
                put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", parts)))
            }
            val url =
                "https://generativelanguage.googleapis.com/v1beta/models/$modelName:generateContent"
            val req = Request.Builder()
                .url(url)
                .header("x-goog-api-key", apiKey)
                .post(bodyJson.toString().toRequestBody("application/json".toMediaType()))
                .build()
            NetworkModule.okHttpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Gemini Vision HTTP ${resp.code}: $raw")
                }
                val parsed = JSONObject(raw)
                val candidates = parsed.getJSONArray("candidates")
                candidates.getJSONObject(0).getJSONObject("content").getJSONArray("parts")
                    .getJSONObject(0).getString("text")
            }
        }
    }
}
