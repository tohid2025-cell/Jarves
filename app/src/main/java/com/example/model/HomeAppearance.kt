package com.example.model

/**
 * User-selectable in-app header icon styles for Jarvis (v2.37).
 */
enum class AppIconChoice(val id: String) {
    CLASSIC("classic"),
    HOLOGRAM("hologram"),
    ORBIT("orbit"),
    MINIMAL("minimal");

    companion object {
        fun fromId(raw: String?): AppIconChoice =
            entries.firstOrNull { it.id.equals(raw, ignoreCase = true) } ?: CLASSIC
    }
}

/**
 * Sizing rules for the draggable, pinch-resizable Maya avatar floating bubble (v2.37).
 */
object MayaBubbleDefaults {
    const val MIN_SIZE_DP = 88f
    const val MAX_SIZE_DP = 240f
    const val SMALL_SIZE_DP = 112f
    const val DEFAULT_SIZE_DP = 152f
    const val LARGE_SIZE_DP = 204f

    fun sanitizeSizeDp(raw: Float): Float =
        if (raw.isFinite()) raw.coerceIn(MIN_SIZE_DP, MAX_SIZE_DP) else DEFAULT_SIZE_DP
}
