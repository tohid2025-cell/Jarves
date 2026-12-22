# Changelog

All notable changes to **Jarvis** are documented here.
Bangla changelog: [CHANGELOG.bn.md](CHANGELOG.bn.md)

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
