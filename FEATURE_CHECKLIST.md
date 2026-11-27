# NOVA — Feature Preservation & Verification Checklist

Note on original MAX AI APK inspection: No pre-existing APK binary was present in the initial workspace. Every requested MAX AI / NOVA capability below has been mapped directly to a modular Kotlin/Compose component with real Android SDK and Firebase AI Logic implementations.

## Capability Mapping Checklist

- [x] **Core AI Assistant**: Streaming English, Hindi, and Hinglish responses (`NovaAiEngine`), context-aware multi-turn chat (`NovaRepository`), assistant memory (`MemoryFactEntity`), and user preferences (`UserPreferencesRepository`).
- [x] **Gemini Live Voice Engine**: Configurable Live model (`gemini-2.5-flash-native-audio-preview-12-2025`), bidirectional 16kHz PCM input / 24kHz PCM output, `Aoede` voice default, barge-in interruption (`LiveServerContent.interrupted` clears `AudioTrack`), tool calling (`NovaTools`), and automatic reconnection.
- [x] **Offline Speech Recognition**: `VoskOfflineEngine` (`org.vosk`) with local Indian English (`en-in`) & Hindi (`hi`) model download/ZIP import, confidence extraction, Android `SpeechRecognizer` offline fallback, and strict single-owner microphone arbitration via `AudioSessionController`.
- [x] **Centralized TTS Engine**: `NovaTtsEngine` with `en-IN`/`hi-IN` auto-selection, speech speed control, duplicate playback guard, and immediate interruption.
- [x] **Android Device Automation**: `CommandRouter` supporting `OPEN_APP`, `CLOSE_APP` (Android-compliant app info/recents guidance), `APP_SEARCH`, `CALL`, `SMS`, `WHATSAPP_CALL`, `WHATSAPP_MSG`, `YOUTUBE_PLAY`, `SPOTIFY_PLAY`, `PLAY_MEDIA`, `PAUSE_MEDIA`, `NEXT_TRACK`, `PREVIOUS_TRACK`, `FLASHLIGHT_ON/OFF`, `VOLUME_UP/DOWN`, `BRIGHTNESS_UP/DOWN`, `READ_NOTIFICATIONS`, `SET_REMINDER`, `CREATE_ALARM`, `OPEN_SETTINGS`, `CLIPBOARD_ACTION`, `WEATHER` (Open-Meteo), `WEB_SEARCH` (DuckDuckGo/Wikipedia), `TIME_DATE`, `VOICE_NAV_*` (opt-in `NovaAccessibilityService`), and `SOS_EMERGENCY` (with explicit confirmation dialog).
- [x] **Camera Vision**: `VisionScreen` with CameraX front/rear switch, torch toggle, frame capture, OCR, object identification, and multimodal Q&A.
- [x] **Screen Sharing & Analysis**: `ScreenCaptureService` (`MediaProjection` with `foregroundServiceType="mediaProjection"`), persistent active indicator, instant stop, and `ScreenAnalysisScreen` Q&A.
- [x] **Conversation History & Memory**: `HistoryMemoryScreen` with searchable chat sessions, new/switch/delete/clear history, memory CRUD, and reminders.
- [x] **NOVA UI / UX**: Clean white theme, fixed-position animated `NovaOrb` (`Idle`, `Listening`, `Thinking`, `Speaking`, `Error`), compact controls, responsive `NavigationRail` on large screens, custom adaptive app icon, and locally bundled Google Fonts.
- [x] **Settings & Security**: 4-section `SettingsScreen`, API connection tester, Android Keystore AES-256-GCM `SecureVault`, backup exclusions (`backup_rules.xml`), and runtime/special permission controls.
- [x] **License Verification**: `LicenseManager` & `LicenseScreen` with HTTPS server-side activate/verify/deactivate, application ID & device binding, and no fabricated offline fallback.
