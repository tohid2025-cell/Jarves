package com.example.jarvis.offline

import android.content.Context
import android.os.Build
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import com.example.diagnostics.JarvisTerminalLog
import com.example.diagnostics.TerminalCategory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

data class PhoneEngineCheckResult(
    val sttAvailable: Boolean = false,
    val sttBengaliPackReady: Boolean = false,
    val sttStatusNoteEn: String = "",
    val sttStatusNoteBn: String = "",
    val ttsAvailable: Boolean = false,
    val ttsBengaliPackReady: Boolean = false,
    val ttsStatusNoteEn: String = "",
    val ttsStatusNoteBn: String = "",
    val runtimeLinked: Boolean = false,
    val checkedAtMillis: Long = 0L
) {
    val bothEnginesAvailable: Boolean
        get() = sttAvailable && ttsAvailable
}

/**
 * Checks Android built-in SpeechRecognizer (offline preference) and TextToSpeech engine,
 * plus Bengali (bn-BD) offline pack availability and MediaPipe LLM runtime linkage.
 *
 * Strictly read-only checks; logs ENGINE_STT_CHECK and ENGINE_TTS_CHECK.
 */
object PhoneBuiltInSpeechChecker {
    private val _state = MutableStateFlow(PhoneEngineCheckResult())
    val state: StateFlow<PhoneEngineCheckResult> = _state.asStateFlow()

    const val ANDROID_SETTINGS_PATH_EN =
        "Settings → System → Languages & input → On-device speech recognition / Text-to-speech output → Install voice data"
    const val ANDROID_SETTINGS_PATH_BN =
        "সেটিংস → সিস্টেম → ভাষা ও ইনপুট → অন-ডিভাইস স্পিচ রিকগনিশন / টেক্সট-টু-স্পিচ → ভয়েস ডেটা ইনস্টল করুন"

