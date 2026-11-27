package com.example.nova.engines.vosk.command

import com.example.nova.services.automation.AutomationOutcome

enum class OfflineCommandCategory {
    HARDWARE,
    MEDIA,
    NAVIGATION,
    APPS,
    UTILITY
}

data class OfflineVoiceCommand(
    val commandId: String,
    val args: Map<String, String> = emptyMap(),
    val category: OfflineCommandCategory,
    val matchedPhrase: String,
    val confidence: Float
)

data class OfflineCommandSpec(
    val commandId: String,
    val category: OfflineCommandCategory,
    val samplePhrases: List<String>,
    val description: String
)

sealed interface OfflineProcessingResult {
    data class Executed(
        val command: OfflineVoiceCommand,
        val outcome: AutomationOutcome
    ) : OfflineProcessingResult

    data class UnmatchedOffline(
        val transcript: String,
        val guidance: String
    ) : OfflineProcessingResult

    data class ForwardToCloud(
        val transcript: String
    ) : OfflineProcessingResult
}
