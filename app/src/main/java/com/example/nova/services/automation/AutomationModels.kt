package com.example.nova.services.automation

data class ParsedAutomationCommand(
    val commandId: String,
    val args: Map<String, String> = emptyMap(),
    val rawInput: String = "",
    val workflowSteps: List<ParsedAutomationCommand> = emptyList()
)

data class AutomationOutcome(
    val handled: Boolean,
    val commandName: String,
    val spokenResponse: String,
    val requiresConfirmation: PendingSensitiveAction? = null,
    val navigationTarget: String? = null,
    val ocrRequestedOnScreen: Boolean = false
)

sealed interface PendingSensitiveAction {
    data class EmergencySos(val number: String) : PendingSensitiveAction
    data class PlaceCall(val target: String, val resolvedName: String? = null) : PendingSensitiveAction
    data class SendSms(val recipient: String, val body: String, val resolvedName: String? = null) : PendingSensitiveAction
    data class SendWhatsApp(val contact: String, val message: String, val isCall: Boolean) : PendingSensitiveAction
    data class ClipboardRead(val preview: String) : PendingSensitiveAction
    data class AccessibilityTap(val elementLabel: String) : PendingSensitiveAction
}
