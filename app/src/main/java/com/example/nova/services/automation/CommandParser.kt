package com.example.nova.services.automation

import com.example.nova.engines.vosk.command.OfflineVoiceCommandMapper
import java.util.Locale

/**
 * Natural-language command interpreter converting English and Hinglish requests
 * (including "MAX, ...", "NOVA, ...", and multi-step workflows) into structured
 * [ParsedAutomationCommand] actions.
 */
object CommandParser {

    private val wakePrefixRegex = Regex(
        "^(hey\\s+nova|ok\\s+nova|hi\\s+nova|nova|hey\\s+max|ok\\s+max|hi\\s+max|max|please|kindly|can\\s+you|could\\s+you|zara)[,\\s:]+",
        RegexOption.IGNORE_CASE
    )
    private val trailingCourtesyRegex = Regex(
        "\\s+(please|now|for\\s+me|karo|kar\\s+do|kardo)[.!?]*$",
        RegexOption.IGNORE_CASE
    )
    private val workflowSplitterRegex = Regex("\\s+(?:and\\s+then|then)\\s+|\\s*;\\s*", RegexOption.IGNORE_CASE)

    fun cleanInput(raw: String): String {
        var cleaned = raw.trim()
            .replace(Regex("\\s+"), " ")
        repeat(3) {
            cleaned = cleaned.replace(wakePrefixRegex, "").trim()
        }
        cleaned = cleaned.replace(trailingCourtesyRegex, "").trim()
        return cleaned.trimEnd('.', '!', '?').trim()
    }

    fun parse(rawInput: String): ParsedAutomationCommand? {
        val cleaned = cleanInput(rawInput)
        if (cleaned.isBlank()) return null

        // Check for explicit multi-step workflow ("open whatsapp then scroll down")
        val segments = cleaned.split(workflowSplitterRegex).map { it.trim() }.filter { it.isNotBlank() }
        if (segments.size >= 2) {
            val parsedSteps = segments.mapNotNull { parseSingleStep(it) }
            if (parsedSteps.size >= 2) {
                return ParsedAutomationCommand(
                    commandId = "ACCESSIBILITY_WORKFLOW",
                    args = emptyMap(),
                    rawInput = rawInput,
                    workflowSteps = parsedSteps
                )
            }
        }

        return parseSingleStep(cleaned)?.copy(rawInput = rawInput)
    }

