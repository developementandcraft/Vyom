# Vyom Android Assistant

Vyom is a voice-first Android assistant with a persistent conversation thread, Google Search-grounded answers, accessibility-based screen actions, and an animated floating orb.

## Configure the Gemini key

1. Copy `.env.example` to `.env` in the project root.
2. Put your key in `.env` as `GEMINI_API_KEY=your_key`.
3. Build the app with `gradle assembleDebug`. The key and default model are build-time settings; there is no API-key/model field in the app.

`.env` is ignored by Git and must never be committed. A key embedded in an APK can be extracted; use a personal/private APK only. To have GitHub Actions inject a key, add a repository Actions secret named `GEMINI_API_KEY`. Do not put a real key in source, README, or a public release.

## Build and install

GitHub Actions builds a debug APK on push or manual dispatch. Download the `Vyom-APK` artifact from the successful **Build Vyom APK** run. For a build with your local `.env` key, build locally instead. The APK is debug-signed.

## First-time Android setup

1. Open Vyom and enable **Accessibility** for screen controls and the floating orb.
2. Tap **Start wake word** and grant microphone/notification permissions. Keep the foreground notification visible while listening.
3. Optionally choose **Set Vyom as default assistant** and accept Android's system confirmation. Android 10+ supports the assistant role; available invocation gestures depend on the device. Grant microphone permission before invoking Vyom from the system assistant gesture.

## Memory and web answers

Vyom stores conversation messages in the app's private SQLite database and sends the most recent 24 messages as context, so follow-up questions can refer to earlier turns. Use **Forget saved conversation** to erase that history. The local history remains on the device; uninstalling the app also clears it. Factual questions use Gemini's Google Search grounding, answer in the background without opening another app, and show available web sources in the app. Internet access is required.

## Limits and privacy

- Google Search grounding availability depends on the configured Gemini model/API account. Android controls the connection; this app does not open a browser for an answer.
- Wake-word listening uses Android's speech recognizer, not dedicated always-on wake-word hardware. Android, microphone availability, and battery restrictions can pause it.
- The floating orb needs both wake-word listening and the enabled Accessibility service.
- Android requires user confirmation to change Wi-Fi/Bluetooth radios. WhatsApp prepares a message but the user chooses the recipient and confirms sending.
- Screen text is read only when Vyom is asked to perform a screen action; no screenshot is captured. Voice commands and recent conversation context are sent to Gemini to answer the request.
