# YESMIN AI (Android)

Kotlin · Jetpack Compose · Material 3 · MVVM · Room · DataStore · Gemini REST API.

## Build
1. Open the `YesminAI` folder in **Android Studio (Koala or newer, JDK 17)**. Let Gradle sync (it generates the wrapper).
2. Run on a real device (Android 11+, API 30+). Speech recognition needs Google's speech service.
3. In the app: **Settings → AI Brain** → paste a Gemini API key (https://aistudio.google.com/apikey) → *Save key* → *Test connection*.
4. Settings → Permissions: grant microphone; enable the **Accessibility service** (for screen assistant/back/home/scroll/tap/screenshots); optionally "Modify system settings" (brightness).

## Voice commands that work out of the box (Hindi / English / Hinglish)
open youtube / whatsapp kholo · play arijit singh · flashlight on/off · volume up/down/50 · brightness up/50 ·
go back · go home · scroll down · tap <button text> · take a screenshot · selected text ·
weather in Mumbai · calculate 25 times 4 · remind me in 10 minutes to drink water · note down buy milk

Anything else goes to Gemini with Yesmin's persona.

## Architecture
- `ai/AiProvider.kt` – `AiProvider` interface + `GeminiProvider` (add new providers to `Providers.all`)
- `ai/Persona.kt` – persona / mode prompts, memory tag extraction
- `ai/Engine.kt` – prompt build, history, memory, persistence
- `data/` – Room (chat, memory, notes, reminders, custom commands), DataStore settings, encrypted API-key store
- `device/` – command router, device control, accessibility service, screen assistant, reminders
- `voice/VoiceEngine.kt` – SpeechRecognizer + TextToSpeech
- `ui/` – Compose screens, orb, waveform, code blocks
