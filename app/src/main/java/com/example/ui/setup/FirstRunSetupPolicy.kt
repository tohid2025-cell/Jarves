package com.example.ui.setup

import com.example.diagnostics.JarvisTerminalLog
import com.example.diagnostics.TerminalCategory

/**
 * Pure Kotlin policy & privacy-safe terminal logging for the v2.63 First-Run Setup popup.
 *
 * Guarantees:
 * - API keys are NEVER logged — only status codes or "কী সেভ আছে" / "নেই" ("Key saved" / "None").
 * - Existing users with a saved key never see the setup popup.
 * - New installs without a key see the popup; choosing "Later" keeps voice blocked
 *   with the honest persistent notice "ভয়েস চালু করতে API কী দিন।"
 * - Claude and OpenAI are displayed as "Coming soon" and cannot be selected yet.
 */
object FirstRunSetupPolicy {
    const val STAGE_SETUP_SHOWN = "SETUP_SHOWN"
    const val STAGE_SETUP_AI_SELECTED = "SETUP_AI_SELECTED"
    const val STAGE_SETUP_KEY_CHECK = "SETUP_KEY_CHECK"
    const val STAGE_SETUP_COMPLETED = "SETUP_COMPLETED"

    enum class SetupAiChoice(val id: String, val selectable: Boolean) {
        GEMINI("gemini", true),
        CLAUDE("claude", false),
        OPENAI("openai", false)
    }

    data class SetupPrerequisiteState(
        val aiSelected: Boolean,
        val hasApiKey: Boolean,
        val micGranted: Boolean,
        val notificationGranted: Boolean,
        val batteryUnrestricted: Boolean
    ) {
        val mainComplete: Boolean get() = aiSelected && hasApiKey
    }

    fun shouldShowSetupPopup(
        hasSavedKey: Boolean,
        deferredThisSession: Boolean,
        forcedOpen: Boolean = false
    ): Boolean {
        if (forcedOpen) return true
        return !hasSavedKey && !deferredThisSession
    }

    fun canStartVoiceWithKey(hasSavedKey: Boolean): Boolean = hasSavedKey

    fun isPlausibleApiKey(rawKey: String): Boolean {
        val trimmed = rawKey.trim()
        return trimmed.length >= 10 && !trimmed.any { it.isWhitespace() }
    }

    fun keyStatusLabel(hasKey: Boolean, isBengali: Boolean): String = if (isBengali) {
        if (hasKey) "কী সেভ আছে" else "নেই"
    } else {
        if (hasKey) "Key saved" else "None"
    }

    fun logSetupShown(component: String) {
        JarvisTerminalLog.recordOk(
            category = TerminalCategory.UI,
            stage = STAGE_SETUP_SHOWN,
            component = component,
            message = "SETUP_SHOWN"
        )
    }

    fun logSetupAiSelected(choice: SetupAiChoice, component: String) {
        JarvisTerminalLog.recordOk(
            category = TerminalCategory.UI,
            stage = STAGE_SETUP_AI_SELECTED,
            component = component,
            message = "SETUP_AI_SELECTED provider=${choice.id}"
        )
    }

    /**
     * Logs ONLY success/failure and optional HTTP status code — NEVER the API key itself.
     */
    fun logSetupKeyCheck(success: Boolean, statusLabel: String, component: String) {
        val safeStatus = statusLabel.replace(Regex("AIza[0-9A-Za-z_\\-]{8,}"), "[redacted]").take(60)
        if (success) {
            JarvisTerminalLog.recordOk(
                category = TerminalCategory.LLM,
                stage = STAGE_SETUP_KEY_CHECK,
                component = component,
                message = "SETUP_KEY_CHECK result=success status=$safeStatus keyState=saved"
            )
        } else {
            JarvisTerminalLog.recordFailure(
                category = TerminalCategory.LLM,
                stage = STAGE_SETUP_KEY_CHECK,
                component = component,
                message = "SETUP_KEY_CHECK result=failed status=$safeStatus keyState=missing"
            )
        }
    }

    fun logSetupCompleted(choice: SetupAiChoice, component: String) {
        JarvisTerminalLog.recordOk(
            category = TerminalCategory.UI,
            stage = STAGE_SETUP_COMPLETED,
            component = component,
            message = "SETUP_COMPLETED provider=${choice.id} keyState=saved"
        )
    }

    fun logKeyPresenceOnly(hasKey: Boolean, isBengali: Boolean, component: String) {
        val label = keyStatusLabel(hasKey, isBengali)
        JarvisTerminalLog.recordOk(
            category = TerminalCategory.LLM,
            stage = "KEY_STATUS",
            component = component,
            message = "keyState=$label"
        )
    }
}
