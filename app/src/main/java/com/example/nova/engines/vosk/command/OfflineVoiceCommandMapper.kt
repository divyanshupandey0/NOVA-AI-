package com.example.nova.engines.vosk.command

import java.util.Locale

/**
 * Deterministic, offline phrase-to-system-action mapper designed for Vosk transcripts.
 * Supports natural English variations and common Hinglish voice commands without network access.
 */
object OfflineVoiceCommandMapper {

    private val fillerPrefixRegex = Regex(
        "^(hey\\s+nova|ok\\s+nova|hi\\s+nova|nova|hey\\s+max|ok\\s+max|hi\\s+max|max|please|kindly|can\\s+you|could\\s+you|would\\s+you|zara)\\s+",
        RegexOption.IGNORE_CASE
    )
    private val fillerSuffixRegex = Regex(
        "\\s+(please|now|for\\s+me|karo|kar\\s+do|kardo)$",
        RegexOption.IGNORE_CASE
    )
    private val punctuationRegex = Regex("[^\\p{L}\\p{N}\\s:]")

    fun normalizeTranscript(raw: String): String {
        var cleaned = raw.trim()
            .lowercase(Locale.ROOT)
            .replace(punctuationRegex, " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        repeat(3) {
            cleaned = cleaned.replace(fillerPrefixRegex, "").trim()
        }
        cleaned = cleaned.replace(fillerSuffixRegex, "").trim()
        return cleaned
    }

