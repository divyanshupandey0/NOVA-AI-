package com.example.nova.engines.vosk

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.speech.RecognitionListener as AndroidRecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import com.example.nova.core.network.NetworkModule
import com.example.nova.engines.audio.AudioOwner
import com.example.nova.engines.audio.AudioSessionController
import com.example.nova.engines.audio.AudioSessionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener as VoskRecognitionListener
import org.vosk.android.SpeechService
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipInputStream

private const val TAG = "VoskOfflineEngine"

data class VoskModelInfo(
    val code: String,
    val displayName: String,
    val downloadUrl: String,
    val installed: Boolean,
    val sizeLabel: String
)

sealed interface VoskDownloadState {
    data object Idle : VoskDownloadState
    data class Downloading(val code: String, val progress: Float) : VoskDownloadState
    data class Success(val code: String) : VoskDownloadState
    data class Error(val message: String) : VoskDownloadState
}

/**
 * Offline Speech Recognition engine powered by Vosk (`org.vosk`) when an offline model
 * is installed locally, with automatic fallback to Android on-device `SpeechRecognizer`
 * and strict microphone ownership arbitration via [AudioSessionController].
 */
class VoskOfflineEngine(
    context: Context,
    private val audioSessionController: AudioSessionController
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val modelsRoot = File(appContext.filesDir, "vosk-models")

    private var voskModel: Model? = null
    private var loadedModelCode: String? = null
    private var speechService: SpeechService? = null
    private var androidRecognizer: SpeechRecognizer? = null

    private val _partialTranscript = MutableStateFlow("")
    val partialTranscript: StateFlow<String> = _partialTranscript.asStateFlow()

    private val _confidence = MutableStateFlow(0f)
    val confidence: StateFlow<Float> = _confidence.asStateFlow()

    private val _activeEngineLabel = MutableStateFlow("Not started")
    val activeEngineLabel: StateFlow<String> = _activeEngineLabel.asStateFlow()

    private val _downloadState = MutableStateFlow<VoskDownloadState>(VoskDownloadState.Idle)
    val downloadState: StateFlow<VoskDownloadState> = _downloadState.asStateFlow()

    init {
        audioSessionController.registerReleaseHandler(AudioOwner.VOSK_OFFLINE) {
            stopListeningInternal()
        }
    }

    fun availableModels(): List<VoskModelInfo> {
        return listOf(
            VoskModelInfo(
                code = "en-in",
                displayName = "Vosk Indian English (Small)",
                downloadUrl = "https://alphacephei.com/vosk/models/vosk-model-small-en-in-0.4.zip",
                installed = isModelInstalled("en-in"),
                sizeLabel = "~36 MB"
            ),
            VoskModelInfo(
                code = "hi",
                displayName = "Vosk Hindi (Small)",
                downloadUrl = "https://alphacephei.com/vosk/models/vosk-model-small-hi-0.22.zip",
                installed = isModelInstalled("hi"),
                sizeLabel = "~42 MB"
            )
        )
    }

    fun isModelInstalled(code: String): Boolean {
        val dir = File(modelsRoot, code)
        return dir.exists() && dir.isDirectory && (dir.listFiles()?.isNotEmpty() == true)
    }

    suspend fun downloadModel(modelInfo: VoskModelInfo): Result<Unit> = withContext(Dispatchers.IO) {
        _downloadState.value = VoskDownloadState.Downloading(modelInfo.code, 0f)
        runCatching {
            modelsRoot.mkdirs()
            val zipFile = File(appContext.cacheDir, "${modelInfo.code}.zip")
            val request = Request.Builder().url(modelInfo.downloadUrl).get().build()
            NetworkModule.okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("Download failed with HTTP ${response.code}")
                }
                val body = response.body ?: throw IllegalStateException("Empty download stream")
                val total = body.contentLength().coerceAtLeast(1L)
                body.byteStream().use { input ->
                    FileOutputStream(zipFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        var copied = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            copied += read
                            _downloadState.value = VoskDownloadState.Downloading(
                                modelInfo.code,
                                (copied.toFloat() / total.toFloat()).coerceIn(0f, 0.95f)
                            )
                        }
                    }
                }
            }
            extractVoskZip(zipFile, File(modelsRoot, modelInfo.code))
            zipFile.delete()
            _downloadState.value = VoskDownloadState.Success(modelInfo.code)
        }.onFailure { err ->
            Log.e(TAG, "Vosk model download failed", err)
            _downloadState.value = VoskDownloadState.Error(
                err.localizedMessage ?: "Failed to download offline speech model"
            )
        }
    }

    suspend fun importModelZip(uri: Uri, code: String): Result<Unit> = withContext(Dispatchers.IO) {
        _downloadState.value = VoskDownloadState.Downloading(code, 0.2f)
        runCatching {
            modelsRoot.mkdirs()
            val tempZip = File(appContext.cacheDir, "import_$code.zip")
            appContext.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tempZip).use { output -> input.copyTo(output) }
            } ?: throw IllegalStateException("Unable to read selected zip file.")
            extractVoskZip(tempZip, File(modelsRoot, code))
            tempZip.delete()
            _downloadState.value = VoskDownloadState.Success(code)
        }.onFailure { err ->
            _downloadState.value = VoskDownloadState.Error(
                err.localizedMessage ?: "Failed to import offline model ZIP"
            )
        }
    }

    fun deleteModel(code: String) {
        if (loadedModelCode == code) {
            voskModel?.close()
            voskModel = null
            loadedModelCode = null
        }
        File(modelsRoot, code).deleteRecursively()
    }

    suspend fun startListening(
        languageCode: String,
        grammarJson: String? = null,
        onFinalResult: (transcript: String, confidence: Float) -> Unit,
        onError: (String) -> Unit
    ) {
        audioSessionController.acquireOwnership(
            owner = AudioOwner.VOSK_OFFLINE,
            initialState = AudioSessionState.LISTENING_OFFLINE,
            detail = "Listening (Offline)"
        )
        _partialTranscript.value = ""
        _confidence.value = 0f

        val modelDir = File(modelsRoot, languageCode)
        if (isModelInstalled(languageCode)) {
            startVoskRecognizer(languageCode, modelDir, grammarJson, onFinalResult, onError)
        } else {
            startAndroidOfflineRecognizer(languageCode, onFinalResult, onError)
        }
    }

    private suspend fun startVoskRecognizer(
        languageCode: String,
        modelDir: File,
        grammarJson: String?,
        onFinalResult: (String, Float) -> Unit,
        onError: (String) -> Unit
    ) {
        try {
            val loaded = withContext(Dispatchers.IO) {
                if (loadedModelCode != languageCode || voskModel == null) {
                    voskModel?.close()
                    voskModel = Model(modelDir.absolutePath)
                    loadedModelCode = languageCode
                }
                voskModel!!
            }

            _activeEngineLabel.value = if (!grammarJson.isNullOrBlank() && languageCode.startsWith("en")) {
                "Vosk Offline Commands ($languageCode)"
            } else {
                "Vosk Offline ($languageCode)"
            }
            val recognizer = if (!grammarJson.isNullOrBlank() && languageCode.startsWith("en")) {
                runCatching { Recognizer(loaded, 16000.0f, grammarJson) }
                    .getOrElse { Recognizer(loaded, 16000.0f) }
            } else {
                Recognizer(loaded, 16000.0f)
            }.apply {
                setWords(true)
            }
            val service = SpeechService(recognizer, 16000.0f)
            speechService = service
            service.startListening(object : VoskRecognitionListener {
                override fun onPartialResult(hypothesis: String?) {
                    val partial = extractJsonField(hypothesis, "partial")
                    if (partial.isNotBlank()) {
                        _partialTranscript.value = partial
                        audioSessionController.updateAmplitude(0.55f)
                    }
                }

                override fun onResult(hypothesis: String?) {
                    val text = extractJsonField(hypothesis, "text")
                    val conf = extractConfidence(hypothesis)
                    if (text.isNotBlank()) {
                        _partialTranscript.value = text
                        _confidence.value = conf
                        scope.launch {
                            stopListeningInternal()
                            audioSessionController.releaseOwnership(AudioOwner.VOSK_OFFLINE)
                            onFinalResult(text, conf)
                        }
                    }
                }

                override fun onFinalResult(hypothesis: String?) {
                    val text = extractJsonField(hypothesis, "text")
                    val conf = extractConfidence(hypothesis)
                    scope.launch {
                        stopListeningInternal()
                        audioSessionController.releaseOwnership(AudioOwner.VOSK_OFFLINE)
                        if (text.isNotBlank()) {
                            onFinalResult(text, conf)
                        }
                    }
                }

                override fun onError(exception: Exception?) {
                    Log.e(TAG, "Vosk recognition error", exception)
                    scope.launch {
                        stopListeningInternal()
                        audioSessionController.releaseOwnership(
                            AudioOwner.VOSK_OFFLINE,
                            AudioSessionState.ERROR
                        )
                        onError(exception?.localizedMessage ?: "Offline speech error")
                    }
                }

                override fun onTimeout() {
                    scope.launch {
                        stopListeningInternal()
                        audioSessionController.releaseOwnership(AudioOwner.VOSK_OFFLINE)
                    }
                }
            })
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start Vosk SpeechService, falling back to Android SpeechRecognizer", e)
            startAndroidOfflineRecognizer(languageCode, onFinalResult, onError)
        }
    }

    private fun startAndroidOfflineRecognizer(
        languageCode: String,
        onFinalResult: (String, Float) -> Unit,
        onError: (String) -> Unit
    ) {
        if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
            scope.launch {
                audioSessionController.releaseOwnership(AudioOwner.VOSK_OFFLINE, AudioSessionState.ERROR)
                onError("Offline speech recognition requires downloading a Vosk model in Settings.")
            }
            return
        }

        _activeEngineLabel.value = "On-Device Speech (Download Vosk in Settings for full offline)"
        val localeTag = if (languageCode == "hi") "hi-IN" else "en-IN"
        val recognizer = SpeechRecognizer.createSpeechRecognizer(appContext)
        androidRecognizer = recognizer
        recognizer.setRecognitionListener(object : AndroidRecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {
                audioSessionController.updateAmplitude(0.45f)
            }
            override fun onRmsChanged(rmsdB: Float) {
                val normalized = ((rmsdB + 2f) / 12f).coerceIn(0.05f, 1f)
                audioSessionController.updateAmplitude(normalized)
            }
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {
                audioSessionController.updateAmplitude(0f)
            }
            override fun onError(error: Int) {
                scope.launch {
                    stopListeningInternal()
                    audioSessionController.releaseOwnership(AudioOwner.VOSK_OFFLINE)
                    if (error != SpeechRecognizer.ERROR_NO_MATCH && error != SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                        onError("Speech recognition error ($error)")
                    }
                }
            }
            override fun onResults(results: Bundle?) {
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val scores = results?.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES)
                val best = matches?.firstOrNull().orEmpty()
                val conf = scores?.firstOrNull()?.takeIf { it >= 0f } ?: 0.85f
                scope.launch {
                    stopListeningInternal()
                    audioSessionController.releaseOwnership(AudioOwner.VOSK_OFFLINE)
                    if (best.isNotBlank()) {
                        _confidence.value = conf
                        onFinalResult(best, conf)
                    }
                }
            }
            override fun onPartialResults(partialResults: Bundle?) {
                val partial = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    .orEmpty()
                if (partial.isNotBlank()) {
                    _partialTranscript.value = partial
                }
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        }
        recognizer.startListening(intent)
    }

    suspend fun stopListening() {
        stopListeningInternal()
        audioSessionController.releaseOwnership(AudioOwner.VOSK_OFFLINE)
    }

    private fun stopListeningInternal() {
        runCatching {
            speechService?.stop()
            speechService?.shutdown()
        }
        speechService = null

        runCatching {
            androidRecognizer?.stopListening()
            androidRecognizer?.destroy()
        }
        androidRecognizer = null
        audioSessionController.updateAmplitude(0f)
    }

    private fun extractJsonField(raw: String?, field: String): String {
        if (raw.isNullOrBlank()) return ""
        return runCatching { JSONObject(raw).optString(field, "").trim() }.getOrDefault("")
    }

    private fun extractConfidence(raw: String?): Float {
        if (raw.isNullOrBlank()) return 0.8f
        return runCatching {
            val arr = JSONObject(raw).optJSONArray("result") ?: return@runCatching 0.85f
            if (arr.length() == 0) return@runCatching 0.85f
            var sum = 0.0
            for (i in 0 until arr.length()) {
                sum += arr.getJSONObject(i).optDouble("conf", 0.85)
            }
            (sum / arr.length()).toFloat().coerceIn(0f, 1f)
        }.getOrDefault(0.85f)
    }

    private fun extractVoskZip(zipFile: File, targetDir: File) {
        if (targetDir.exists()) targetDir.deleteRecursively()
        val tempExtract = File(appContext.cacheDir, "vosk_extract_${System.currentTimeMillis()}")
        tempExtract.mkdirs()

        ZipInputStream(zipFile.inputStream().buffered()).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val outFile = File(tempExtract, entry.name)
                if (!outFile.canonicalPath.startsWith(tempExtract.canonicalPath + File.separator)) {
                    throw SecurityException("Invalid zip entry path: ${entry.name}")
                }
                if (entry.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    FileOutputStream(outFile).use { fos -> zis.copyTo(fos) }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        // Most Vosk archives wrap files in a single top-level directory
        val children = tempExtract.listFiles().orEmpty()
        val sourceRoot = if (children.size == 1 && children[0].isDirectory) children[0] else tempExtract
        targetDir.mkdirs()
        sourceRoot.copyRecursively(targetDir, overwrite = true)
        tempExtract.deleteRecursively()
    }
}
