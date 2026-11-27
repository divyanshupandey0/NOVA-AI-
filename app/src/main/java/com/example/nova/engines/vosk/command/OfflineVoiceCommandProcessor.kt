package com.example.nova.engines.vosk.command

import com.example.nova.engines.vosk.VoskOfflineEngine
import com.example.nova.services.automation.AutomationOutcome
import com.example.nova.services.automation.CommandParser
import com.example.nova.services.automation.CommandRouter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Dedicated offline voice command processor integrating Vosk speech recognition,
 * [OfflineVoiceCommandMapper], [CommandParser], and [CommandRouter] for instant on-device execution.
 */
class OfflineVoiceCommandProcessor(
    private val voskEngine: VoskOfflineEngine,
    private val commandRouter: CommandRouter
) {
    private val processorScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val _lastMatchedCommand = MutableStateFlow<OfflineVoiceCommand?>(null)
    val lastMatchedCommand: StateFlow<OfflineVoiceCommand?> = _lastMatchedCommand.asStateFlow()

    private val _lastOutcome = MutableStateFlow<AutomationOutcome?>(null)
    val lastOutcome: StateFlow<AutomationOutcome?> = _lastOutcome.asStateFlow()

    val supportedCommands: List<OfflineCommandSpec>
        get() = OfflineVoiceCommandMapper.supportedCommandCatalog()

    suspend fun startCommandListening(
        languageCode: String,
        isOnline: Boolean,
        useFocusedGrammar: Boolean = false,
        onProcessed: (transcript: String, result: OfflineProcessingResult) -> Unit,
        onError: (String) -> Unit
    ) {
        val grammar = if (useFocusedGrammar) {
            OfflineVoiceCommandMapper.buildVoskGrammarJson()
        } else {
            null
        }
        voskEngine.startListening(
            languageCode = languageCode,
            grammarJson = grammar,
            onFinalResult = { transcript, confidence ->
                processorScope.launch {
                    val result = processTranscript(
                        transcript = transcript,
                        confidence = confidence,
                        isOnline = isOnline
                    )
                    onProcessed(transcript, result)
                }
            },
            onError = onError
        )
    }

    suspend fun stopCommandListening() {
        voskEngine.stopListening()
    }

    suspend fun processTranscript(
        transcript: String,
        confidence: Float = 1.0f,
        isOnline: Boolean
    ): OfflineProcessingResult {
        val directOffline = OfflineVoiceCommandMapper.map(transcript, confidence)
        val parsedFallback = if (directOffline == null) CommandParser.parse(transcript) else null

        val candidate = directOffline ?: parsedFallback?.takeIf {
            isOnline || (it.commandId != "WEATHER" && it.commandId != "WEB_SEARCH")
        }?.let {
            OfflineVoiceCommand(
                commandId = it.commandId,
                args = it.args,
                category = OfflineCommandCategory.UTILITY,
                matchedPhrase = it.rawInput.ifBlank { transcript },
                confidence = confidence
            )
        }

        if (candidate != null) {
            val outcome = if (parsedFallback?.commandId == "ACCESSIBILITY_WORKFLOW") {
                commandRouter.tryHandleNaturalCommand(transcript, source = "voice_offline")
            } else {
                commandRouter.executeCommand(
                    command = candidate.commandId,
                    args = candidate.args,
                    rawInput = transcript,
                    source = "voice_offline"
                )
            }
            if (outcome != null && outcome.handled) {
                _lastMatchedCommand.value = candidate
                _lastOutcome.value = outcome
                return OfflineProcessingResult.Executed(candidate, outcome)
            }
        }

        return if (!isOnline) {
            OfflineProcessingResult.UnmatchedOffline(
                transcript = transcript,
                guidance = "Offline mode: Try \"Flashlight on\", \"Volume up\", \"Open Camera\", \"Battery status\", \"Scroll down\", or \"Read my notifications\"."
            )
        } else {
            OfflineProcessingResult.ForwardToCloud(transcript)
        }
    }
}