    fun map(transcript: String, confidence: Float = 1.0f): OfflineVoiceCommand? {
        val norm = normalizeTranscript(transcript)
        if (norm.isBlank()) return null

        return when {
            // Emergency SOS
            norm == "sos" || norm.contains("emergency sos") || norm.contains("call emergency") ->
                OfflineVoiceCommand("SOS_EMERGENCY", mapOf("number" to "112"), OfflineCommandCategory.UTILITY, norm, confidence)

            // Flashlight / Torch
            matchesAny(
                norm,
                "flashlight on", "turn on flashlight", "turn on the flashlight", "switch on flashlight",
                "enable flashlight", "torch on", "turn on torch", "switch on torch",
                "torch chalu", "flashlight chalu", "flashlight jalao", "torch jalao"
            ) -> OfflineVoiceCommand("FLASHLIGHT_ON", emptyMap(), OfflineCommandCategory.HARDWARE, norm, confidence)

            matchesAny(
                norm,
                "flashlight off", "turn off flashlight", "turn off the flashlight", "switch off flashlight",
                "disable flashlight", "torch off", "turn off torch", "switch off torch",
                "torch band", "flashlight band", "flashlight bujhao"
            ) -> OfflineVoiceCommand("FLASHLIGHT_OFF", emptyMap(), OfflineCommandCategory.HARDWARE, norm, confidence)

            // Volume Controls
            matchesAny(
                norm,
                "volume up", "increase volume", "increase the volume", "raise volume", "raise the volume",
                "turn up volume", "turn up the volume", "louder", "sound up",
                "awaaz badhao", "volume badhao"
            ) -> OfflineVoiceCommand("VOLUME_UP", emptyMap(), OfflineCommandCategory.HARDWARE, norm, confidence)

            matchesAny(
                norm,
                "volume down", "decrease volume", "decrease the volume", "lower volume", "lower the volume",
                "turn down volume", "turn down the volume", "quieter", "sound down",
                "awaaz kam", "volume kam"
            ) -> OfflineVoiceCommand("VOLUME_DOWN", emptyMap(), OfflineCommandCategory.HARDWARE, norm, confidence)

            matchesAny(
                norm,
                "mute volume", "mute audio", "mute sound", "silence audio", "volume mute"
            ) -> OfflineVoiceCommand("VOLUME_MUTE", emptyMap(), OfflineCommandCategory.HARDWARE, norm, confidence)

            // Brightness Controls
            matchesAny(
                norm,
                "brightness up", "increase brightness", "increase screen brightness",
                "raise brightness", "brighter", "screen brighter", "roshni badhao"
            ) -> OfflineVoiceCommand("BRIGHTNESS_UP", emptyMap(), OfflineCommandCategory.HARDWARE, norm, confidence)

            matchesAny(
                norm,
                "brightness down", "decrease brightness", "decrease screen brightness",
                "lower brightness", "dim screen", "dim the screen", "brightness kam"
            ) -> OfflineVoiceCommand("BRIGHTNESS_DOWN", emptyMap(), OfflineCommandCategory.HARDWARE, norm, confidence)

            // Battery, Storage, Numeric Brightness/Volume
            Regex("(?:set\\s+)?(?:screen\\s+)?brightness\\s+(?:to\\s+)?(\\d{1,3})\\s*(?:%|percent)?").containsMatchIn(norm) -> {
                val pct = Regex("(?:set\\s+)?(?:screen\\s+)?brightness\\s+(?:to\\s+)?(\\d{1,3})")
                    .find(norm)?.groupValues?.getOrNull(1) ?: "50"
                OfflineVoiceCommand("SET_BRIGHTNESS", mapOf("percent" to pct), OfflineCommandCategory.HARDWARE, norm, confidence)
            }

            Regex("(?:set\\s+)?(?:media\\s+)?volume\\s+(?:to\\s+)?(\\d{1,3})\\s*(?:%|percent)?").containsMatchIn(norm) -> {
                val pct = Regex("(?:set\\s+)?(?:media\\s+)?volume\\s+(?:to\\s+)?(\\d{1,3})")
                    .find(norm)?.groupValues?.getOrNull(1) ?: "50"
                OfflineVoiceCommand("SET_VOLUME", mapOf("percent" to pct), OfflineCommandCategory.HARDWARE, norm, confidence)
            }

            norm.contains("battery") && !norm.contains("settings") ->
                OfflineVoiceCommand("BATTERY_STATUS", emptyMap(), OfflineCommandCategory.HARDWARE, norm, confidence)

            norm.contains("storage") || norm.contains("free space") ->
                OfflineVoiceCommand("STORAGE_STATUS", emptyMap(), OfflineCommandCategory.HARDWARE, norm, confidence)

            // Camera (direct system camera action)
            matchesAny(
                norm,
                "open camera", "open the camera", "launch camera", "start camera",
                "take a photo", "open cam", "camera kholo"
            ) -> OfflineVoiceCommand("OPEN_CAMERA", emptyMap(), OfflineCommandCategory.APPS, norm, confidence)

            // System Settings sections
            norm.contains("wifi settings") || norm.contains("wi fi settings") || norm == "open wifi" ->
                OfflineVoiceCommand("OPEN_SETTINGS", mapOf("section" to "wifi"), OfflineCommandCategory.NAVIGATION, norm, confidence)

            norm.contains("bluetooth settings") || norm == "open bluetooth" ->
                OfflineVoiceCommand("OPEN_SETTINGS", mapOf("section" to "bluetooth"), OfflineCommandCategory.NAVIGATION, norm, confidence)

            norm.contains("hotspot") ->
                OfflineVoiceCommand("OPEN_SETTINGS", mapOf("section" to "hotspot"), OfflineCommandCategory.NAVIGATION, norm, confidence)

            norm.contains("display settings") ->
                OfflineVoiceCommand("OPEN_SETTINGS", mapOf("section" to "display"), OfflineCommandCategory.NAVIGATION, norm, confidence)

            norm.contains("sound settings") ->
                OfflineVoiceCommand("OPEN_SETTINGS", mapOf("section" to "sound"), OfflineCommandCategory.NAVIGATION, norm, confidence)

            norm.contains("battery settings") ->
                OfflineVoiceCommand("OPEN_SETTINGS", mapOf("section" to "battery"), OfflineCommandCategory.NAVIGATION, norm, confidence)

            norm == "open settings" || norm == "settings" || norm == "launch settings" ->
                OfflineVoiceCommand("OPEN_SETTINGS", mapOf("section" to "main"), OfflineCommandCategory.NAVIGATION, norm, confidence)

            // Media Playback Controls
            matchesAny(norm, "play music", "resume music", "play media", "resume playback", "gaana chalao") ->
                OfflineVoiceCommand("PLAY_MEDIA", emptyMap(), OfflineCommandCategory.MEDIA, norm, confidence)

            matchesAny(norm, "pause music", "stop music", "pause media", "pause playback", "gaana roko") ->
                OfflineVoiceCommand("PAUSE_MEDIA", emptyMap(), OfflineCommandCategory.MEDIA, norm, confidence)

            matchesAny(norm, "next track", "next song", "skip song", "skip track", "agla gaana") ->
                OfflineVoiceCommand("NEXT_TRACK", emptyMap(), OfflineCommandCategory.MEDIA, norm, confidence)

            matchesAny(norm, "previous track", "previous song", "last song", "pichla gaana") ->
                OfflineVoiceCommand("PREVIOUS_TRACK", emptyMap(), OfflineCommandCategory.MEDIA, norm, confidence)

            // Accessibility Voice Navigation & Scroll
            matchesAny(norm, "go back", "navigate back", "back") ->
                OfflineVoiceCommand("VOICE_NAV_BACK", emptyMap(), OfflineCommandCategory.NAVIGATION, norm, confidence)

            matchesAny(norm, "go home", "home screen", "navigate home") ->
                OfflineVoiceCommand("VOICE_NAV_HOME", emptyMap(), OfflineCommandCategory.NAVIGATION, norm, confidence)

            matchesAny(norm, "recent apps", "show recents", "open recents") ->
                OfflineVoiceCommand("VOICE_NAV_RECENTS", emptyMap(), OfflineCommandCategory.NAVIGATION, norm, confidence)

            norm == "scroll down" || norm == "scroll up" ->
                OfflineVoiceCommand(
                    "ACCESSIBILITY_SCROLL",
                    mapOf("direction" to norm.removePrefix("scroll ").trim()),
                    OfflineCommandCategory.NAVIGATION,
                    norm,
                    confidence
                )

            // Offline Time, Date, Notifications, Alarm & Reminder
            matchesAny(
                norm,
                "what time is it", "tell me the time", "current time", "time", "kitne baje hain",
                "today's date", "todays date", "what is the date", "what day is it", "date"
            ) -> OfflineVoiceCommand("TIME_DATE", emptyMap(), OfflineCommandCategory.UTILITY, norm, confidence)

            matchesAny(norm, "read my notifications", "read notifications", "check notifications", "any notifications") ->
                OfflineVoiceCommand("READ_NOTIFICATIONS", emptyMap(), OfflineCommandCategory.UTILITY, norm, confidence)

            norm.startsWith("remind me to ") -> {
                val title = norm.removePrefix("remind me to ").trim()
                if (title.isNotBlank()) {
                    OfflineVoiceCommand(
                        "SET_REMINDER",
                        mapOf("title" to title, "minutes" to "15"),
                        OfflineCommandCategory.UTILITY,
                        norm,
                        confidence
                    )
                } else null
            }

            norm.startsWith("set alarm") || norm.startsWith("set an alarm") -> {
                val timeMatch = Regex("(\\d{1,2})(?::(\\d{2}))?").find(norm)
                val args = buildMap {
                    timeMatch?.groupValues?.getOrNull(1)?.let { put("hour", it) }
                    timeMatch?.groupValues?.getOrNull(2)?.takeIf { it.isNotBlank() }?.let { put("minute", it) }
                    put("label", "NOVA Alarm")
                }
                OfflineVoiceCommand("CREATE_ALARM", args, OfflineCommandCategory.UTILITY, norm, confidence)
            }

            // Generic App Launching ("open <app>", "launch <app>", "start <app>")
            norm.startsWith("open ") || norm.startsWith("launch ") || norm.startsWith("start ") -> {
                val targetApp = norm
                    .removePrefix("open ")
                    .removePrefix("launch ")
                    .removePrefix("start ")
                    .removePrefix("the ")
                    .trim()
                if (targetApp.isNotBlank()) {
                    OfflineVoiceCommand(
                        commandId = "OPEN_APP",
                        args = mapOf("app_name" to targetApp),
                        category = OfflineCommandCategory.APPS,
                        matchedPhrase = norm,
                        confidence = confidence
                    )
                } else null
            }

            else -> null
        }
    }

