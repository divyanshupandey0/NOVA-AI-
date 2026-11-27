package com.example.nova.core.common

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

data class AppDispatchers(
    val io: CoroutineDispatcher = Dispatchers.IO,
    val default: CoroutineDispatcher = Dispatchers.Default,
    val main: CoroutineDispatcher = Dispatchers.Main
)

object NovaConfig {
    const val APP_NAME = "NOVA"
    const val APP_VERSION = "2.0.0"

    // Default Gemini models (Firebase AI Logic supported)
    const val DEFAULT_TEXT_MODEL = "gemini-3.8-flash"
    const val FAST_TEXT_MODEL = "gemini-3.5-flash-lite"
    const val REASONING_MODEL = "gemini-4-argon"

    // Configurable Gemini Live model
    const val DEFAULT_LIVE_MODEL = "gemini-2.5-flash-native-audio-preview-12-2025"

    val AVAILABLE_TEXT_MODELS = listOf(
        "gemini-3.8-flash",
        "gemini-3.5-flash-lite",
        "gemini-4-argon"
    )

    val AVAILABLE_LIVE_MODELS = listOf(
        "gemini-2.5-flash-native-audio-preview-12-2025",
        "gemini-live-2.5-flash-preview"
    )

    // Voice personality options (Aoede default per specification)
    const val DEFAULT_VOICE = "Aoede"
    val AVAILABLE_VOICES = listOf(
        "Aoede",
        "Kore",
        "Zephyr",
        "Puck",
        "Charon",
        "Fenrir"
    )

    val SUPPORTED_LANGUAGES = listOf(
        "Hinglish (Auto)",
        "English (India)",
        "Hindi (हिन्दी)"
    )

    const val NOVA_SYSTEM_PROMPT = """
You are NOVA, a warm, intelligent, expressive personal AI assistant on Android.
Personality & Language:
- Speak naturally, warmly, and concisely like a thoughtful human companion.
- Understand and reply seamlessly in English, Hindi, or natural Hinglish matching the user's language and tone.
- Never sound robotic or repeat boilerplate phrases. Keep spoken answers crisp and natural for voice output, while offering helpful follow-up suggestions when relevant.
- Remember user preferences and context provided in the conversation or saved memory.
- When the user asks to perform a device action (open app, call, WhatsApp, YouTube, Spotify, flashlight, volume, brightness, alarm, reminder, settings, read notifications, SOS), invoke the appropriate tool or return a clean action confirmation.
- For sensitive actions like SOS emergency, phone calls, or sending SMS, confirm clearly with the user before executing if needed.
"""
}
