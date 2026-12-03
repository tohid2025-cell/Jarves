package com.example.voice

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.example.model.AppLanguage
import com.example.model.JarvisVoice
import java.util.Locale
import java.util.UUID

class VoiceController(
    private val context: Context,
    private val onPartialResult: (String) -> Unit,
    private val onFinalResult: (String) -> Unit,
    private val onRmsChanged: (Float) -> Unit,
    private val onRecognitionError: (String) -> Unit,
    private val onSpeakingStateChanged: (Boolean) -> Unit
) {

    private var speechRecognizer: SpeechRecognizer? = null
    private var textToSpeech: TextToSpeech? = null
    @Volatile
    private var ttsReady = false
    private val pendingSpeakQueue = ArrayDeque<Triple<String, AppLanguage, JarvisVoice>>()

    init {
        initTts()
    }

    private fun initTts() {
        textToSpeech = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ttsReady = true
                textToSpeech?.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                textToSpeech?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        onSpeakingStateChanged(true)
                    }

                    override fun onDone(utteranceId: String?) {
                        onSpeakingStateChanged(false)
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        onSpeakingStateChanged(false)
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        onSpeakingStateChanged(false)
                    }
                })
                while (pendingSpeakQueue.isNotEmpty()) {
                    val (txt, lang, voice) = pendingSpeakQueue.removeFirst()
                    speak(txt, lang, voice, flushExisting = false)
                }
            }
        }
    }

    fun isSpeechRecognitionAvailable(): Boolean {
        return SpeechRecognizer.isRecognitionAvailable(context)
    }

    fun startListening(language: AppLanguage) {
        stopSpeaking()
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            onRecognitionError("Speech recognition service is not available on this device.")
            return
        }

        destroyRecognizer()
        val recognizer = SpeechRecognizer.createSpeechRecognizer(context.applicationContext)
        speechRecognizer = recognizer

        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {
                val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                onRmsChanged(normalized)
            }

            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {
                onRmsChanged(0f)
            }

            override fun onError(error: Int) {
                onRmsChanged(0f)
                val msg = when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH -> "No speech detected. Please try again."
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Listening timed out. Tap mic to speak."
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required."
                    SpeechRecognizer.ERROR_NETWORK,
                    SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Speech recognition needs network connectivity."
                    else -> "Voice capture stopped (code $error)."
                }
                onRecognitionError(msg)
            }

            override fun onResults(results: Bundle?) {
                onRmsChanged(0f)
                val list = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val transcript = list?.firstOrNull()?.trim().orEmpty()
                if (transcript.isNotEmpty()) {
                    onFinalResult(transcript)
                } else {
                    onRecognitionError("No speech recognized.")
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val list = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val partial = list?.firstOrNull()?.trim().orEmpty()
                if (partial.isNotEmpty()) {
                    onPartialResult(partial)
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, language.speechLocaleTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, language.speechLocaleTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            // Snappier endpointing so recognition completes immediately after speech stops
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 500L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 350L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 350L)
        }
        recognizer.startListening(intent)
    }

    fun stopListening() {
        try {
            speechRecognizer?.stopListening()
        } catch (_: Exception) {
        }
    }

    fun speak(
        text: String,
        language: AppLanguage,
        voice: JarvisVoice = JarvisVoice.PUCK,
        flushExisting: Boolean = true
    ) {
        val cleaned = text.replace("*", "").replace("#", "").trim()
        if (cleaned.isEmpty()) return

        if (!ttsReady) {
            if (flushExisting) pendingSpeakQueue.clear()
            pendingSpeakQueue.addLast(Triple(cleaned, language, voice))
            return
        }

        try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            if (am != null) {
                if (am.mode != AudioManager.MODE_NORMAL) {
                    am.mode = AudioManager.MODE_NORMAL
                }
                @Suppress("DEPRECATION")
                am.requestAudioFocus(
                    null,
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
                )
            }
        } catch (_: Exception) {
        }

        val targetLocale = when (language) {
            AppLanguage.ENGLISH -> Locale.US
            AppLanguage.BENGALI -> Locale.Builder().setLanguage("bn").setRegion("BD").build()
        }
        val langResult = textToSpeech?.setLanguage(targetLocale)
        if (language == AppLanguage.BENGALI &&
            (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED)
        ) {
            textToSpeech?.setLanguage(Locale.Builder().setLanguage("bn").setRegion("IN").build())
        }

        textToSpeech?.let { tts ->
            tts.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            applyMatchingTtsVoice(tts, language, voice)
            tts.setPitch(voice.ttsPitch)
            tts.setSpeechRate(voice.ttsRate)
        }

        val utteranceId = UUID.randomUUID().toString()
        val queueMode = if (flushExisting) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
        val result = textToSpeech?.speak(cleaned, queueMode, null, utteranceId)
        if (result == TextToSpeech.ERROR) {
            onSpeakingStateChanged(false)
        }
    }

    private fun applyMatchingTtsVoice(
        tts: TextToSpeech,
        language: AppLanguage,
        desired: JarvisVoice
    ) {
        try {
            val voices = tts.voices ?: return
            val langPrefix = if (language == AppLanguage.BENGALI) "bn" else "en"
            val installedCandidates = voices.filter { v ->
                v.locale.language.equals(langPrefix, ignoreCase = true) &&
                    !v.isNetworkConnectionRequired &&
                    !(v.features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) == true)
            }.ifEmpty {
                voices.filter { v ->
                    v.locale.language.equals(langPrefix, ignoreCase = true) &&
                        !(v.features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) == true)
                }
            }
            if (installedCandidates.isEmpty()) return

            val matched = installedCandidates.firstOrNull { candidate ->
                val lower = candidate.name.lowercase()
                if (desired.isFemale) {
                    "female" in lower || "-f-" in lower || "sfg" in lower || "sfb" in lower
                } else {
                    "male" in lower || "-m-" in lower || "iom" in lower || "iol" in lower
                }
            } ?: installedCandidates.firstOrNull()

            if (matched != null) {
                tts.voice = matched
            }
        } catch (_: Exception) {
        }
    }

    fun stopSpeaking() {
        pendingSpeakQueue.clear()
        try {
            textToSpeech?.stop()
        } catch (_: Exception) {
        }
        onSpeakingStateChanged(false)
    }

    private fun destroyRecognizer() {
        try {
            speechRecognizer?.destroy()
        } catch (_: Exception) {
        }
        speechRecognizer = null
    }

    fun release() {
        destroyRecognizer()
        pendingSpeakQueue.clear()
        try {
            textToSpeech?.stop()
            textToSpeech?.shutdown()
        } catch (_: Exception) {
        }
        textToSpeech = null
    }
}
