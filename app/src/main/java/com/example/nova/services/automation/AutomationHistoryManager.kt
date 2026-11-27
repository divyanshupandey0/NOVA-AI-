package com.example.nova.services.automation

import com.example.nova.core.database.AutomationHistoryEntity
import com.example.nova.core.database.NovaRepository
import kotlinx.coroutines.flow.Flow

/**
 * Manages persistence and observation of device automation history in Room.
 */
class AutomationHistoryManager(private val repository: NovaRepository) {

    val history: Flow<List<AutomationHistoryEntity>> = repository.observeAutomationHistory()

    suspend fun record(
        commandId: String,
        rawInput: String,
        outcome: AutomationOutcome,
        source: String
    ) {
        val status = when {
            outcome.requiresConfirmation != null -> "NEEDS_CONFIRMATION"
            outcome.spokenResponse.contains("Please enable", ignoreCase = true) ||
                outcome.spokenResponse.contains("Please allow", ignoreCase = true) ||
                outcome.spokenResponse.contains("Please grant", ignoreCase = true) ||
                outcome.spokenResponse.contains("permission", ignoreCase = true) -> "PERMISSION_REQUIRED"
            outcome.spokenResponse.contains("Blocked", ignoreCase = true) ||
                outcome.spokenResponse.contains("never performs", ignoreCase = true) -> "BLOCKED"
            !outcome.handled -> "FAILED"
            else -> "EXECUTED"
        }
        repository.recordAutomationHistory(
            commandId = commandId,
            rawInput = rawInput.ifBlank { commandId },
            status = status,
            outcomeSummary = outcome.spokenResponse,
            source = source
        )
    }

    suspend fun clear() = repository.clearAutomationHistory()
}
