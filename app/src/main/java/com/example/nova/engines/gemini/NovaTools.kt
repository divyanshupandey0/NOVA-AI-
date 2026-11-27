package com.example.nova.engines.gemini

import com.google.firebase.ai.type.FunctionDeclaration
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.Tool

/**
 * Gemini Function Calling declarations mapping NOVA's Android device automation,
 * memory, reminders, weather, and search capabilities.
 */
object NovaTools {

    val executeDeviceAction = FunctionDeclaration(
        name = "executeDeviceAction",
        description = "Execute an Android device automation command: open/switch/search apps, camera, flashlight, volume/brightness (relative or exact percent), battery/storage info, DND/rotation, settings (wifi, bluetooth, hotspot, display, sound), calls, SMS, contacts, WhatsApp, media sessions, notifications/actions, accessibility UI inspect/tap/scroll/type, screen text OCR, or SOS.",
        parameters = mapOf(
            "command" to Schema.enumeration(
                values = listOf(
                    "OPEN_CAMERA",
                    "LAUNCH_CAMERA_VISION",
                    "OPEN_APP",
                    "SWITCH_APP",
                    "CLOSE_APP",
                    "APP_SEARCH",
                    "SEARCH_CONTACTS",
                    "CALL",
                    "SMS",
                    "WHATSAPP_CALL",
                    "WHATSAPP_MSG",
                    "YOUTUBE_PLAY",
                    "SPOTIFY_PLAY",
                    "PLAY_MEDIA",
                    "PAUSE_MEDIA",
                    "NEXT_TRACK",
                    "PREVIOUS_TRACK",
                    "NOW_PLAYING",
                    "FLASHLIGHT_ON",
                    "FLASHLIGHT_OFF",
                    "VOLUME_UP",
                    "VOLUME_DOWN",
                    "VOLUME_MUTE",
                    "SET_VOLUME",
                    "BRIGHTNESS_UP",
                    "BRIGHTNESS_DOWN",
                    "SET_BRIGHTNESS",
                    "BATTERY_STATUS",
                    "STORAGE_STATUS",
                    "TOGGLE_DND",
                    "TOGGLE_ROTATION",
                    "READ_NOTIFICATIONS",
                    "READ_CALL_NOTIFICATIONS",
                    "DISMISS_NOTIFICATION",
                    "NOTIFICATION_ACTION",
                    "CREATE_ALARM",
                    "OPEN_SETTINGS",
                    "VOICE_NAV_BACK",
                    "VOICE_NAV_HOME",
                    "VOICE_NAV_RECENTS",
                    "VOICE_NAV_NOTIFICATIONS",
                    "VOICE_NAV_QUICK_SETTINGS",
                    "ACCESSIBILITY_INSPECT",
                    "ACCESSIBILITY_TAP",
                    "ACCESSIBILITY_SCROLL",
                    "ACCESSIBILITY_TYPE",
                    "EXTRACT_SCREEN_TEXT",
                    "OPEN_SCREEN_SHARE",
                    "SOS_EMERGENCY"
                ),
                description = "The exact automation action to execute"
            ),
            "target" to Schema.string(
                description = "App name, contact name/number, UI element label, notification query, search query, or settings section (optional)",
                nullable = true
            ),
            "message" to Schema.string(
                description = "SMS/WhatsApp message body, text to type, alarm label, or notification action label (optional)",
                nullable = true
            ),
            "value" to Schema.string(
                description = "Numeric percentage (0-100), scroll direction (up/down/left/right), or on/off/toggle state (optional)",
                nullable = true
            )
        ),
        optionalParameters = listOf("target", "message", "value")
    )

    val saveMemoryFact = FunctionDeclaration(
        name = "saveMemoryFact",
        description = "Save an important user preference, personal detail, or routine into NOVA's persistent memory.",
        parameters = mapOf(
            "category" to Schema.enumeration(
                values = listOf("preference", "personal", "routine", "note"),
                description = "Category of memory"
            ),
            "content" to Schema.string(description = "Concise fact to remember about the user")
        )
    )

    val createReminder = FunctionDeclaration(
        name = "createReminder",
        description = "Create a local reminder for the user.",
        parameters = mapOf(
            "title" to Schema.string(description = "What to remind the user about"),
            "minutes" to Schema.integer(description = "Minutes from now")
        )
    )

    val getWeather = FunctionDeclaration(
        name = "getWeather",
        description = "Get live current weather conditions for a city.",
        parameters = mapOf(
            "city" to Schema.string(description = "City name, e.g. Mumbai, Delhi, Bengaluru")
        )
    )

    val webSearch = FunctionDeclaration(
        name = "webSearch",
        description = "Search the web for factual or current information.",
        parameters = mapOf(
            "query" to Schema.string(description = "Search query")
        )
    )

    fun allTools(): List<Tool> = listOf(
        Tool.functionDeclarations(
            listOf(
                executeDeviceAction,
                saveMemoryFact,
                createReminder,
                getWeather,
                webSearch
            )
        )
    )
}
