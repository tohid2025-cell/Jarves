# Changelog

All notable changes to **Jarvis** are documented here.
Bangla changelog: [CHANGELOG.bn.md](CHANGELOG.bn.md)

## v2.27 (versionCode 38)
- **Maya Style Audio Samples (`Listen` / `শোনো`)**: Added a **`Listen`** button next to every preset inside the Maya Style picker (48dp touch target) playing a Bangla sample intro (`"আমি মায়া, তোমার সাথে কথা বলতে প্রস্তুত — এটা <স্টাইল> স্টাইল।"`) tuned to each preset's distinct rate and pitch (with ElevenLabs support when configured).
- **Multi-Mood Blending**: Enabled toggling any combination of Maya's 5 moods ON/OFF together in Settings (persisted in DataStore, guaranteeing at least 1 active mood) and blending all active moods into every system prompt. Updated **Warm & Affectionate** per user alignment to allow brief playful mock-pout/teasing that melts within a single sentence, while strictly excluding surveillance, lasting anger, guilt-trips, isolation, and `"আমাকে ছাড়া চলবে না"` dependency phrases.
- **Silent Automatic Memory Saving & Privacy Blocklist**: Replaced the interruption popup for likes, dislikes, recurring requests, and important personal facts with silent background auto-saving into `filesDir/memory.json` (no toast, banner, or speech). Strictly blocks health/medical terms, passwords/PIN/OTP/secrets, bank/card info, NID/passport/gov IDs, and long numeric sequences. Explicit `"remember this"` / `"এটা মনে রাখো"` continues working anytime.
- **Consolidated Atomic `memory.json` & Voiceprint Durability**: Added one-time startup migration folding any legacy separate memory files (`notes.json`, `jarvis_notes.json`, `personal_memory.json`, etc.) into the single `filesDir/memory.json` file. Upgraded `VoiceprintStore` to durable `FileOutputStream` + `fd.sync()` + atomic rename (without deleting the existing file first).
- **Google TTS Error `-1` Fix & Recovery Dialog**: Added error classification (`MISSING_ENGINE`, `MISSING_LANGUAGE`, `SYNTHESIS_ERROR`), automatic safe-voice retry, and automatic fallback to other installed TTS engines before showing a bilingual recovery dialog with **Open TTS Settings** and **Use ElevenLabs** buttons.
- **ANR Fix — Non-Blocking Mic Teardown & Stale Owner Recovery**: Moved `VoiceEnrollmentScreen` `onDispose` mic release onto a dedicated single-thread background executor (`EnrollmentRecorder.releaseAsync()`) so closing enrollment never blocks the main thread. Upgraded `MicOwnershipManager.release()` to bounded `tryLock(250ms)` (marks owner `stale` and logs lock-holder thread name + stack trace on contention without waiting). On the next `acquireExclusive(...)` (strictly on `Dispatchers.IO`/background), any stale owner's `AudioRecord` and recording thread are force-closed first before granting ownership. Bounded all recording-thread joins to `500ms` (interrupt + log + proceed on timeout), added `clearStaleOnStartup()` in `JarvisApplication`, restored `ActiveFeatureTracker` breadcrumb synchronously to `"Settings"`/previous screen on exit or cancel, added friendly bilingual mic-busy feedback (`"Microphone is busy right now, please try again shortly."`), and deduplicated ANRs by `(activeFeature, topFrame)` with `repeatCount` and `lastOccurrenceMillis`.
- **Automated Tests**: Added unit and Robolectric tests for multi-mood blending, style preview tuning, sensitive-data blocklist, TTS error classification, legacy memory migration, `VoiceprintStore` atomic round-trip, non-blocking mic release & stale-owner force-release (strict single open `AudioRecord`), 500ms thread-join timeout, startup cleanup, breadcrumb restore, ANR dedupe, and v2.27 EN/BN strings.