    fun isMediaPipeLlmRuntimeLinked(): Boolean {
        return try {
            Class.forName("com.google.mediapipe.tasks.genai.llminference.LlmInference")
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun checkAll(context: Context, onComplete: (PhoneEngineCheckResult) -> Unit = {}) {
        val appCtx = context.applicationContext
        val runtimeLinked = isMediaPipeLlmRuntimeLinked()

        // 1. Check Phone built-in STT (SpeechRecognizer + offline preference support)
        val sttAvailable = try {
            SpeechRecognizer.isRecognitionAvailable(appCtx)
        } catch (_: Throwable) {
            false
        }
        val onDeviceApiSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && try {
            SpeechRecognizer.isOnDeviceRecognitionAvailable(appCtx)
        } catch (_: Throwable) {
            false
        }
        val sttNoteEn = when {
            !sttAvailable -> "Phone speech recognizer unavailable"
            onDeviceApiSupported -> "Available (on-device preference supported)"
            else -> "Available (offline preference requested; install Bengali offline pack if missing)"
        }
        val sttNoteBn = when {
            !sttAvailable -> "ফোনের স্পিচ রিকগনাইজার পাওয়া যায়নি"
            onDeviceApiSupported -> "উপলব্ধ (অন-ডিভাইস মোড সমর্থিত)"
            else -> "উপলব্ধ (অফলাইন পছন্দ পাঠানো হবে; না থাকলে বাংলা প্যাক ইনস্টল করুন)"
        }

        JarvisTerminalLog.recordOk(
            category = TerminalCategory.LLM,
            stage = HuggingFaceOAuthConfig.STAGE_ENGINE_STT_CHECK,
            component = "PhoneBuiltInSpeech",
            message = "available=$sttAvailable onDeviceApi=$onDeviceApiSupported"
        )

        // 2. Check Phone built-in TTS (TextToSpeech + bn-BD availability)
        var ttsRef: TextToSpeech? = null
        try {
            ttsRef = TextToSpeech(appCtx) { status ->
                val ttsReady = status == TextToSpeech.SUCCESS
                val bnLocale = Locale.forLanguageTag("bn-BD")
                val bnLangCode = if (ttsReady) {
                    runCatching { ttsRef?.isLanguageAvailable(bnLocale) ?: TextToSpeech.LANG_NOT_SUPPORTED }
                        .getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
                } else {
                    TextToSpeech.LANG_NOT_SUPPORTED
                }
                val bnReady = bnLangCode == TextToSpeech.LANG_AVAILABLE ||
                    bnLangCode == TextToSpeech.LANG_COUNTRY_AVAILABLE ||
                    bnLangCode == TextToSpeech.LANG_COUNTRY_VAR_AVAILABLE

                val ttsNoteEn = when {
                    !ttsReady -> "Phone Text-to-Speech engine unavailable"
                    bnReady -> "Available (Bengali bn-BD voice ready)"
                    else -> "Available, but Bengali (bn-BD) offline voice pack is missing"
                }
                val ttsNoteBn = when {
                    !ttsReady -> "ফোনের টেক্সট-টু-স্পিচ ইঞ্জিন পাওয়া যায়নি"
                    bnReady -> "উপলব্ধ (বাংলা bn-BD ভয়েস প্রস্তুত)"
                    else -> "উপলব্ধ, তবে বাংলা (bn-BD) অফলাইন ভয়েস প্যাক নেই"
                }

                JarvisTerminalLog.recordOk(
                    category = TerminalCategory.LLM,
                    stage = HuggingFaceOAuthConfig.STAGE_ENGINE_TTS_CHECK,
                    component = "PhoneBuiltInSpeech",
                    message = "available=$ttsReady bnPackReady=$bnReady code=$bnLangCode"
                )

                val result = PhoneEngineCheckResult(
                    sttAvailable = sttAvailable,
                    sttBengaliPackReady = onDeviceApiSupported && bnReady,
                    sttStatusNoteEn = sttNoteEn,
                    sttStatusNoteBn = sttNoteBn,
                    ttsAvailable = ttsReady,
                    ttsBengaliPackReady = bnReady,
                    ttsStatusNoteEn = ttsNoteEn,
                    ttsStatusNoteBn = ttsNoteBn,
                    runtimeLinked = runtimeLinked,
                    checkedAtMillis = System.currentTimeMillis()
                )
                _state.value = result
                runCatching { ttsRef?.shutdown() }
                onComplete(result)
            }
        } catch (t: Throwable) {
            JarvisTerminalLog.recordFailure(
                category = TerminalCategory.LLM,
                stage = HuggingFaceOAuthConfig.STAGE_ENGINE_TTS_CHECK,
                component = "PhoneBuiltInSpeech",
                message = "available=false error=${t.javaClass.simpleName}"
            )
            val fallback = PhoneEngineCheckResult(
                sttAvailable = sttAvailable,
                sttBengaliPackReady = false,
                sttStatusNoteEn = sttNoteEn,
                sttStatusNoteBn = sttNoteBn,
                ttsAvailable = false,
                ttsBengaliPackReady = false,
                ttsStatusNoteEn = "Phone Text-to-Speech unavailable (${t.javaClass.simpleName})",
                ttsStatusNoteBn = "ফোনের টেক্সট-টু-স্পিচ পাওয়া যায়নি",
                runtimeLinked = runtimeLinked,
                checkedAtMillis = System.currentTimeMillis()
            )
            _state.value = fallback
            onComplete(fallback)
        }
    }

    /**
     * Pure evaluator for the v2.50 Start rule:
     * Enabled ONLY when Gemma model is Ready AND both phone built-in engines are available.
     */
    fun canStartOfflineV250(
        isGemmaModelReady: Boolean,
        sttAvailable: Boolean,
        ttsAvailable: Boolean
    ): Boolean = isGemmaModelReady && sttAvailable && ttsAvailable

    /**
     * Returns the exact missing item key for OFFLINE_START_BLOCKED logging & UI banner.
     */
    fun firstBlockingItem(
        isGemmaModelReady: Boolean,
        sttAvailable: Boolean,
        ttsAvailable: Boolean
    ): String? = when {
        !isGemmaModelReady -> "LLM(Gemma)"
        !sttAvailable -> "STT(PhoneBuiltIn)"
        !ttsAvailable -> "TTS(PhoneBuiltIn)"
        else -> null
    }
}
