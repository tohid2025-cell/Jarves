# Jarvis (Android Voice Assistant)

Jarvis is a bilingual (**English** and **Bangla**) Android voice assistant built with Kotlin and Jetpack Compose, featuring an animated cyan orb interface, on-device voiceprint locking, hands-free wake word detection, voice-controlled phone actions, and in-app updates.

Read this in Bangla: [README.bn.md](README.bn.md)

## Bilingual Support (English & বাংলা)

- All visible UI text, buttons, screens, messages, errors, settings, and notices live in Android string resources:
  - English: `app/src/main/res/values/strings.xml`
  - Bangla: `app/src/main/res/values-bn/strings.xml`
- Switch languages anytime using the **`EN | বাং`** toggle on the **Home** screen or inside **Settings**.
- Voice recognition works in both **English** and **Bangla**.

## Current Features

- Wake word `"hey Jarvis"` / `"জার্ভিস"` and `"bye Jarvis"` / `"বাই জার্ভিস"`
- Hands-free listening that starts when the app opens
- Only My Voice mode: voiceprint lock, the app replies only to your voice
- Voice enrollment with the voice model, saved permanently
- Hidden chat, kept only as cache for the AI; Clear Cache keeps notes, voiceprint, and models
- Things you ask it to remember stay after Clear Cache
- Voice control, each needing a voiceprint match: calls, timer, alarm, calendar, navigation, phone lock, opening any app
- Phone Control settings with a toggle for each feature
- Cyan orb theme and orb animation that reacts to voice
- In-app update check

## Coming Later (Planned Features)

- Offline use
- Own memory service on the phone, with encryption
- An emotional character that lives in the app, similar to the Stonic AI idea
- In-app download of large voice models from a URL

## In-App Updates

Jarvis checks `config/version.json` on GitHub (`tohid2025-cell/Jarves`) first and falls back to `app/build.gradle.kts` if needed. It compares `versionCode`, displays the new version number with its **changelog in both English and Bangla**, and links to download `apk/Jarvis.apk`.

## Security Notes

- API keys and optional GitHub tokens entered in Settings are encrypted on-device via `AndroidKeyStore` (AES-GCM).
- Signing keys and local secret files (`*.jks`, `*.keystore`, `*.keystore.base64`, `keystore.properties`, `local.properties`, `.env`, `debug.keystore`) are excluded in `.gitignore`.
- Current repository version: **v2.20** (`versionCode = 31`).
