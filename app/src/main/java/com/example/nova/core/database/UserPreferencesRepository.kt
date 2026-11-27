package com.example.nova.core.database

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.nova.core.common.NovaConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.novaDataStore: DataStore<Preferences> by preferencesDataStore(name = "nova_settings")

enum class NovaThemeMode {
    LIGHT, SYSTEM, DARK
}

data class UserPreferences(
    val language: String = NovaConfig.SUPPORTED_LANGUAGES.first(),
    val themeMode: NovaThemeMode = NovaThemeMode.DARK,
    val voiceName: String = NovaConfig.DEFAULT_VOICE,
    val speechSpeed: Float = 1.0f,
    val textModel: String = NovaConfig.DEFAULT_TEXT_MODEL,
    val liveModel: String = NovaConfig.DEFAULT_LIVE_MODEL,
    val useCustomApiKey: Boolean = false,
    val autoSpeakResponses: Boolean = true,
    val preferOfflineSpeech: Boolean = false,
    val autoListenOnLaunch: Boolean = false,
    val notificationsEnabled: Boolean = true,
    val voskLanguage: String = "en-in",
    val batterySaverMode: Boolean = false,
    val sosEmergencyNumber: String = "112",
    val accessibilityAutomationEnabled: Boolean = false,
    val announceNotificationsAutomatically: Boolean = false,
    val allowedNotificationPackages: Set<String> = emptySet()
)

class UserPreferencesRepository(private val context: Context) {

    val preferences: Flow<UserPreferences> = context.novaDataStore.data.map { prefs ->
        UserPreferences(
            language = prefs[KEY_LANGUAGE] ?: NovaConfig.SUPPORTED_LANGUAGES.first(),
            themeMode = runCatching {
                NovaThemeMode.valueOf(prefs[KEY_THEME] ?: NovaThemeMode.DARK.name)
            }.getOrDefault(NovaThemeMode.DARK),
            voiceName = prefs[KEY_VOICE_NAME] ?: NovaConfig.DEFAULT_VOICE,
            speechSpeed = prefs[KEY_SPEECH_SPEED] ?: 1.0f,
            textModel = prefs[KEY_TEXT_MODEL] ?: NovaConfig.DEFAULT_TEXT_MODEL,
            liveModel = prefs[KEY_LIVE_MODEL] ?: NovaConfig.DEFAULT_LIVE_MODEL,
            useCustomApiKey = prefs[KEY_USE_CUSTOM_API_KEY] ?: false,
            autoSpeakResponses = prefs[KEY_AUTO_SPEAK] ?: true,
            preferOfflineSpeech = prefs[KEY_PREFER_OFFLINE] ?: false,
            autoListenOnLaunch = prefs[KEY_AUTO_LISTEN] ?: false,
            notificationsEnabled = prefs[KEY_NOTIFICATIONS] ?: true,
            voskLanguage = prefs[KEY_VOSK_LANG] ?: "en-in",
            batterySaverMode = prefs[KEY_BATTERY_SAVER] ?: false,
            sosEmergencyNumber = prefs[KEY_SOS_NUMBER] ?: "112",
            accessibilityAutomationEnabled = prefs[KEY_ACCESSIBILITY_AUTOMATION] ?: false,
            announceNotificationsAutomatically = prefs[KEY_ANNOUNCE_NOTIFICATIONS] ?: false,
            allowedNotificationPackages = prefs[KEY_ALLOWED_NOTIFICATION_APPS] ?: emptySet()
        )
    }

    suspend fun setLanguage(language: String) = edit { it[KEY_LANGUAGE] = language }
    suspend fun setThemeMode(mode: NovaThemeMode) = edit { it[KEY_THEME] = mode.name }
    suspend fun setVoiceName(voice: String) = edit { it[KEY_VOICE_NAME] = voice }
    suspend fun setSpeechSpeed(speed: Float) = edit { it[KEY_SPEECH_SPEED] = speed.coerceIn(0.6f, 1.8f) }
    suspend fun setTextModel(model: String) = edit { it[KEY_TEXT_MODEL] = model }
    suspend fun setLiveModel(model: String) = edit { it[KEY_LIVE_MODEL] = model }
    suspend fun setUseCustomApiKey(enabled: Boolean) = edit { it[KEY_USE_CUSTOM_API_KEY] = enabled }
    suspend fun setAutoSpeakResponses(enabled: Boolean) = edit { it[KEY_AUTO_SPEAK] = enabled }
    suspend fun setPreferOfflineSpeech(enabled: Boolean) = edit { it[KEY_PREFER_OFFLINE] = enabled }
    suspend fun setAutoListenOnLaunch(enabled: Boolean) = edit { it[KEY_AUTO_LISTEN] = enabled }
    suspend fun setNotificationsEnabled(enabled: Boolean) = edit { it[KEY_NOTIFICATIONS] = enabled }
    suspend fun setVoskLanguage(lang: String) = edit { it[KEY_VOSK_LANG] = lang }
    suspend fun setBatterySaverMode(enabled: Boolean) = edit { it[KEY_BATTERY_SAVER] = enabled }
    suspend fun setSosEmergencyNumber(number: String) = edit { it[KEY_SOS_NUMBER] = number.trim() }
    suspend fun setAccessibilityAutomationEnabled(enabled: Boolean) = edit {
        it[KEY_ACCESSIBILITY_AUTOMATION] = enabled
    }
    suspend fun setAnnounceNotificationsAutomatically(enabled: Boolean) = edit {
        it[KEY_ANNOUNCE_NOTIFICATIONS] = enabled
    }
    suspend fun setAllowedNotificationPackages(packages: Set<String>) = edit {
        it[KEY_ALLOWED_NOTIFICATION_APPS] = packages
    }

    suspend fun resetDefaults() {
        context.novaDataStore.edit { it.clear() }
    }

    private suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        context.novaDataStore.edit(block)
    }

    companion object {
        private val KEY_LANGUAGE = stringPreferencesKey("language")
        private val KEY_THEME = stringPreferencesKey("theme_mode")
        private val KEY_VOICE_NAME = stringPreferencesKey("voice_name")
        private val KEY_SPEECH_SPEED = floatPreferencesKey("speech_speed")
        private val KEY_TEXT_MODEL = stringPreferencesKey("text_model")
        private val KEY_LIVE_MODEL = stringPreferencesKey("live_model")
        private val KEY_USE_CUSTOM_API_KEY = booleanPreferencesKey("use_custom_api_key")
        private val KEY_AUTO_SPEAK = booleanPreferencesKey("auto_speak")
        private val KEY_PREFER_OFFLINE = booleanPreferencesKey("prefer_offline")
        private val KEY_AUTO_LISTEN = booleanPreferencesKey("auto_listen")
        private val KEY_NOTIFICATIONS = booleanPreferencesKey("notifications_enabled")
        private val KEY_VOSK_LANG = stringPreferencesKey("vosk_lang")
        private val KEY_BATTERY_SAVER = booleanPreferencesKey("battery_saver_mode")
        private val KEY_SOS_NUMBER = stringPreferencesKey("sos_number")
        private val KEY_ACCESSIBILITY_AUTOMATION = booleanPreferencesKey("accessibility_automation_enabled")
        private val KEY_ANNOUNCE_NOTIFICATIONS = booleanPreferencesKey("announce_notifications_auto")
        private val KEY_ALLOWED_NOTIFICATION_APPS = stringSetPreferencesKey("allowed_notification_apps")
    }
}