## v2.26 (versionCode 37)
- **Single-Button Maya Style Picker**: Replaced separate Maya Mood and Voice preset selectors with one **`Maya Style`** button opening a 5-preset list where Mood and Gemini Live Voice are paired and saved together atomically: **Warm & Caring + Aoede** (default), **Warm & Affectionate + Aoede**, **Playful & Cheerful + Zephyr**, **Calm & Thoughtful + Leda**, and **Supportive & Honest + Kore**. Retains the clear `Aoede` (Gemini Live) vs. device Google TTS female voice note.
- **New Maya Mood — Warm & Affectionate (`উষ্ণ ও স্নেহশীল`)**: Sweet, tender daily check-ins (`"খেয়েছো?"`, `"ঘুমিয়েছো?"`, `"আজকের দিনটা কেমন গেল?"`), praise, light chat/stories, and warm welcome-back without pouting if you were away. Strictly enforces healthy boundaries: never possessive, jealous, dependent (`"আমাকে ছাড়া চলবে না"`), monitoring (`"কার সাথে ছিলে?"`, `"কোথায় গিয়েছিলে?"`), isolating, or insulting; gently clarifies she cannot replace real-life relationships and encourages spending time with friends and family.
- **Crash & ANR Diagnostics Screen**: Added `JarvisApplication` startup monitor with uncaught exception handler, background main-thread ANR watchdog, active-feature breadcrumbs, Android OS exit history (`ApplicationExitInfo` on API 30+), atomic capped log store (`filesDir/diagnostics_log.json`, max 20), and a dedicated **Diagnostics** page opened from Settings with **`Copy`** and **`Clear Logs`** (confirmed) buttons.
- **Main-Thread Heavy Work Offload**: Moved custom Maya portrait `BitmapFactory.decodeFile(...)` off the main thread onto `Dispatchers.IO` with safe `inSampleSize` downsampling (max 512px) and guarded wake-word fallback transcription so it never blocks the main Looper.
- **Battery & Background (MIUI) Settings Card**: Added a dedicated card in Settings with bilingual steps for Xiaomi / Redmi / POCO (Autostart ON, Battery Saver **"No restrictions"**, optional Recents lock) and direct safe-fallback shortcut buttons (**Open Autostart**, **Open Battery Saver**, **App Info**).
- **Automated Tests**: Added unit and Robolectric tests for all 5 Maya Style presets & legacy migration, Warm & Affectionate prompt boundaries, Crash/ANR JSON codec/capping/report formatting, MIUI device detection, v2.26 EN/BN strings, and version `37` / `"2.26"`.

