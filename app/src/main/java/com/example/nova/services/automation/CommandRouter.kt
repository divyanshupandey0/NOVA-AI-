package com.example.nova.services.automation

/**
 * Unified automation facade delegating natural-language parsing to [CommandParser]
 * and execution to [ActionExecutor]. Preserves compatibility across ViewModel,
 * Gemini Function Calling, and Offline Vosk voice pipelines.
 */
class CommandRouter(
    private val actionExecutor: ActionExecutor
) {
    suspend fun tryHandleNaturalCommand(
        input: String,
        source: String = "natural"
    ): AutomationOutcome? {
        val parsed = CommandParser.parse(input) ?: return null
        return actionExecutor.executeParsed(parsed, source = source)
    }

    suspend fun executeCommand(
        command: String,
        args: Map<String, String>,
        rawInput: String = command,
        source: String = "tool"
    ): AutomationOutcome {
        return actionExecutor.executeCommand(command, args, rawInput = rawInput, source = source)
    }

    fun confirmAndExecuteSensitiveAction(action: PendingSensitiveAction): String {
        return actionExecutor.confirmAndExecuteSensitiveAction(action)
    }
}
