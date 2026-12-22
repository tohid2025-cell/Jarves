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
- Draggable holographic floating overlay orb (`SYSTEM_ALERT_WINDOW`) shown **only while Jarvis is open and unmuted**, hidden immediately in the background, when muted, or when closed, with a persisted master toggle in Settings
- Compact Home screen layout with fixed bottom navigation bar safe-area insets, Memory status card removed from Home, short active model chip, slim Live/Hands-free toggles, and grouped frosted-glass **`Menu`** bottom sheet (Camera, Screen, Photo, Keyboard, Settings)
- **Maya** companion persona (`Jarvis | Maya` switch) sharing the exact same memory, with an animated customizable portrait, **Google TTS default** (speed & pitch sliders) + optional encrypted **ElevenLabs** voice with safe fallback, default **Warm & caring** mood preset, and strict healthy boundaries (no insults, control, guilt-trips, or dependency phrases)
- Persistent atomic **`memory.json`** file in app private storage (`filesDir/memory.json`) that survives Clear Cache and app updates, with **Export Memory** / **Import Memory**, delete confirmation, and **`"Should I remember this?"`** confirmation before saving preferences or recurring requests
- In-app update check (see [CHANGELOG.md](CHANGELOG.md) / [CHANGELOG.bn.md](CHANGELOG.bn.md))

## Coming Later (Planned Features)

- Offline use
- Cloud-synced encrypted personal vault
- In-app download of large voice models from a URL

## In-App Updates

Jarvis checks `config/version.json` on GitHub (`tohid2025-cell/Jarves`) first and falls back to `app/build.gradle.kts` if needed. It compares `versionCode`, displays the new version number with its **changelog in both English and Bangla**, and links to download `apk/Jarvis.apk`.

## Security Notes

- API keys and optional GitHub / ElevenLabs tokens entered in Settings are encrypted on-device via `AndroidKeyStore` (AES-GCM).
- Signing keys and local secret files (`*.jks`, `*.keystore`, `*.keystore.base64`, `keystore.properties`, `local.properties`, `.env`, `debug.keystore`) are excluded in `.gitignore`.
- Current repository version: **v2.24** (`versionCode = 35`).
