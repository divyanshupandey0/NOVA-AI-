package com.example.nova.services.automation

import android.content.Context
import com.example.nova.core.database.UserPreferences
import com.example.nova.core.permissions.PermissionManager
import kotlinx.coroutines.delay
import java.util.Locale

/**
 * Consent-gated controller over [NovaAccessibilityService] enforcing:
 * 1. Android Accessibility Service enabled by the user
 * 2. In-app Accessibility Automation toggle enabled by the user
 * 3. Safety confirmation/blocking for financial, delete, send, or call UI actions
 */
class AccessibilityController(
    private val context: Context,
    private val permissionManager: PermissionManager,
    private val preferencesProvider: () -> UserPreferences,
    private val systemActionManager: SystemActionManager = SystemActionManager(context)
) {
    private val appContext = context.applicationContext

    private val blockedFinancialKeywords = listOf(
        "pay now", "transfer", "upi pin", "confirm payment", "checkout", "place order",
        "complete purchase", "wire transfer", "bank login"
    )

    private val confirmationRequiredKeywords = listOf(
        "delete", "remove", "erase", "send", "submit", "call", "dial", "buy", "purchase", "pay"
    )

    fun isReadyForUiAutomation(): Pair<Boolean, String?> {
        val service = NovaAccessibilityService.instance
        if (!permissionManager.isAccessibilityServiceEnabled() || service == null) {
            val nav = systemActionManager.openAccessibilitySettings()
            val msg = if (nav.success) {
                "Please enable NOVA Voice Automation in Android Accessibility Settings."
            } else {
                "Accessibility service is required. ${nav.message}"
            }
            return false to msg
        }
        if (!preferencesProvider().accessibilityAutomationEnabled) {
            return false to "Accessibility UI Automation is turned off in NOVA Settings. Enable consent in Settings -> Phone Control & Consent."
        }
        return true to null
    }

    fun navigate(action: String): AutomationOutcome {
        val service = NovaAccessibilityService.instance
        if (!permissionManager.isAccessibilityServiceEnabled() || service == null) {
            val nav = systemActionManager.openAccessibilitySettings()
            val msg = if (nav.success) {
                "Enable NOVA Voice Automation in Accessibility Settings to use voice navigation."
            } else {
                "Accessibility service is required for voice navigation. ${nav.message}"
            }
            return AutomationOutcome(
                handled = true,
                commandName = "VOICE_NAV",
                spokenResponse = msg
            )
        }
        val ok = when (action.lowercase(Locale.ROOT)) {
            "back" -> service.performBack()
            "home" -> service.performHome()
            "recents" -> service.performRecents()
            "notifications" -> service.openNotificationsShade()
            "quick_settings" -> service.openQuickSettingsShade()
            else -> false
        }
        return AutomationOutcome(
            handled = true,
            commandName = "VOICE_NAV",
            spokenResponse = if (ok) "Navigated $action." else "Couldn't perform $action navigation."
        )
    }

    fun inspectScreen(): AutomationOutcome {
        val (ready, reason) = isReadyForUiAutomation()
        if (!ready) {
            return AutomationOutcome(true, "ACCESSIBILITY_INSPECT", reason.orEmpty())
        }
        val service = NovaAccessibilityService.instance!!
        val texts = service.inspectVisibleText(maxItems = 20)
        val clickables = service.inspectClickableElements(maxItems = 10).map { it.label }
        val response = if (texts.isEmpty() && clickables.isEmpty()) {
            "I couldn't read any visible UI elements on the current screen."
        } else {
            buildString {
                if (texts.isNotEmpty()) {
                    append("Visible text: ${texts.take(10).joinToString(" • ")}.")
                }
                if (clickables.isNotEmpty()) {
                    append(" Clickable controls: ${clickables.take(6).joinToString(", ")}.")
                }
            }.trim()
        }
        return AutomationOutcome(true, "ACCESSIBILITY_INSPECT", response)
    }

    fun inspectVisibleTextList(): List<String> {
        val (ready, _) = isReadyForUiAutomation()
        if (!ready) return emptyList()
        return NovaAccessibilityService.instance?.inspectVisibleText(maxItems = 35).orEmpty()
    }

    fun tapElement(targetQuery: String, bypassConfirmation: Boolean = false): AutomationOutcome {
        val clean = targetQuery.trim()
        if (clean.isBlank()) {
            return AutomationOutcome(true, "ACCESSIBILITY_TAP", "Specify which button or element to tap.")
        }
        val lower = clean.lowercase(Locale.ROOT)
        if (blockedFinancialKeywords.any { lower.contains(it) }) {
            return AutomationOutcome(
                handled = true,
                commandName = "ACCESSIBILITY_TAP",
                spokenResponse = "For your security, NOVA never performs financial transactions or payments automatically."
            )
        }

        val (ready, reason) = isReadyForUiAutomation()
        if (!ready) {
            return AutomationOutcome(true, "ACCESSIBILITY_TAP", reason.orEmpty())
        }

        val service = NovaAccessibilityService.instance!!
        val node = service.findMatchingClickableNode(clean)
            ?: return AutomationOutcome(
                handled = true,
                commandName = "ACCESSIBILITY_TAP",
                spokenResponse = "Couldn't find a visible element matching \"$clean\"."
            )

        val label = (node.text?.toString() ?: node.contentDescription?.toString() ?: clean).trim()
        val labelLower = label.lowercase(Locale.ROOT)
        if (blockedFinancialKeywords.any { labelLower.contains(it) }) {
            return AutomationOutcome(
                handled = true,
                commandName = "ACCESSIBILITY_TAP",
                spokenResponse = "Blocked: \"$label\" looks like a financial action, which NOVA will not execute automatically."
            )
        }

        if (!bypassConfirmation && confirmationRequiredKeywords.any { labelLower.contains(it) || lower.contains(it) }) {
            return AutomationOutcome(
                handled = true,
                commandName = "ACCESSIBILITY_TAP",
                spokenResponse = "Confirm tapping sensitive UI element \"$label\".",
                requiresConfirmation = PendingSensitiveAction.AccessibilityTap(label)
            )
        }

        val tapped = service.tapNodeOrBounds(node)
        return AutomationOutcome(
            handled = true,
            commandName = "ACCESSIBILITY_TAP",
            spokenResponse = if (tapped) "Tapped \"$label\"." else "Found \"$label\", but Android blocked clicking it."
        )
    }

    fun scroll(directionArg: String): AutomationOutcome {
        val (ready, reason) = isReadyForUiAutomation()
        if (!ready) {
            return AutomationOutcome(true, "ACCESSIBILITY_SCROLL", reason.orEmpty())
        }
        val dir = when (directionArg.lowercase(Locale.ROOT).trim()) {
            "up", "top", "back" -> ScrollDirection.UP
            "left" -> ScrollDirection.LEFT
            "right" -> ScrollDirection.RIGHT
            else -> ScrollDirection.DOWN
        }
        val ok = NovaAccessibilityService.instance?.scroll(dir) == true
        return AutomationOutcome(
            handled = true,
            commandName = "ACCESSIBILITY_SCROLL",
            spokenResponse = if (ok) "Scrolled ${dir.name.lowercase(Locale.ROOT)}." else "This screen cannot be scrolled further ${dir.name.lowercase(Locale.ROOT)}."
        )
    }

    fun typeText(text: String): AutomationOutcome {
        if (text.isBlank()) {
            return AutomationOutcome(true, "ACCESSIBILITY_TYPE", "Tell me what text to type.")
        }
        val (ready, reason) = isReadyForUiAutomation()
        if (!ready) {
            return AutomationOutcome(true, "ACCESSIBILITY_TYPE", reason.orEmpty())
        }
        val ok = NovaAccessibilityService.instance?.typeText(text) == true
        return AutomationOutcome(
            handled = true,
            commandName = "ACCESSIBILITY_TYPE",
            spokenResponse = if (ok) "Typed text into active field." else "No editable text field is currently focused on screen."
        )
    }

    suspend fun executeWorkflow(
        steps: List<ParsedAutomationCommand>,
        executor: suspend (ParsedAutomationCommand) -> AutomationOutcome
    ): AutomationOutcome {
        if (steps.isEmpty()) {
            return AutomationOutcome(true, "ACCESSIBILITY_WORKFLOW", "No workflow steps found.")
        }
        val summaries = mutableListOf<String>()
        for ((index, step) in steps.withIndex()) {
            val outcome = executor(step)
            summaries.add(outcome.spokenResponse)
            if (outcome.requiresConfirmation != null) {
                return AutomationOutcome(
                    handled = true,
                    commandName = "ACCESSIBILITY_WORKFLOW",
                    spokenResponse = "Workflow paused at step ${index + 1}: ${outcome.spokenResponse}",
                    requiresConfirmation = outcome.requiresConfirmation
                )
            }
            if (index < steps.lastIndex) {
                delay(650L)
            }
        }
        return AutomationOutcome(
            handled = true,
            commandName = "ACCESSIBILITY_WORKFLOW",
            spokenResponse = summaries.joinToString(" ")
        )
    }
}
