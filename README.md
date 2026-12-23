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
- Instant barge-in while Jarvis or Maya speaks, with **`AcousticEchoCanceler` + `NoiseSuppressor`** and a manual **Crowd Mode (`ভিড় মোড`)** toggle in Settings (persisted in DataStore):
  - **Crowd Mode ON**: Voiceprint check pauses during playback and uses higher noise/RMS thresholds so light ambient sound does not trigger false interruptions; shows a compact **`Crowd` / `ভিড়`** badge in the Home top bar.
  - **Crowd Mode OFF**: When voiceprint lock is enrolled and active, on-device voiceprint verification runs during speaking barge-in so unmatched voices cannot interrupt.
- Phone-mic-only voice enrollment (8–10 sentences, earphone check, score range preview) and dedicated Stop (`থামো`) button
- Draggable holographic floating overlay orb (`SYSTEM_ALERT_WINDOW`) shown **only while Jarvis is open and unmuted**, hidden immediately in the background, when muted, or when closed, with a persisted master toggle in Settings
- Compact Home screen layout with fixed bottom navigation bar safe-area insets, Memory status card removed from Home, short active model chip, slim Live/Hands-free toggles, and grouped frosted-glass **`Menu`** bottom sheet (Camera, Screen, Photo, Keyboard, Settings)
- **Maya** companion persona (`Jarvis | Maya` switch) with voice-triggered switching (`"call Maya"` / `"মায়াকে ডাকো"` and `"give me Jarvis"` / `"জার্ভিসকে দাও"`), gently moving **faceless-friendly character visual** (async downsampled decoding + Photo Picker + Reset), and strict healthy boundaries (no insults, control, guilt-trips, jealousy, possessiveness, monitoring, isolation, dependency phrases, or claiming to replace real-life relationships)
- **Single-Button Maya Style Picker (5 Paired Presets)**: Mood and Gemini Live voice are now selected together via one button in Settings — **Warm & Caring** (`Aoede`, default), **Warm & Affectionate** (`Aoede`, sweet daily check-ins without pouting/possessiveness and encouraging real-life relationships), **Playful & Cheerful** (`Zephyr`), **Calm & Thoughtful** (`Leda`), and **Supportive & Honest** (`Kore`). No separate mood/voice pickers.
- **Independent Jarvis & Maya Voices**: Saved separately in DataStore (`Puck` default for Jarvis; paired female preset for Maya) and loaded automatically on persona switch without mixing. **Engine note**: `Aoede` / `Zephyr` / `Leda` / `Kore` are **Gemini Live** voice presets, while on-device **Google TTS** automatically picks the best installed **female voice** for the active language (falling back to Maya's pitch/rate tuning if only one voice exists). Optional encrypted **ElevenLabs** voice with safe fallback is also supported.
- **Crash & ANR Diagnostics Page (`Settings → Diagnostics`)**: Automatic uncaught crash recorder, lightweight main-thread ANR watchdog, active-feature breadcrumbs, and Android OS exit history (`ApplicationExitInfo` on API 30+), saved atomically to private storage (`filesDir/diagnostics_log.json`, capped at 20 events) with **`Copy`** and **`Clear Logs`** actions
- **Battery & Background (MIUI) Settings Card**: Step-by-step instructions for Xiaomi / Redmi / POCO (Autostart + Battery Saver **No restrictions** + Recents lock) with direct safe-fallback shortcut buttons
- **Share Memory (`মেমোরি শেয়ার`)** toggle in Settings (persisted in DataStore, default **ON**): ON shares all notes, personal lists, recurring requests, and `memory.json` across both personas; OFF keeps new items separate per persona while safely preserving existing shared items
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
- Current repository version: **v2.26** (`versionCode = 37`).