    private fun parseSingleStep(step: String): ParsedAutomationCommand? {
        val text = cleanInput(step)
        val lower = text.lowercase(Locale.ROOT)
        if (lower.isBlank()) return null

        // 1. Numeric brightness / volume percentages ("brightness 50 percent", "set volume to 70%")
        val brightnessPct = Regex("(?:set\\s+)?(?:screen\\s+)?brightness\\s+(?:to\\s+)?(\\d{1,3})\\s*(?:%|percent)?")
            .find(lower)?.groupValues?.getOrNull(1)?.toIntOrNull()
        if (brightnessPct != null) {
            return ParsedAutomationCommand("SET_BRIGHTNESS", mapOf("percent" to brightnessPct.toString()))
        }

        val volumePct = Regex("(?:set\\s+)?(?:media\\s+)?volume\\s+(?:to\\s+)?(\\d{1,3})\\s*(?:%|percent)?")
            .find(lower)?.groupValues?.getOrNull(1)?.toIntOrNull()
        if (volumePct != null) {
            return ParsedAutomationCommand("SET_VOLUME", mapOf("percent" to volumePct.toString()))
        }

        // 2. Battery, Storage, DND, Rotation
        if (lower.contains("battery") && !lower.contains("settings")) {
            return ParsedAutomationCommand("BATTERY_STATUS")
        }
        if (lower.contains("storage") || lower.contains("disk space") || lower.contains("free space")) {
            return ParsedAutomationCommand("STORAGE_STATUS")
        }
        if (lower.contains("do not disturb") || lower == "dnd on" || lower == "dnd off" || lower.contains("toggle dnd")) {
            val state = when {
                lower.contains("off") || lower.contains("disable") -> "off"
                lower.contains("on") || lower.contains("enable") -> "on"
                else -> "toggle"
            }
            return ParsedAutomationCommand("TOGGLE_DND", mapOf("state" to state))
        }
        if (lower.contains("auto rotate") || lower.contains("auto-rotate") || lower.contains("screen rotation")) {
            val state = when {
                lower.contains("off") || lower.contains("lock") || lower.contains("disable") -> "off"
                lower.contains("on") || lower.contains("enable") -> "on"
                else -> "toggle"
            }
            return ParsedAutomationCommand("TOGGLE_ROTATION", mapOf("state" to state))
        }

        // 3. Hotspot & settings shortcuts
        if (lower.contains("hotspot")) {
            return ParsedAutomationCommand("OPEN_SETTINGS", mapOf("section" to "hotspot"))
        }

        // 4. Accessibility UI inspection, tapping, scrolling, typing
        if (lower == "inspect screen" || lower.contains("visible elements") ||
            lower.contains("read screen elements") || lower.contains("what is on my screen") ||
            lower.contains("what's on my screen")
        ) {
            return ParsedAutomationCommand("ACCESSIBILITY_INSPECT")
        }
        if (lower.startsWith("scroll ")) {
            val dir = lower.removePrefix("scroll ").trim()
            return ParsedAutomationCommand("ACCESSIBILITY_SCROLL", mapOf("direction" to dir))
        }
        if (lower.startsWith("tap ") || lower.startsWith("click ") || lower.startsWith("press ")) {
            val target = text.substringAfter(" ").trim()
            if (target.isNotBlank()) {
                return ParsedAutomationCommand("ACCESSIBILITY_TAP", mapOf("target" to target))
            }
        }
        if (lower.startsWith("type ") || lower.startsWith("enter text ")) {
            val content = if (lower.startsWith("enter text ")) {
                text.substringAfter("enter text ", "").trim()
            } else {
                text.substring(5).trim()
            }
            if (content.isNotBlank()) {
                return ParsedAutomationCommand("ACCESSIBILITY_TYPE", mapOf("text" to content))
            }
        }
        if (lower.contains("quick settings")) {
            return ParsedAutomationCommand("VOICE_NAV_QUICK_SETTINGS")
        }
        if (lower.contains("notification shade") || lower.contains("open notifications panel")) {
            return ParsedAutomationCommand("VOICE_NAV_NOTIFICATIONS")
        }

        // 5. CameraX & Screen OCR
        if (lower.contains("camerax") || lower.contains("nova camera") || lower.contains("camera vision")) {
            return ParsedAutomationCommand("LAUNCH_CAMERA_VISION")
        }
        if (lower.contains("screen share") || lower.contains("share screen")) {
            return ParsedAutomationCommand("OPEN_SCREEN_SHARE")
        }
        if (lower.contains("ocr") || lower.contains("extract screen text") ||
            lower.contains("extract text from screen") || lower.contains("read screen text")
        ) {
            return ParsedAutomationCommand("EXTRACT_SCREEN_TEXT")
        }

        // 6. Communication: Call, SMS, Contacts, WhatsApp
        if (lower.startsWith("call ") && !lower.contains("whatsapp") && !lower.contains("emergency")) {
            val target = text.substring(5).trim()
            if (target.isNotBlank()) {
                return ParsedAutomationCommand("CALL_CONTACT", mapOf("target" to target))
            }
        }
        if (lower.startsWith("search contact") || lower.startsWith("find contact") || lower.startsWith("lookup contact")) {
            val query = text.substringAfter("contact", "").trim().removePrefix("s ").trim()
            return ParsedAutomationCommand("SEARCH_CONTACTS", mapOf("query" to query))
        }
        if (lower.startsWith("send sms to ") || lower.startsWith("sms ") || lower.startsWith("text ")) {
            val bodyPart = when {
                lower.startsWith("send sms to ") -> text.substring("send sms to ".length)
                lower.startsWith("sms ") -> text.substring("sms ".length)
                else -> text.substring("text ".length)
            }.trim()
            val (recipient, message) = splitRecipientAndMessage(bodyPart)
            if (recipient.isNotBlank()) {
                return ParsedAutomationCommand("SMS", mapOf("recipient" to recipient, "message" to message))
            }
        }
        if (lower.contains("whatsapp call")) {
            val target = lower.substringAfter("whatsapp call", "").removePrefix("to").trim()
            return ParsedAutomationCommand("WHATSAPP_CALL", mapOf("contact" to target.ifBlank { "contact" }))
        }
        if (lower.startsWith("whatsapp ") || lower.startsWith("send whatsapp")) {
            val rest = when {
                lower.startsWith("send whatsapp message to ") -> text.substring("send whatsapp message to ".length)
                lower.startsWith("send whatsapp to ") -> text.substring("send whatsapp to ".length)
                else -> text.substring("whatsapp ".length)
            }.trim()
            val (contact, msg) = splitRecipientAndMessage(rest)
            if (contact.isNotBlank()) {
                return ParsedAutomationCommand("WHATSAPP_MSG", mapOf("contact" to contact, "message" to msg))
            }
        }

        // 7. Notifications & Call notifications
        if (lower.contains("call notification") || lower.contains("missed call")) {
            return ParsedAutomationCommand("READ_CALL_NOTIFICATIONS")
        }
        if (lower.startsWith("dismiss notification") || lower.startsWith("clear notification")) {
            val query = lower.removePrefix("dismiss notification").removePrefix("clear notification").trim()
            return ParsedAutomationCommand("DISMISS_NOTIFICATION", mapOf("query" to query))
        }
        if (lower.startsWith("notification action ")) {
            val action = text.substring("notification action ".length).trim()
            return ParsedAutomationCommand("NOTIFICATION_ACTION", mapOf("action" to action))
        }
        if (lower.contains("read my notifications") || lower.contains("read notifications") ||
            lower.contains("check my notifications") || lower.contains("check notifications")
        ) {
            return ParsedAutomationCommand("READ_NOTIFICATIONS")
        }

        // 8. App switching, search, close, YouTube, Spotify, Weather, Web search
        if (lower.startsWith("switch to ") || lower == "switch app" || lower == "switch apps") {
            val app = text.substringAfter("switch to ", "").trim()
            return ParsedAutomationCommand("SWITCH_APP", mapOf("app_name" to app))
        }
        if (lower.startsWith("search apps") || lower.startsWith("find app ") || lower == "list installed apps") {
            val q = text.substringAfter("apps", text.substringAfter("app", "")).trim()
            return ParsedAutomationCommand("APP_SEARCH", mapOf("query" to q))
        }
        if (lower.startsWith("close ")) {
            return ParsedAutomationCommand("CLOSE_APP", mapOf("app_name" to text.substring(6).trim()))
        }
        if (lower.startsWith("play ") && lower.contains("youtube")) {
            val query = lower.replace("on youtube", "").removePrefix("play").trim()
            return ParsedAutomationCommand("YOUTUBE_PLAY", mapOf("query" to query))
        }
        if (lower.startsWith("play ") && lower.contains("spotify")) {
            val query = lower.replace("on spotify", "").removePrefix("play").trim()
            return ParsedAutomationCommand("SPOTIFY_PLAY", mapOf("query" to query))
        }
        if (lower.contains("now playing") || lower.contains("what song is playing") || lower.contains("what is playing")) {
            return ParsedAutomationCommand("NOW_PLAYING")
        }
        if (lower.startsWith("weather in ")) {
            val city = text.substringAfter("weather in ", "").trim()
            return ParsedAutomationCommand("WEATHER", mapOf("city" to city))
        }
        if (lower.startsWith("search web for ") || lower.startsWith("search ")) {
            val q = text.substringAfter("for ", text.substringAfter("search ", "")).trim()
            return ParsedAutomationCommand("WEB_SEARCH", mapOf("query" to q))
        }

        // 9. Clipboard
        if (lower.contains("read clipboard") || lower == "clipboard") {
            return ParsedAutomationCommand("CLIPBOARD_ACTION", mapOf("action" to "read"))
        }

        // 10. Delegate to OfflineVoiceCommandMapper for core offline commands (flashlight, camera, volume, apps, settings, etc.)
        val offline = OfflineVoiceCommandMapper.map(text)
        if (offline != null) {
            return ParsedAutomationCommand(
                commandId = offline.commandId,
                args = offline.args,
                rawInput = step
            )
        }
        return null
    }

    private fun splitRecipientAndMessage(raw: String): Pair<String, String> {
        val markers = listOf(" saying ", " message ", " that ", ": ")
        for (marker in markers) {
            val idx = raw.indexOf(marker, ignoreCase = true)
            if (idx > 0) {
                val recipient = raw.substring(0, idx).trim()
                val message = raw.substring(idx + marker.length).trim()
                return recipient to message
            }
        }
        return raw.trim() to ""
    }
}
