package com.example.voice

/**
 * Shared pure barge-in policy for **Crowd Mode** ("ভিড় মোড" / "Crowd Mode") v2.25.
 *
 * - **Crowd Mode ON**: Voiceprint check pauses while Jarvis or Maya speaks, and higher
 *   noise/RMS thresholds prevent light ambient noise from causing false interruptions.
 *   Only clear, closer user speech stops playback.
 * - **Crowd Mode OFF**: When voiceprint lock is enrolled and active, on-device voiceprint
 *   verification runs during speaking barge-in so unmatched voices cannot interrupt.
 */
data class CrowdModeBargeInConfig(
    val crowdModeEnabled: Boolean,
    val pauseVoiceCheckWhileSpeaking: Boolean,
    val onsetRms: Float,
    val continueRms: Float,
    val minActiveVadRms: Float,
    val echoGuardMs: Long,
    val minCheckBytes: Int,
    val checkWindowBytes: Int
)

object CrowdModeBargeInPolicy {
    // Normal (Crowd Mode OFF) thresholds
    const val NORMAL_ONSET_RMS = 0.042f
    const val NORMAL_CONTINUE_RMS = 0.022f
    const val NORMAL_MIN_ACTIVE_VAD_RMS = 0.048f
    const val NORMAL_ECHO_GUARD_MS = 250L
    const val NORMAL_MIN_CHECK_BYTES = 6_400 // ~200ms @ 16kHz PCM16
    const val NORMAL_CHECK_WINDOW_BYTES = 9_600 // ~300ms

    // Crowd Mode ON thresholds (ignores light ambient noise / distant chatter)
    const val CROWD_ONSET_RMS = 0.068f
    const val CROWD_CONTINUE_RMS = 0.032f
    const val CROWD_MIN_ACTIVE_VAD_RMS = 0.072f
    const val CROWD_ECHO_GUARD_MS = 300L
    const val CROWD_MIN_CHECK_BYTES = 8_000 // ~250ms @ 16kHz PCM16
    const val CROWD_CHECK_WINDOW_BYTES = 11_200 // ~350ms

    fun evaluate(
        crowdModeEnabled: Boolean,
        speakerLockActive: Boolean
    ): CrowdModeBargeInConfig {
        return if (crowdModeEnabled) {
            CrowdModeBargeInConfig(
                crowdModeEnabled = true,
                pauseVoiceCheckWhileSpeaking = true,
                onsetRms = CROWD_ONSET_RMS,
                continueRms = CROWD_CONTINUE_RMS,
                minActiveVadRms = CROWD_MIN_ACTIVE_VAD_RMS,
                echoGuardMs = CROWD_ECHO_GUARD_MS,
                minCheckBytes = CROWD_MIN_CHECK_BYTES,
                checkWindowBytes = CROWD_CHECK_WINDOW_BYTES
            )
        } else {
            CrowdModeBargeInConfig(
                crowdModeEnabled = false,
                pauseVoiceCheckWhileSpeaking = !speakerLockActive,
                onsetRms = NORMAL_ONSET_RMS,
                continueRms = NORMAL_CONTINUE_RMS,
                minActiveVadRms = NORMAL_MIN_ACTIVE_VAD_RMS,
                echoGuardMs = NORMAL_ECHO_GUARD_MS,
                minCheckBytes = NORMAL_MIN_CHECK_BYTES,
                checkWindowBytes = NORMAL_CHECK_WINDOW_BYTES
            )
        }
    }
}