    fun supportedCommandCatalog(): List<OfflineCommandSpec> = listOf(
        OfflineCommandSpec(
            commandId = "FLASHLIGHT_ON",
            category = OfflineCommandCategory.HARDWARE,
            samplePhrases = listOf("Flashlight on", "Torch on"),
            description = "Turn on the rear camera flashlight"
        ),
        OfflineCommandSpec(
            commandId = "FLASHLIGHT_OFF",
            category = OfflineCommandCategory.HARDWARE,
            samplePhrases = listOf("Flashlight off", "Torch off"),
            description = "Turn off the flashlight"
        ),
        OfflineCommandSpec(
            commandId = "VOLUME_UP",
            category = OfflineCommandCategory.HARDWARE,
            samplePhrases = listOf("Volume up", "Increase volume"),
            description = "Raise media volume"
        ),
        OfflineCommandSpec(
            commandId = "VOLUME_DOWN",
            category = OfflineCommandCategory.HARDWARE,
            samplePhrases = listOf("Volume down", "Decrease volume"),
            description = "Lower media volume"
        ),
        OfflineCommandSpec(
            commandId = "VOLUME_MUTE",
            category = OfflineCommandCategory.HARDWARE,
            samplePhrases = listOf("Mute volume", "Mute audio"),
            description = "Mute media playback"
        ),
        OfflineCommandSpec(
            commandId = "BRIGHTNESS_UP",
            category = OfflineCommandCategory.HARDWARE,
            samplePhrases = listOf("Brightness up", "Increase brightness"),
            description = "Increase screen brightness"
        ),
        OfflineCommandSpec(
            commandId = "BRIGHTNESS_DOWN",
            category = OfflineCommandCategory.HARDWARE,
            samplePhrases = listOf("Brightness down", "Dim screen"),
            description = "Decrease screen brightness"
        ),
        OfflineCommandSpec(
            commandId = "OPEN_CAMERA",
            category = OfflineCommandCategory.APPS,
            samplePhrases = listOf("Open Camera", "Launch Camera"),
            description = "Open the device camera"
        ),
        OfflineCommandSpec(
            commandId = "OPEN_APP",
            category = OfflineCommandCategory.APPS,
            samplePhrases = listOf("Open WhatsApp", "Open Spotify", "Open Calculator"),
            description = "Launch an installed app by name"
        ),
        OfflineCommandSpec(
            commandId = "PLAY_MEDIA",
            category = OfflineCommandCategory.MEDIA,
            samplePhrases = listOf("Play music", "Pause music", "Next track", "Previous track"),
            description = "Control offline media playback"
        ),
        OfflineCommandSpec(
            commandId = "OPEN_SETTINGS",
            category = OfflineCommandCategory.NAVIGATION,
            samplePhrases = listOf("Open settings", "WiFi settings", "Bluetooth settings", "Go home", "Go back"),
            description = "Navigate system screens and settings"
        ),
        OfflineCommandSpec(
            commandId = "TIME_DATE",
            category = OfflineCommandCategory.UTILITY,
            samplePhrases = listOf("What time is it?", "Read notifications", "Remind me to call mom"),
            description = "Check time, notifications, alarms, and reminders offline"
        )
    )

    /**
     * Generates a Vosk JSON phrase-list grammar for high-precision offline command recognition.
     */
    fun buildVoskGrammarJson(): String {
        val phrases = listOf(
            "flashlight on",
            "flashlight off",
            "torch on",
            "torch off",
            "volume up",
            "volume down",
            "increase volume",
            "decrease volume",
            "mute volume",
            "brightness up",
            "brightness down",
            "open camera",
            "open whatsapp",
            "open youtube",
            "open spotify",
            "open settings",
            "wifi settings",
            "bluetooth settings",
            "hotspot settings",
            "battery status",
            "storage info",
            "play music",
            "pause music",
            "next track",
            "previous track",
            "go back",
            "go home",
            "recent apps",
            "scroll down",
            "scroll up",
            "what time is it",
            "read notifications",
            "read my notifications",
            "[unk]"
        )
        return phrases.joinToString(prefix = "[", postfix = "]") { phrase ->
            val escaped = phrase.replace("\\", "\\\\").replace("\"", "\\\"")
            "\"$escaped\""
        }
    }

    private fun matchesAny(input: String, vararg candidates: String): Boolean {
        return candidates.any { candidate ->
            input == candidate || input.contains(candidate)
        }
    }
}
