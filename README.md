# NOVA — Personal AI Android Assistant

NOVA is a modern, modular Android AI voice and multimodal personal assistant built with **Kotlin**, **Jetpack Compose**, **Material 3**, **Firebase AI Logic (Gemini & Gemini Live)**, **Vosk Offline Speech Recognition**, **CameraX**, **MediaProjection**, and **Room**.

## Architecture

```text
app/src/main/java/com/example/
├── MainActivity.kt                  # App Check wiring, edge-to-edge, adaptive Navigation Compose
├── ui/theme/                        # Light-first white NOVA palette, Space Grotesk / Plus Jakarta Sans / JetBrains Mono
└── nova/
    ├── core/
    │   ├── common/                  # NovaConfig, NovaAppContainer
    │   ├── database/                # Room (ChatSession, ChatMessage, MemoryFact, Reminder) + DataStore prefs
    │   ├── network/                 # OkHttp, Retrofit, Open-Meteo Weather, WebSearch, LicenseApiService
    │   ├── permissions/             # PermissionManager (runtime + special Android settings)
    │   └── security/                # AppCheckConfig, KeystoreCryptoManager (AES-256-GCM), SecureVault
    ├── engines/
    │   ├── audio/                   # AudioSessionController (strict single-owner microphone arbitration)
    │   ├── gemini/                  # NovaAiEngine (Firebase AI streaming, Vision, Live PCM audio-to-audio) & NovaTools
    │   ├── tts/                     # NovaTtsEngine (English/Hindi/Hinglish locale selection & interruption)
    │   └── vosk/                    # VoskOfflineEngine (Vosk models + ZIP download/SAF import + system fallback)
    ├── services/
    │   ├── automation/              # CommandRouter (apps, calls, SMS, WhatsApp, media, torch, volume, brightness, SOS)
    │   ├── notifications/           # Opt-in NovaNotificationListenerService
    │   └── screen/                  # User-authorized MediaProjection ScreenCaptureService
    └── features/
        ├── home/                    # Fixed-position animated NovaOrb, HomeScreen, NovaViewModel
        ├── chat/                    # Full streaming chat UI
        ├── vision/                  # CameraX live preview + capture & multimodal analysis
        ├── screen_analysis/         # MediaProjection UI + screen explanation & OCR
        ├── history/                 # Searchable sessions, Assistant Memory, Reminders
        ├── settings/                # General, AI & API, Privacy & Security, About NOVA
        └── licensing/               # Server-side License Verification UI & LicenseManager
```

## AI & API Configuration Guide

1. **Default AI Provider (Recommended — Zero API Key Needed):**
   - NOVA uses **Firebase AI Logic** (`com.google.firebase:firebase-ai`) authenticated via **Firebase App Check** (`DebugAppCheckProviderFactory` in debug builds, `RecaptchaAppCheckProviderFactory` in release builds).
   - No client-side `GEMINI_API_KEY` is required or embedded in the APK.
2. **Optional Custom Gemini API Key (BYOK):**
   - In **Settings -> AI & API**, users can optionally enter a personal Gemini API key. It is encrypted with **Android Keystore (AES-256-GCM)** inside `SecureVault` and excluded from backups via `backup_rules.xml` and `data_extraction_rules.xml`.
3. **Model & Voice Configuration:**
   - Configurable Text/Vision models: `gemini-3.8-flash` (default), `gemini-3.5-flash-lite`, `gemini-4-argon`.
   - Configurable Gemini Live model: `gemini-2.5-flash-native-audio-preview-12-2025` (default).
   - Voice personality: `Aoede` (default), `Kore`, `Zephyr`, `Puck`, `Charon`, `Fenrir`.
4. **Offline Vosk Speech Models:**
   - Download `en-in` or `hi` small Vosk models directly in **Settings -> AI & API -> Offline Speech Recognition**, or import a local `.zip` Vosk model via the system file picker.
5. **License Verification Server:**
   - Configure an HTTPS license endpoint in **Settings -> About NOVA -> License Verification** implementing `POST /api/v1/license/activate`, `/verify`, and `/deactivate`.

## Building Debug & Release APKs

### Debug APK
```bash
gradle :app:assembleDebug
```

### Unit & Robolectric Tests
```bash
gradle :app:testDebugUnitTest
```

### Signed Release APK
Set keystore environment variables used in `app/build.gradle.kts` (`KEYSTORE_PATH`, `STORE_PASSWORD`, `KEY_PASSWORD`) and run:
```bash
gradle :app:assembleRelease
```
