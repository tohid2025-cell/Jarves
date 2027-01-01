package com.example.jarvis.offline

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import com.example.diagnostics.JarvisTerminalLog
import com.example.diagnostics.TerminalCategory
import com.example.music.MusicVoiceCommand
import com.example.music.MusicVoiceCommandParser
import com.example.voice.MicOwnershipManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Fully isolated on-device voice controller (Mic -> STT -> Music/LLM -> TTS -> AudioTrack).
 *
 * Guarantees:
 * - Zero network calls.
 * - Never modifies Online LiveVoiceController or mic-lock implementation.
 * - Enforces single mic ownership via [MicOwnershipManager].
 * - Loads ASR/LLM/TTS lazily only when started, and unloads them in [stop] to free memory.
 * - Logs STT transcript length ONLY (never the spoken text).
 * - Wraps every step in `try/catch (Throwable)` and invokes [onKillSwitchFallbackToOnline]
 *   if startup fails so the app never crashes and Online mode remains unaffected.
 */
class OfflineVoiceController(
    private val context: Context,
    private val asrEngine: OfflineAsrEngine = SarvamEdgeAsrEngine(),
    private val llmEngine: OfflineLlmEngine = MediaPipeGemmaLlmEngine(context),
    private val ttsEngine: OfflineTtsEngine = SarvamEdgeTtsEngine(),
    private val audioPlayer: OfflineAudioTrackPlayer = OfflineAudioTrackPlayer()
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val fileStore = OfflineModelFileStore(context.applicationContext)
    private val running = AtomicBoolean(false)
    private var sessionJob: Job? = null

    @Volatile
    private var activeAudioRecord: AudioRecord? = null
    @Volatile
    private var silencedMode: Boolean = false

    fun setSilenced(silenced: Boolean) {
        silencedMode = silenced
        if (silenced) {
            audioPlayer.stop()
        }
    }

    fun isSilenced(): Boolean = silencedMode

    init {
        MicOwnershipManager.registerReleaser(MIC_OWNER_ID) {
            closeActiveRecord()
        }
    }

    fun isRunning(): Boolean = running.get()

    fun start(
        languageCode: String,
        systemPrompt: String,
        onSessionStarted: () -> Unit,
        onUserTranscript: (String) -> Unit,
        onAssistantReply: (String) -> Unit,
        onSpeakingChanged: (Boolean) -> Unit,
        onAmplitudeChanged: (Float) -> Unit,
        onMusicCommand: (MusicVoiceCommand) -> String?,
        onKillSwitchFallbackToOnline: (reasonMessage: String, missingComponent: OfflineComponentType?) -> Unit,
        onSessionEnded: () -> Unit
    ) {
        stop()
        running.set(true)

        sessionJob = scope.launch {
            var micAcquired = false
            try {
                // 1. Verify all 3 models exist in app-private storage before touching mic/memory
                val missing = fileStore.findFirstMissingComponent()
                if (missing != null) {
                    val localizedMsg = context.getString(missing.messageResId)
                    JarvisTerminalLog.recordFailure(
                        category = TerminalCategory.LLM,
                        stage = OfflineModelConfig.STAGE_OFFLINE_START_BLOCKED,
                        component = "OfflineVoiceController",
                        message = "missing=${missing.missingType.logName} reason=$localizedMsg"
                    )
                    running.set(false)
                    withContext(Dispatchers.Main) {
                        onKillSwitchFallbackToOnline(localizedMsg, missing.missingType)
                    }
                    return@launch
                }

                // 2. Load engines lazily only when Offline mode actually starts
                asrEngine.load(fileStore.modelFile(OfflineComponentType.ASR))
                llmEngine.load(fileStore.modelFile(OfflineComponentType.LLM))
                ttsEngine.load(fileStore.modelFile(OfflineComponentType.TTS))

                // 3. Acquire exclusive microphone ownership (same single-owner contract as Online)
                micAcquired = MicOwnershipManager.acquireExclusive(MIC_OWNER_ID)
                if (!micAcquired) {
                    throw IllegalStateException("Microphone is currently busy with another owner.")
                }

                JarvisTerminalLog.recordOk(
                    category = TerminalCategory.LLM,
                    stage = OfflineModelConfig.STAGE_OFFLINE_SESSION_START,
                    component = "OfflineVoiceController",
                    message = "mode=offline lang=$languageCode"
                )
                withContext(Dispatchers.Main) { onSessionStarted() }

                // 4. Local capture -> STT -> Music/LLM -> TTS loop
                while (isActive && running.get()) {
                    val pcm = recordUtterance(onAmplitudeChanged)
                    if (!running.get() || pcm.isEmpty()) continue

                    val userText = asrEngine.transcribe(pcm, SAMPLE_RATE_HZ, languageCode).trim()
                    JarvisTerminalLog.recordOk(
                        category = TerminalCategory.STT,
                        stage = OfflineModelConfig.STAGE_OFFLINE_STT_RESULT,
                        component = "OfflineVoiceController",
                        message = "chars=${userText.length}" // Never log the recognized text!
                    )
                    if (userText.isEmpty()) continue

                    withContext(Dispatchers.Main) { onUserTranscript(userText) }
                    if (silencedMode) continue

                    // Local music commands work offline with the same no-auto-pick rules
                    val musicCmd = MusicVoiceCommandParser.parse(userText)
                    val replyText = if (musicCmd != null) {
                        withContext(Dispatchers.Main) { onMusicCommand(musicCmd) }.orEmpty()
                    } else {
                        val llmStart = System.currentTimeMillis()
                        val rawReply = llmEngine.generateReply(systemPrompt, userText)
                        val llmElapsed = (System.currentTimeMillis() - llmStart).coerceAtLeast(0L)
                        JarvisTerminalLog.recordOk(
                            category = TerminalCategory.LLM,
                            stage = OfflineModelConfig.STAGE_OFFLINE_LLM_RESULT,
                            component = "OfflineVoiceController",
                            message = "elapsedMs=$llmElapsed chars=${rawReply.length}"
                        )
                        rawReply
                    }

                    if (replyText.isBlank()) continue
                    withContext(Dispatchers.Main) {
                        onAssistantReply(replyText)
                        onSpeakingChanged(true)
                    }

                    val ttsStart = System.currentTimeMillis()
                    val audioSamples = ttsEngine.synthesizePcm16(replyText, languageCode)
                    val ttsElapsed = (System.currentTimeMillis() - ttsStart).coerceAtLeast(0L)
                    JarvisTerminalLog.recordOk(
                        category = TerminalCategory.TTS,
                        stage = OfflineModelConfig.STAGE_OFFLINE_TTS_RESULT,
                        component = "OfflineVoiceController",
                        message = "elapsedMs=$ttsElapsed samples=${audioSamples.size}"
                    )

                    audioPlayer.playPcm16Blocking(audioSamples, ttsEngine.sampleRateHz) { amp ->
                        onAmplitudeChanged(amp)
                    }
                    withContext(Dispatchers.Main) { onSpeakingChanged(false) }
                }
            } catch (t: Throwable) {
                if (running.get()) {
                    val reason = t.message?.takeIf { it.isNotBlank() } ?: t.javaClass.simpleName
                    JarvisTerminalLog.recordFailure(
                        category = TerminalCategory.LLM,
                        stage = "FAIL",
                        component = "OfflineVoiceController",
                        message = "Offline engine failed: $reason",
                        throwable = t
                    )
                    running.set(false)
                    withContext(Dispatchers.Main) {
                        onSpeakingChanged(false)
                        onAmplitudeChanged(0f)
                        onKillSwitchFallbackToOnline(reason, null)
                    }
                }
            } finally {
                closeActiveRecord()
                audioPlayer.stop()
                if (micAcquired) {
                    MicOwnershipManager.release(MIC_OWNER_ID)
                }
                releaseEnginesQuietly()
                if (!running.getAndSet(false)) {
                    withContext(Dispatchers.Main) {
                        onSpeakingChanged(false)
                        onAmplitudeChanged(0f)
                        onSessionEnded()
                    }
                }
            }
        }
    }

    fun stop() {
        running.set(false)
        silencedMode = false
        closeActiveRecord()
        audioPlayer.stop()
        sessionJob?.cancel()
        sessionJob = null
        releaseEnginesQuietly()
        MicOwnershipManager.release(MIC_OWNER_ID)
    }

    private fun releaseEnginesQuietly() {
        runCatching { asrEngine.release() }
        runCatching { llmEngine.release() }
        runCatching { ttsEngine.release() }
    }

    @SuppressLint("MissingPermission")
    private fun recordUtterance(onAmplitudeChanged: (Float) -> Unit): ShortArray {
        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE_HZ,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(SAMPLE_RATE_HZ)

        val record = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            SAMPLE_RATE_HZ,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            minBuf
        )
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            throw IllegalStateException("AudioRecord failed to initialize for offline capture")
        }

        activeAudioRecord = record
        MicOwnershipManager.registerActiveAudioRecord(MIC_OWNER_ID, record, Thread.currentThread())
        val collected = ArrayList<Short>(SAMPLE_RATE_HZ * 4)
        val chunk = ShortArray(1024)
        var speechDetected = false
        var silenceChunks = 0
        val maxChunks = (SAMPLE_RATE_HZ * 12) / chunk.size // cap utterance to ~12s

        try {
            record.startRecording()
            var readLoops = 0
            while (running.get() && readLoops < maxChunks) {
                val n = record.read(chunk, 0, chunk.size)
                if (n <= 0) break
                var sumSq = 0.0
                for (i in 0 until n) {
                    val s = chunk[i]
                    val v = s / 32768.0
                    sumSq += v * v
                }
                val rms = kotlin.math.sqrt(sumSq / n).toFloat().coerceIn(0f, 1f)
                onAmplitudeChanged((rms * 4f).coerceIn(0f, 1f))
                if (rms > SPEECH_RMS_THRESHOLD) {
                    speechDetected = true
                    silenceChunks = 0
                    for (i in 0 until n) collected.add(chunk[i])
                } else if (speechDetected) {
                    silenceChunks++
                    for (i in 0 until n) collected.add(chunk[i])
                    if (silenceChunks >= SILENCE_CHUNKS_TO_END) break
                }
                readLoops++
            }
        } finally {
            onAmplitudeChanged(0f)
            if (activeAudioRecord === record) {
                activeAudioRecord = null
            }
            MicOwnershipManager.clearActiveHandle(MIC_OWNER_ID)
            runCatching { record.stop() }
            runCatching { record.release() }
        }
        return if (speechDetected) collected.toShortArray() else ShortArray(0)
    }

    private fun closeActiveRecord() {
        val current = activeAudioRecord ?: return
        activeAudioRecord = null
        MicOwnershipManager.clearActiveHandle(MIC_OWNER_ID)
        runCatching { current.stop() }
        runCatching { current.release() }
    }

    companion object {
        const val MIC_OWNER_ID = "offline_voice_controller"
        private const val SAMPLE_RATE_HZ = 16_000
        private const val SPEECH_RMS_THRESHOLD = 0.025f
        private const val SILENCE_CHUNKS_TO_END = 18 // ~1.1s at 16kHz / 1024 samples
    }
}
