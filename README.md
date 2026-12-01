# BiteLog

**Snap a photo of your meal, speak what's on your plate, and log calories & macros directly to MyFitnessPal — 100% on-device with no backend server.**

## Download & Install (Android 8.0+)

1. Go to **[Releases](https://github.com/flaviojmendes/snap-macro/releases)** and download the latest **`BiteLog-v1.3.0.apk`**.
2. Tap the downloaded APK on your Android phone (allow *"Install unknown apps"* for your browser/files app if prompted).
3. Follow the built-in 4-step **Setup Guide** inside BiteLog:
   - **Pick an AI provider** — supports **On-Device Gemini Nano** *(Pixel 8+ / AICore phones, \$0, no API key needed!)*, **Google Gemini** *(free tier via Google AI Studio)*, **OpenAI**, **Anthropic Claude**, and **OpenRouter / Custom OpenAI-compatible APIs**.
   - **Connect MyFitnessPal** — sign in once via the in-app browser (supports email/password and Google Sign-In).
   - **Grant Camera & Microphone** permissions and choose your voice language (`pt-BR` / `en-US`).
4. *(Optional)* Long-press your home screen → **Widgets** to add **BiteLog Quick Log** (1-tap camera capture) and **BiteLog Calorie Balance** (calories spent vs. consumed and estimated kg lost/gained today, powered by Android Health Connect or your daily burn target).

## Features

- **Express Photo + Voice Capture:** Full-screen CameraX viewfinder with real-time speech transcription (`pt-BR` / `en-US`) and one-tap meal-of-the-day selector (`Auto Meal`, `Breakfast`, `Lunch`, `Dinner`, `Snacks`).
- **Bring Your Own AI (or Run 100% On-Device):**
  - **On-Device (Gemini Nano)** via Android AICore (`ML Kit GenAI Prompt API` — works offline on Pixel 8/9/10/11 & compatible AICore phones with zero API key)
  - **Google Gemini** (`gemini-3.5-flash-lite`, `gemini-3.8-flash`, `gemini-4-neon`)
  - **OpenAI** (`gpt-6.1-terra`, `gpt-6-luna`, `gpt-6.1-sol`)
  - **Anthropic Claude** (`claude-haiku-5-5`, `claude-sonnet-5-5`, `claude-opus-5-5`)
  - **OpenRouter / Custom** (Groq, Together, Ollama, or any OpenAI-compatible vision endpoint)
- **Direct MyFitnessPal Sync:** Creates a private custom food and logs it straight to your daily diary. Offline or expired sessions automatically queue locally in Room for one-tap retry.
- **In-App OTA Updates:** Automatically checks GitHub Releases for newer versions, verifies the APK SHA-256 digest, downloads in-app with a progress bar, and installs in-place while preserving your data.
- **100% Private:** No intermediary server. API keys and MyFitnessPal session cookies stay encrypted on your device with Android Keystore (`EncryptedSharedPreferences`).

## Build From Source

Requires JDK 17 and Android SDK 35.

```sh
./gradlew testDebugUnitTest assembleDebug
```

To build a signed release APK locally, create a git-ignored `keystore.properties` in the project root:

```properties
storeFile=snapmacro-release.jks
storePassword=YOUR_STORE_PASSWORD
keyAlias=snapmacro
keyPassword=YOUR_KEY_PASSWORD
```

Then run:

```sh
./gradlew assembleRelease
```
