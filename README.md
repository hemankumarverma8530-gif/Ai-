# MyraAI – Android AI Voice Assistant (Java)

Offline voice commands + Gemini Live (native audio) conversation, girlfriend / boyfriend / normal modes,
animated avatar UI. **Pure Java**, XML layouts, minSdk 24, targetSdk 35.

## Voice models (Settings → Voice model)
| Label | Model ID |
|---|---|
| Gemini 3.8 Live | `gemini-3.8-live` |
| Gemini 3.1 Flash Live (preview) | `gemini-3.1-flash-live-preview` |
| Gemini 2.5 Flash Native Audio (Dec 2025) | `gemini-2.5-flash-native-audio-preview-12-2025` |

Model badalte hi naya Live session naye model se shuru hota hai (`AIChatManager.restartSession()`).
Model IDs `VoiceModel.java` me hain, aage naya model aaye to bas ek line add karo.

## Setup (step by step)
1. **Android Studio** (latest stable) install karo, JDK 17 (Studio ke saath aata hai).
2. `MyraAI` folder ko *File → Open* se kholo. Gradle sync apne aap chalega
   (gradle wrapper jar Studio khud bana leta hai; ya *File → Settings → Build Tools → Gradle* me Gradle 8.9 chuno).
3. **Gemini API key** lo: https://aistudio.google.com/apikey
4. Project root me `local.properties` kholo (Studio bana deta hai, `sdk.dir` already hoga) aur ye line add karo:
   ```
   GEMINI_API_KEY=AIza...tumhari_key
   ```
   (ya app chalane ke baad *Settings → Gemini API key* me daalo; wahan key encrypted store hoti hai.)
5. Phone par **USB debugging** on karo, phone connect karke ▶ Run dabao.
6. Offline recognition ke liye phone me: *Settings → Google → Voice / Offline speech recognition* me Hindi (India) aur English (India) download karo.

## APK build
* Debug APK: *Build → Build Bundle(s)/APK(s) → Build APK(s)*  
  ya terminal: `./gradlew assembleDebug` → `app/build/outputs/apk/debug/app-debug.apk`
* Release APK: *Build → Generate Signed Bundle / APK* (keystore banao). ProGuard rules `app/proguard-rules.pro` me hain.

## Dependencies
appcompat 1.7.0, material 1.12.0, constraintlayout 2.1.4, recyclerview 1.3.2, core 1.13.1,
security-crypto 1.1.0-alpha06 (API key encryption), okhttp 4.12.0 (WebSocket), gson 2.10.1.

## Architecture
```
UI           MainActivity, SettingsActivity, AvatarView, WaveformView, ChatAdapter
Brain        AIChatManager (singleton orchestrator, state machine, auto online/offline switch)
Online       GeminiApiService (Live WebSocket) + AudioStreamer (16 kHz mic in, 24 kHz speaker out)
Offline      VoiceRecognizerManager (SpeechRecognizer + wake word) + TTSManager (offline TTS)
Commands     CommandProcessor (parse) -> ActionExecutor -> Flashlight/Bluetooth/Wifi/ContactHelper
Support      PersonalityManager, PermissionManager, AppPrefs, ListeningService (foreground), VoiceModel
```

## Commands (English / Hinglish)
open camera, open gallery, open WhatsApp/YouTube/Instagram/<koi bhi app>, flashlight on/off, Bluetooth on/off,
Wi-Fi on/off, brightness increase/decrease (badhao/kam karo), mute phone, play/stop music,
call Rahul, dial Mom, message John (saying hi), open contacts, time, date, battery, stop listening.

## Android ki limits (important, honest notes)
* **Wi-Fi / Bluetooth**: Android 10/13+ me normal apps ye toggle nahi kar sakte. App system panel / confirm dialog
  kholta hai, ek tap aapko karna padega. `WifiController` aur `BluetoothController` me yahi fallback hai.
* **Brightness**: pehli baar "Modify system settings" permission deni hogi. **Mute (silent)**: Do-Not-Disturb access chahiye.
* **Wake word** ("Hey Myra" / "Hey Nova") SpeechRecognizer par chalta hai, isliye battery zyada khata hai aur kabhi galat sun sakta hai.
  Production ke liye Picovoice Porcupine jaisa dedicated engine behtar hai.
* Background me se apps kholna (Android 10+ restriction) kabhi-kabhi block hota hai; app screen par ho to hamesha chalta hai.
* Gemini Live session ~ lambe time ke liye sliding-window compression use karta hai; 5 minute silence par auto stop hota hai (battery).
* Gemini 3.x Live models me kuch flags (affective dialog / thinking) alag hain; isliye app emotion ko system prompt se control karta hai.

## Troubleshooting
* "API key galat": key check karo, Generative Language API enabled honi chahiye.
* Online fail hone par app khud offline mode me chala jaata hai (toast me reason dikhta hai).
* Awaaz beech me kat rahi ho to speaker volume badhao (call stream use hoti hai echo-cancel ke liye).
