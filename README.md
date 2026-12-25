# Jarvis (Android Voice Assistant)

Jarvis is a bilingual (**English** and **Bangla**) Android voice assistant built with Kotlin and Jetpack Compose, featuring an animated cyan orb interface, on-device voiceprint locking, hands-free wake word detection, voice-controlled phone actions, and in-app updates.

Read this in Bangla: [README.bn.md](README.bn.md)

## Bilingual Support (English & বাংলা)

- All visible UI text, buttons, screens, messages, errors, settings, and notices live in Android string resources:
  - English: `app/src/main/res/values/strings.xml`
  - Bangla: `app/src/main/res/values-bn/strings.xml`
- Switch languages anytime using the **`EN | বাং`** toggle on the **Home** screen or inside **Settings**.
- Voice recognition works in both **English** and **Bangla**.

## Current Features (v2.34 — versionCode 45)

- Zero-injection **YouTube Playlist & MediaSession Music Control**: save YouTube playlist links (`youtube.com`, `m.youtube.com`, `music.youtube.com`, `youtu.be` with `list=` or `/playlist`) with a **`Playlist`** badge and open them in the corner webpage with **zero JS injection, zero DOM reading, and zero programmatic button clicks**. Voice commands (**`"থামাও"`** = Pause keeping page open, **`"আবার চালাও"`** = Resume, **`"পরেরটা দাও"`** = Next) run strictly via Android `MediaSession` or the local player (**`"বন্ধ করো"`** / `"stop music"` stops & closes completely). Missing `MediaSession` notifies in EN/BN and logs to Diagnostics; webpage search/auto-click stay permanently blocked; close/background/reload resets to **`"Tap Play again"`** and logs **`PAGE_CLOSED` / `APP_BACKGROUNDED` / `PAGE_RELOADED`** with host & title
- Voice Enrollment **Sentence Length** setting with 3 modes: **Large only (`3–10s`, default)**, **Short & Large (`> 2s`)** (mandatory Yes/No tick for `< 3s`), and **Short only (`1.5–2.5s`)** (mandatory Yes/No tick on every sentence) — includes an EN/BN low-data caution banner and never resets prior `X / 20` progress
- Maya **Locked 5 Permanent Safety Limits** (Possessiveness, Jealousy, Surveillance, Guilt-trips, Dependency — always ON and non-removable), **User-Controlled Custom Forbidden List** (`+ Add`, per-item ON/OFF switch, delete `×`, legacy migration), and a **Read-Only Boundary Guard Test Preview** in **Settings → Maya**
- Voice enrollment uncertain-voice confirmation tick card placed **above** the `X / 20` progress bar (`"Was this only you speaking?"`) when **Speaking Alone** detects an uncertain or possible other voice — Yes adds +1, No discards without advancing, asked at most once per sentence, and every tick logs as `INFO` in Diagnostics
- Upgraded Maya **Custom Mood (Custom Character)** with built-in **Deep Analysis** (`"Do you mean…?"`), **Loving Emotion**, respect for outside relationships, honest non-pressuring opinion, and a separate manual **Forbidden Behaviors** box whose entries are automatically excluded from custom descriptions and strictly blocked in responses
- Modular Settings Hub with 11 lightweight category cards, 180ms slide transitions, scroll restoration, and lazy loading
- Music section with zero-copy SAF folder picker, Notification Access controls (YouTube Music / Spotify), foreground-only corner audio-only mini webpage (5s/10s pause auto-resume, no downloads, no background playback, no ad skipping), Mute Mic During Ads toggle (default OFF), YouTube policy notice, Jarvis/Maya voice music control, and auto-pause while speaking
- Dynamic Capability Registry injected into every turn with explicit EN/BN disabled reasons (e.g., `"Calling permission is not granted."`)
- Mandatory 2-sentence (`>= 3s` each) initial voice enrollment starting the progress bar at `2 / 20`, matching Speaking Alone turns against the initial print, plus backup/restore on re-enrollment
- Strict Maya boundaries forbidding possessiveness, jealousy, surveillance, guilt-trips, and dependency in both Warm & Affectionate and Custom moods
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
- Phone-mic-only voice enrollment (8–10 sentences, earphone check, score range preview), prominent top start button with mandatory **`"Are you alone? Can only your voice be heard?"`** confirmation gate, natural speaking-voice cues, automatic block during active conversations, and dedicated Stop (`থামো`) button
- Draggable holographic floating overlay orb (`SYSTEM_ALERT_WINDOW`) shown **only while Jarvis is open and unmuted**, hidden immediately in the background, when muted, or when closed, with a persisted master toggle in Settings
- Compact Home screen layout with fixed bottom navigation bar safe-area insets, Memory status card removed from Home, short active model chip, slim Live/Hands-free toggles, and grouped frosted-glass **`Menu`** bottom sheet (Camera, Screen, Photo, Keyboard, Settings)
- **Maya** companion persona (`Jarvis | Maya` switch) with voice-triggered switching (`"call Maya"` / `"মায়াকে ডাকো"` and `"give me Jarvis"` / `"জার্ভিসকে দাও"`), gently moving **faceless-friendly character visual** (async downsampled decoding + Photo Picker + Reset), and strict healthy boundaries (no insults, control, guilt-trips, jealousy, possessiveness, monitoring, isolation, dependency phrases, or claiming to replace real-life relationships)
- **Single-Button Maya Style Picker with Bangla Audio Samples (`Listen` / `শোনো`)**: Mood and Gemini Live voice are selected together via one button in Settings — **Warm & Caring** (`Aoede`, default), **Warm & Affectionate** (`Aoede`), **Playful & Cheerful** (`Zephyr`), **Calm & Thoughtful** (`Leda`), and **Supportive & Honest** (`Kore`). Tap **`Listen`** next to any style to hear Maya introduce herself in Bangla with that style's tuned voice profile.
- **Multi-Mood Blending (`মেজাজ মেশানো`) with Toggle-All & Strict Boundaries**: Toggle any combination of Maya's 5 moods ON/OFF simultaneously or tap **`Enable All Moods`** (at least 1 always stays active), with context-aware conflict resolution between contrasting moods (e.g., Calm & Thoughtful vs. Playful & Cheerful). **Warm & Affectionate** strictly forbids possessiveness, jealousy, surveillance, mock-pout pressure, guilt-trips, or `"can't live without me"` — even when blended.
- **Independent Jarvis & Maya Voices & TTS Error `-1` Recovery**: Saved separately in DataStore (`Puck` default for Jarvis; paired female preset for Maya) and loaded automatically on persona switch without mixing. **Engine note**: `Aoede` / `Zephyr` / `Leda` / `Kore` are **Gemini Live** voice presets, while on-device **Google TTS** selects the best installed **female voice** for the active language (falling back to Maya's pitch/rate tuning if only one voice exists). If device TTS fails (`code -1`), Jarvis automatically retries safe default voices and alternate installed TTS engines, then offers a bilingual recovery dialog with **`Retry TTS`**, **Open TTS Settings**, and **Use ElevenLabs**.
- **Crash & ANR Diagnostics Page (`Settings → Diagnostics`)**: Automatic uncaught crash recorder, lightweight main-thread ANR watchdog (deduplicated by active feature + top frame with repeat count and last-seen time), active-feature breadcrumbs, and Android OS exit history (`ApplicationExitInfo` on API 30+), saved atomically to private storage (`filesDir/diagnostics_log.json`, capped at 20 events) with **`Copy`** and **`Clear Logs`** actions. Mic teardown runs off the main thread (`releaseAsync`), `acquireExclusive` runs strictly on `Dispatchers.IO`, recording-thread joins cap at `500ms` (interrupt + log on timeout), stale mic owners are force-closed before handing off the mic, and startup cleanup clears leftover owners.
- **Battery & Background (MIUI) Settings Card**: Step-by-step instructions for Xiaomi / Redmi / POCO (Autostart + Battery Saver **No restrictions** + Recents lock) with direct safe-fallback shortcut buttons
- **Share Memory (`মেমোরি শেয়ার`)** toggle in Settings (persisted in DataStore, default **ON**): ON shares all notes, personal lists, recurring requests, and `memory.json` across both personas; OFF keeps new items separate per persona while safely preserving existing shared items
- **Silent Auto-Save & Consolidated Atomic `memory.json`**: Important facts, likes/dislikes, and recurring requests save **silently** into one permanent `filesDir/memory.json` file (atomic `*.tmp` → `fsync` → rename; one-time legacy file migration) — no spoken/toast interruptions. Strictly **never auto-saves** health/medical info, passwords/PIN/OTP, bank/card info, or NID/passport numbers. Saying `"remember this"` / `"এটা মনে রাখো"` still saves explicitly anytime. Voiceprint (`filesDir/jarvis_voiceprint.json`) also uses `fsync` atomic writes.
- **v2.29 Voice Stability & Home Controls**: Escalating Live retries (**3 attempts: `10s → 15s → 20s`**) before smooth `VoiceController` fallback with clear active mode badge, buffer flush on every switch + steadier `4×` playback buffer with jitter pre-buffer + **Weak-Internet Clear Voice** toggle in Settings, **Incomplete Speech Resume** for both **Maya** and **Jarvis** (current session / **10-minute** TTL), persistent **Home-top 20-phrase (`10 + 10`) enrollment bar** with exact count and milestones at `10` & `20`, and **`Speaking Alone`** top toggle that learns voiceprint samples cleanly and asks `"Is it just you speaking?"` only when uncertain (with anti-nag cooldown).
- **v2.30 Auto-Enrollment Fix & Maya Custom Mood (Testing Only)**: Clean single-user sentences from **both Live and VoiceController** automatically advance the shared **`0 / 20` → `20 / 20`** enrollment bar whenever **`Speaking Alone`** is ON (even before any voiceprint exists), announcing milestones at **`10`** and **`20`**, showing exact EN/BN rejection reasons when audio does not count, and logging skips as `INFO` events inside **Settings → Diagnostics**. Added Maya's exclusive **`Custom`** mood (`"Only Custom mood active"`) with a multiline behavior description field that disables other moods while ON, restores previous moods when OFF, and strictly forbids dependency phrases (`"you can't live without me"` / `"আমাকে ছাড়া চলবে না"`).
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
- **Release Build (`apk/Jarvis.apk`)**: R8-minified and resource-shrunk release build signed with `debug.keystore` (strictly under **25 MB**) for seamless in-place updates without uninstalling. Expanded ProGuard keep rules cover ONNX Runtime, Room, DataStore Preferences, OkHttp/Okio, Compose, and voice/speech libraries. No `.onnx` model weights are bundled in the APK.
- **First-Launch Separate Model Download**: Opens immediately without blocking; auto-downloads the ~24 MB voice model on **Wi-Fi/Ethernet**, asks permission on **mobile data**, shows live progress/ETA + **Retry**, verifies **SHA-256**, and never crashes if missing.
- **Verified Voice Enrollment Progress Bar**: Tracks accepted user-verified phrases (`0/10` → `10/10`, `0%–100%`) using **Balanced** session voice consistency — background noise and different voices never advance the bar.
- Current repository version: **v2.28** (`versionCode = 39`).
