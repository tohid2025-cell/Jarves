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
- Frosted glass UI cards, bottom navigation, Settings sections, Guide cards, and orb area
- Personal memory lists (Likes/Dislikes, Knowledge, Learn Mode) with search, edit, delete confirmation, and recall
- Instant barge-in while Jarvis speaks: speaking cancels the ongoing reply and immediately starts listening, with `AcousticEchoCanceler` + `NoiseSuppressor` and voice-check temporarily paused during speech (resumed automatically afterwards)
- Phone-mic-only voice enrollment (8–10 sentences, earphone check, score range preview) and dedicated Stop (`থামো`) button
- Draggable holographic floating overlay orb over other apps (`SYSTEM_ALERT_WINDOW`): tap to open Jarvis or toggle the mic, live size slider (36–112 dp), audio-reactive pulse, cyan glow normally and red when voice does not match
- In-app update check (see [CHANGELOG.md](CHANGELOG.md) / [CHANGELOG.bn.md](CHANGELOG.bn.md))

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
- Current repository version: **v2.23** (`versionCode = 34`).