## v2.25 (versionCode 36)
- **Crowd Mode (`ভিড় মোড`)**: Added a manual DataStore-persisted **Crowd Mode** toggle in Settings. When **ON**, voiceprint checking pauses while Jarvis or Maya speaks and higher noise/RMS thresholds ignore light ambient sound so only clear user speech interrupts; a compact **`Crowd` / `ভিড়`** badge appears in the Home top bar. When **OFF**, on-device voiceprint verification runs during speaking barge-in whenever voice lock is enrolled and active.
- **Separate Persona Voice Save & Load**: Jarvis (`selected_voice`, default `Puck`) and Maya (`maya_voice`, default female `Aoede`) now save and load independently without ever mixing. Switching to Jarvis loads Jarvis's voice; switching to Maya loads Maya's voice.
- **Aoede vs. Google TTS Clarification**: Clearly noted in Settings and docs that **`Aoede`** is a **Gemini Live** voice preset, while on-device **Google TTS** selects the best installed **female voice** for the active language (using Maya's pitch/rate tuning as fallback if only one voice exists). Optional ElevenLabs voice remains supported.
- **Voice-Triggered Persona Switching**: Say `"call Maya"` / `"মায়াকে ডাকো"` to hand off to Maya, or `"give me Jarvis"` / `"জার্ভিসকে দাও"` to return to Jarvis, automatically loading the target persona's saved voice.
- **Share Memory Switch**: Added a persisted **Share Memory / মেমোরি শেয়ার** toggle in Settings (default **ON**). ON shares all memory across both personas; OFF scopes new notes, personal lists, and recurring requests per persona (`ownerPersona` in Room v3 & `memory.json`), safely defaulting legacy items to `"shared"`.
- **Maya Faceless-Friendly Character Visual**: Replaced Maya's portrait with a gently floating, breathing character artwork that does not require a face (still customizable via Photo Picker + Reset).
- **Automated Tests**: Added unit and Robolectric tests covering Crowd Mode ON/OFF barge-in policy, separate persona voice storage/resolution, bilingual voice handoff matching, Share Memory ON/OFF scoping, `memory.json` backwards compatibility, and v2.25 EN/BN strings.

## v2.24 (versionCode 35)
- **Bottom Navigation Insets & Compact Home**: Fixed bottom navigation bar safe-area insets so labels (`Talk / Memory / Guide / Settings` & `কথা / মেমোরি / গাইড / সেটিংস`) never clip behind system bars. Removed the Home Memory status card, tightened spacing, replaced `"50 Models"` chip with the short active model name, compacted Live/Hands-free toggles and Voice Recognition status (keeping the full red mismatch box when rejected).
- **Grouped `Menu` Bottom Sheet**: Moved Camera, Screen, Photo, Keyboard, and Settings into a single frosted-glass **`Menu / মেনু`** button opening a swipeable glass bottom sheet.
- **Foreground-Only Floating Orb**: Orb now displays **only** when Jarvis is actively open and unmuted, hiding immediately when backgrounded, muted, or closed, with a persisted master toggle in Settings.
- **Maya Companion Persona**: Switch between **Jarvis | Maya** sharing the exact same memory. Features an animated customizable portrait (Photo Picker + Reset), **Google TTS default** (speed & pitch sliders) with optional encrypted **ElevenLabs** voice and automatic fallback, default **Warm & caring** mood preset, and strict healthy boundaries (no insults, control, guilt-trips, or dependency phrases).
- **Persistent `memory.json` File**: Atomically saved in private app storage (`filesDir/memory.json`), survives Clear Cache and app updates, adds **Export Memory** / **Import Memory**, delete confirmation, and **`"Should I remember this?"`** confirmation before saving preferences or recurring requests.

## v2.23 (versionCode 34)
- **Instant Barge-In & Reply Cancellation**: When you speak while Jarvis is speaking, Jarvis stops immediately, cancels the ongoing reply/streaming response, and begins listening right away.
- **Echo Separation & Paused Voice-Check While Speaking**: Keeps `AcousticEchoCanceler` and `NoiseSuppressor` active with a ~250 ms echo guard and echo-safe RMS/VAD threshold so Jarvis does not interrupt itself. Voice-check is temporarily paused while Jarvis speaks and automatically resumes after Jarvis finishes speaking.
- **Floating Holographic Overlay Orb**: New movie-Jarvis-style glowing circular orb floating over other apps (`SYSTEM_ALERT_WINDOW`), draggable anywhere on screen with persisted position. Tap opens Jarvis (when backgrounded) or toggles the mic/listening (when foregrounded).
- **Orb Size Slider**: Live frosted-glass slider in Settings (`36–112 dp`, default `60 dp`) with saved preference.
- **Audio-Reactive Scaling & Voice Feedback Colors**: The floating orb scales and pulses smoothly with voice/audio amplitude. Normal glow is **Cyan Blue** (`#00E5FF` / `#38BDF8`), turns **Red** (`#FF4D6D`) when voice does not match, and smoothly returns to **Cyan Blue** when matched.
- **Bilingual Updates**: All new UI labels, overlay permission dialogs, legends, README, and changelog entries added in English and Bangla.

## v2.22 (versionCode 33)
- Added personal memory lists (Likes/Dislikes, Knowledge, Learn Mode) with search, edit, delete confirmation, and recall.
- Added phone-microphone-only voice enrollment (8–10 sentences, earphone check, score range preview).
- Added barge-in toggle and dedicated Stop (`থামো`) button.

## v2.21 (versionCode 32)
- Fixed header version badge wrap and gave model name its own line.
- Applied frosted-glass styling across cards, bottom navigation, Settings, Guide, and orb area.
- Increased middle on/off switch row height for easier tapping.

## v2.20 (versionCode 31)
- Added full bilingual English / Bangla string resources and `EN | বাং` language switcher.
