# Vyom Android Assistant

Vyom is a voice-first Android assistant with a persistent conversation thread, OpenRouter web-search answers, accessibility-based screen actions, and an animated floating orb.

## Configure OpenRouter

Install the APK, tap the gear icon, paste your OpenRouter API key, and choose **Save key**. The default model is `openrouter/auto`; OpenRouter's web plugin is used for current factual questions. The key is encrypted with Android Keystore and stored on the device; it is not included in the APK or sent to this repository. Use the same gear menu to replace or remove it.

## Build and install

GitHub Actions builds a keyless debug APK on push or manual dispatch. Configure the key inside the installed app. The APK is debug-signed.

## First-time Android setup

1. Open Vyom and enable **Accessibility** for screen controls and the floating orb.
2. Tap **Start wake word** and grant microphone/notification permissions. Keep the foreground notification visible while listening.
3. Optionally choose **Set Vyom as default assistant** and accept Android's system confirmation. Android 10+ supports the assistant role; available invocation gestures depend on the device. Grant microphone permission before invoking Vyom from the system assistant gesture.

## Memory and web answers

Vyom stores conversation messages in the app's private SQLite database and sends the most recent 24 messages as context, so follow-up questions can refer to earlier turns. Use **Forget saved conversation** to erase that history. The local history remains on the device; uninstalling the app also clears it. Factual questions use OpenRouter's web plugin, answer in the background without opening another app, and show available citations in the app. Internet access and an OpenRouter model that supports web search are required.

## Limits and privacy

- OpenRouter model availability, web-search support, and pricing depend on your selected automatic route/account. Android controls the connection; this app does not open a browser for an answer.
- Wake-word listening uses Android's speech recognizer, not dedicated always-on wake-word hardware. Android, microphone availability, and battery restrictions can pause it.
- The floating orb needs both wake-word listening and the enabled Accessibility service.
- Android requires user confirmation to change Wi-Fi/Bluetooth radios. WhatsApp prepares a message but the user chooses the recipient and confirms sending.
- Screen text is read only when Vyom is asked to perform a screen action; no screenshot is captured. Voice commands and recent conversation context are sent to OpenRouter to answer the request.
