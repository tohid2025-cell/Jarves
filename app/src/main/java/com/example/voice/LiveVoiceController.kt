package com.example.voice

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.ToneGenerator
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.util.Base64
import com.example.data.network.EthernetAwareHttpFactory
import com.example.diagnostics.JarvisTerminalLog
import com.example.diagnostics.TerminalCategory
import com.example.music.LocalMusicToolRegistry
import com.example.voice.verification.SpeakerEvalResult
import com.example.voice.verification.SpeakerEvalStatus
import com.example.voice.verification.SpeakerFeatureExtractor
import com.example.voice.verification.SpeakerVerificationCoordinator
import okhttp3.Call
import okhttp3.Connection
import okhttp3.EventListener
import okhttp3.Handshake
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.security.cert.X509Certificate
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import kotlin.math.sqrt

/**
 * Direct bidirectional voice controller powered by the Gemini Live API WebSocket (BidiGenerateContent).
 * Streams raw 16kHz PCM16 mono microphone chunks via AudioRecord and plays incoming 24kHz PCM16
 * response audio immediately via AudioTrack with NO speech-to-text or text-to-speech step.
 */
class LiveVoiceController(
    private val context: Context? = null,
    private val speakerVerifier: SpeakerVerificationCoordinator? = null,
    private val onSetupReady: () -> Unit,
    private val onUserTranscriptPartial: (String) -> Unit = {},
    private val onUserTranscript: (String) -> Unit,
    private val onAssistantTranscriptPartial: (String) -> Unit = {},
    private val onAssistantTurnComplete: (String) -> Unit,
    private val onTranscriptMissing: (String) -> Unit = {},
    private val onAssistantAudioProgress: (Float) -> Unit = {},
    private val onAmplitudeChanged: (Float) -> Unit,
    private val onSessionEnded: () -> Unit,
    private val onFallbackToOffline: (String) -> Unit,
    private val onRetryStatus: (attempt: Int, maxAttempts: Int, timeoutSec: Int, reason: String) -> Unit = { _, _, _, _ -> },
    private val onDiagnosticEvent: (String) -> Unit = {},
    private val onStrangerRejected: ((score: Float, threshold: Float) -> Unit)? = null,
    private val onSpeakerMatched: ((score: Float) -> Unit)? = null,
    private val onModelSpeakingChanged: ((Boolean) -> Unit)? = null,
    private val onBargeInTriggered: (() -> Unit)? = null,
    private val onToolCall: ((
        callId: String,
        name: String,
        args: JSONObject,
        sendResponse: (result: String, spokenConfirmation: String?) -> Unit
    ) -> Unit)? = null,
    private val onTurnCompleteSignal: (() -> Unit)? = null
) {

    private val client = EthernetAwareHttpFactory.createBuilder(
        context = context,
        connectTimeoutSeconds = 10,
        readTimeoutSeconds = 0,
        writeTimeoutSeconds = 15,
        pingIntervalSeconds = 20
    ).build()

    // Single-threaded executor serializes initAudioPlayback, startAudioCapture, and cleanupAudio
    // so AudioRecord/AudioTrack are never released while initializing or reading/writing.
    private val audioLifecycleExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "LiveVoiceAudioLifecycle").apply { isDaemon = true }
    }
    private val verificationExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "LiveVoiceSpeakerVerify").apply { isDaemon = true }
    }
    private val audioTrackLock = Any()
    private val transcriptLock = Any()
    private val socketLock = Any()
    private val gateLock = Any()
    private val cleanupLock = Any()

    private val mainHandler: Handler? = try {
        Handler(Looper.getMainLooper())
    } catch (_: Throwable) {
        null
    }

    @Volatile
    private var webSocket: WebSocket? = null
    @Volatile
    private var isRunning = false
    @Volatile
    private var setupCompleted = false
    private val firstAudioFrameLogged = AtomicBoolean(false)
    private val firstChunkSentLogged = AtomicBoolean(false)
    private val turnFirstTokenLogged = AtomicBoolean(false)
    private val turnFirstAudioLogged = AtomicBoolean(false)
    private val turnHadInputTranscript = AtomicBoolean(false)
    private val turnHadAudioOutput = AtomicBoolean(false)
    private val turnCompleteForAudio = AtomicBoolean(false)
    private val turnStartedAtMs = java.util.concurrent.atomic.AtomicLong(0L)
    private val turnTextCharsAccum = java.util.concurrent.atomic.AtomicInteger(0)
    private val turnAudioEndLogged = AtomicBoolean(false)
    private val turnTextEndLogged = AtomicBoolean(false)
    private val turnInterrupted = AtomicBoolean(false)
    private val turnContinuationAttempts = java.util.concurrent.atomic.AtomicInteger(0)
    private val stallWatchdogSeq = java.util.concurrent.atomic.AtomicLong(0L)
    private val toolCallCountInTurn = java.util.concurrent.atomic.AtomicInteger(0)
    private val turnAudioBytesEnqueued = java.util.concurrent.atomic.AtomicLong(0L)
    private val turnAudioBytesWritten = java.util.concurrent.atomic.AtomicLong(0L)
    private val lastAudioProgressPostedAtMs = java.util.concurrent.atomic.AtomicLong(0L)
    @Volatile
    private var activeSessionTrackTitles: List<String> = emptyList()
    private val audioSendStopped = AtomicBoolean(false)
    private val retriedWithoutToolsForSession = AtomicBoolean(false)
    private val closeInfoRef = AtomicReference<Pair<Int?, String>?>(null)
    @Volatile
    private var setupCompletedAtMs = 0L
    @Volatile
    private var lastSpeechDetectedAtMs = 0L
    @Volatile
    private var lastSpeechEndAtMs = 0L
    @Volatile
    private var lastRequestSentAtMs = 0L
    @Volatile
    private var lastSpeechEndToReqMs = -1L
    @Volatile
    private var userSpeechActive = false
    private val speechEndLoggedForBurst = AtomicBoolean(false)

    private val sessionSeq = AtomicInteger(0)
    private val isModelSpeaking = AtomicBoolean(false)
    @Volatile
    private var lastAudioEnqueuedAtMs = 0L
    @Volatile
    private var lastPlaybackStartedAtMs = 0L
    @Volatile
    private var lastAmplitudePostedAtMs = 0L
    private val bargeInLock = Any()
    private val bargeInPreRoll = ArrayDeque<ByteArray>()
    private val bargeInSpeechFrames = mutableListOf<ByteArray>()
    private val bargeInSpeechStream = ByteArrayOutputStream()
    private var bargeInActive = false
    private var bargeInQuietChunks = 0

    private var watchdogThread: Thread? = null
    private var audioRecord: AudioRecord? = null
    @Volatile
    var noiseSuppressionEnabled: Boolean = true
    @Volatile
    var bargeInEnabled: Boolean = true
    @Volatile
    var crowdModeEnabled: Boolean = false
    @Volatile
    private var silencedMode: Boolean = false
    private var echoCanceler: AcousticEchoCanceler? = null
    private var noiseSuppressor: NoiseSuppressor? = null
    private var audioTrack: AudioTrack? = null
    private var recordThread: Thread? = null
    private var playbackThread: Thread? = null
    private val playbackQueue = LinkedBlockingQueue<ByteArray>()
    @Volatile
    private var previousAudioMode: Int? = null

    private val pendingInputTranscript = StringBuilder()
    private val pendingOutputTranscript = StringBuilder()

    private enum class GateState {
        IDLE_SILENCE,
        BUFFERING_FOR_VERIFY,
        VERIFYING_IN_FLIGHT,
        VERIFIED_STREAMING,
        REJECTED_WAIT_SILENCE
    }

    private var gateState = GateState.IDLE_SILENCE
    private val preRollFrames = ArrayDeque<ByteArray>()
    private val pendingTurnFrames = mutableListOf<ByteArray>()
    private val recentUnverifiedRing = ArrayDeque<ByteArray>()
    private val verifyPcmStream = ByteArrayOutputStream()
    private var quietChunkStreak = 0
    private var ambientNoiseRms = 0.004f
    @Volatile
    private var lastVerifiedEvalScore: Float? = null

    init {
        MicOwnershipManager.registerReleaser(MIC_OWNER_ID) {
            forceReleaseForOwnershipSync()
        }
    }

    fun isLiveActive(): Boolean = isRunning && setupCompleted

    fun isModelTurnActive(): Boolean = isModelSpeaking.get() || turnHadAudioOutput.get() || !turnCompleteForAudio.get()

    fun interruptCurrentPlayback() {
        flushAudioPlayback()
    }

    /**
     * v2.62: Enables or disables silence mode without closing the live session or mic.
     * While silenced, all assistant audio/text outputs and stall continuations are suppressed,
     * while incoming user speech transcription remains active for resume/farewell commands.
     */
    fun setSilenced(silenced: Boolean) {
        silencedMode = silenced
        if (silenced) {
            turnInterrupted.set(true)
            stallWatchdogSeq.incrementAndGet()
            turnContinuationAttempts.set(0)
            turnStartedAtMs.set(0L)
            turnTextCharsAccum.set(0)
            synchronized(transcriptLock) {
                pendingOutputTranscript.clear()
            }
            flushAudioPlayback()
        }
    }

    fun isSilenced(): Boolean = silencedMode

    /** Public thread-safe flush invoked on every Live <-> VoiceController switch. */
    fun flushPlaybackBuffer() {
        flushAudioPlayback()
    }

    private fun updateModelSpeaking(speaking: Boolean) {
        val prev = isModelSpeaking.getAndSet(speaking)
        if (prev != speaking) {
            if (speaking) {
                lastPlaybackStartedAtMs = System.currentTimeMillis()
            } else {
                resetBargeInBuffer()
            }
            postToMain { onModelSpeakingChanged?.invoke(speaking) }
        }
    }

    private fun resetBargeInBuffer() {
        synchronized(bargeInLock) {
            bargeInPreRoll.clear()
            bargeInSpeechFrames.clear()
            bargeInSpeechStream.reset()
            bargeInActive = false
            bargeInQuietChunks = 0
        }
    }

    fun consumeRecentAudioSamplesSnapshot(clearAfterRead: Boolean = false): FloatArray? {
        val snapshotBytes = synchronized(gateLock) {
            if (recentUnverifiedRing.isEmpty()) return null
            val out = ByteArrayOutputStream(recentUnverifiedRing.size * CHUNK_BYTES)
            for (c in recentUnverifiedRing) out.write(c)
            if (clearAfterRead) recentUnverifiedRing.clear()
            out.toByteArray()
        }
        if (snapshotBytes.size < 8_000) return null
        return SpeakerFeatureExtractor.pcm16ToFloatArray(snapshotBytes)
    }

    fun lastVerifiedScore(): Float? = lastVerifiedEvalScore

    fun evaluateRecentSpeakerSync(thresholdOverride: Float? = null): SpeakerEvalResult? {
        val verifier = speakerVerifier ?: return null
        val svState = verifier.state.value
        if (!svState.isModelPresent || !svState.hasVoiceprint) return null
        val floats = consumeRecentAudioSamplesSnapshot() ?: return null
        return verifier.evaluateWithOutcome(
            samples = floats,
            thresholdOverride = thresholdOverride,
            allowAdaptiveLearning = true,
            isAssistantSpeaking = isModelSpeaking.get()
        )
    }

    private fun forceReleaseForOwnershipSync() {
        sessionSeq.incrementAndGet()
        isRunning = false
        setupCompleted = false
        updateModelSpeaking(false)
        try {
            watchdogThread?.interrupt()
        } catch (_: Exception) {
        }
        watchdogThread = null
        val socketToClose = synchronized(socketLock) {
            val existing = webSocket
            webSocket = null
            existing
        }
        try {
            socketToClose?.close(1000, "Mic transferred")
        } catch (_: Exception) {
        }
        cleanupAudio()
        MicOwnershipManager.release(MIC_OWNER_ID)
        postToMain { onAmplitudeChanged(0f) }
    }

    private fun postToMain(block: () -> Unit) {
        val handler = mainHandler
        if (handler == null || Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            handler.post(block)
        }
    }

    fun startSession(
        apiKey: String,
        preferredModel: String,
        systemInstruction: String,
        voiceName: String = "Puck",
        localTrackTitles: List<String> = emptyList()
    ) {
        stopSession(notifyEnded = false)
        silencedMode = false
        if (apiKey.isBlank()) {
            postToMain {
                onDiagnosticEvent("Aborted LiveVoiceController: Missing Gemini API key")
                onFallbackToOffline("Missing Gemini API key — using VoiceController fallback.")
            }
            return
        }
        if (context != null && !EthernetAwareHttpFactory.isInternetAvailable(context)) {
            postToMain {
                onDiagnosticEvent("Offline detected -> switching to VoiceController fallback")
                onFallbackToOffline("No internet connection — using VoiceController offline fallback.")
            }
            return
        }

        val currentSessionId = sessionSeq.incrementAndGet()
        val primaryModel = resolveLiveModel(preferredModel)
        val retryModels = buildList {
            add(primaryModel)
            FALLBACK_LIVE_MODELS.forEach { if (it != primaryModel) add(it) }
        }
        // v2.45: Attempt 0 includes the 6 guarded music tools with cleaned local track titles.
        // If code 1007 or any setup error occurs, retries once without tools (LLM/WARN SETUP_RETRY_NO_TOOLS).
        val attemptPlans = listOf(
            AttemptPlan(primaryModel, useMinimalSetup = false, includeTools = true),
            AttemptPlan(primaryModel, useMinimalSetup = false, includeTools = false),
            AttemptPlan(primaryModel, useMinimalSetup = true, includeTools = false),
            AttemptPlan(retryModels.firstOrNull { it != primaryModel } ?: primaryModel, useMinimalSetup = false, includeTools = false)
        )

        activeSessionTrackTitles = localTrackTitles
        isRunning = true
        setupCompleted = false
        firstAudioFrameLogged.set(false)
        firstChunkSentLogged.set(false)
        turnFirstTokenLogged.set(false)
        turnFirstAudioLogged.set(false)
        turnHadInputTranscript.set(false)
        turnHadAudioOutput.set(false)
        turnCompleteForAudio.set(false)
        turnStartedAtMs.set(0L)
        turnTextCharsAccum.set(0)
        turnAudioEndLogged.set(false)
        turnTextEndLogged.set(false)
        turnInterrupted.set(false)
        turnContinuationAttempts.set(0)
        stallWatchdogSeq.incrementAndGet()
        turnAudioBytesEnqueued.set(0L)
        turnAudioBytesWritten.set(0L)
        lastAudioProgressPostedAtMs.set(0L)
        audioSendStopped.set(false)
        retriedWithoutToolsForSession.set(false)
        closeInfoRef.set(null)
        setupCompletedAtMs = 0L
        lastSpeechDetectedAtMs = 0L
        lastSpeechEndAtMs = 0L
        lastRequestSentAtMs = 0L
        lastSpeechEndToReqMs = -1L
        userSpeechActive = false
        speechEndLoggedForBurst.set(false)
        isModelSpeaking.set(false)
        lastAudioEnqueuedAtMs = 0L
        synchronized(transcriptLock) {
            pendingInputTranscript.clear()
            pendingOutputTranscript.clear()
        }
        playbackQueue.clear()

        // Pre-warm AudioTrack serially during WebSocket TLS handshake
        audioLifecycleExecutor.execute {
            if (sessionSeq.get() == currentSessionId && isRunning) {
                initAudioPlayback(currentSessionId)
            }
        }

        openSocketAttempt(
            sessionId = currentSessionId,
            apiKey = apiKey.trim(),
            systemInstruction = systemInstruction,
            voiceName = voiceName,
            attemptPlans = attemptPlans,
            attemptIndex = 0
        )
    }

    private fun stopAudioSending(
        sessionId: Int,
        trigger: String,
        code: Int? = null,
        reason: String = ""
    ) {
        if (sessionSeq.get() != sessionId) return
        if (audioSendStopped.compareAndSet(false, true)) {
            val detail = buildString {
                append("Stopped sending audio chunks (trigger=$trigger")
                if (code != null) append(", code=$code")
                if (reason.isNotBlank()) append(", reason=${reason.take(120)}")
                append(")")
            }
            JarvisTerminalLog.recordWarn(
                category = TerminalCategory.NETWORK,
                stage = LocalMusicToolRegistry.STAGE_AUDIO_SEND_STOPPED,
                component = "LiveVoiceController.stopAudioSending",
                httpStatusOrCloseCode = code,
                message = detail,
                reason = reason.ifBlank { trigger }
            )
        }
    }

    private fun isFatalAuthOrKeyError(message: String): Boolean {
        return LiveRetryPolicy.isFatalAuthError(message)
    }

    private data class AttemptPlan(
        val model: String,
        val useMinimalSetup: Boolean,
        val includeTools: Boolean
    )

    private fun openSocketAttempt(
        sessionId: Int,
        apiKey: String,
        systemInstruction: String,
        voiceName: String,
        attemptPlans: List<AttemptPlan>,
        attemptIndex: Int
    ) {
        if (sessionSeq.get() != sessionId || !isRunning) return
        val plan = attemptPlans[attemptIndex]
        val liveModel = plan.model
        val useMinimalSetup = plan.useMinimalSetup
        val includeTools = plan.includeTools
        val attemptStartedAtMs = System.currentTimeMillis()
        audioSendStopped.set(false)
        closeInfoRef.set(null)
        val attemptTimeoutMs = LiveRetryPolicy.timeoutForAttemptMs(attemptIndex)
        val attemptTimeoutSec = (attemptTimeoutMs / 1000L).toInt()
        val attemptNumber = attemptIndex + 1
        val totalAttempts = attemptPlans.size
        val modeTag = when {
            useMinimalSetup -> "minimal-setup"
            includeTools -> "full-setup+tools"
            else -> "full-setup"
        }

        val currentStageRef = AtomicReference("INIT")

        JarvisTerminalLog.recordOk(
            category = TerminalCategory.NETWORK,
            stage = "KEY_MODEL_CHECK",
            component = "LiveVoiceController.openSocketAttempt",
            retryNumber = attemptNumber,
            message = "Config check: model=$liveModel mode=$modeTag voice=$voiceName keyPresent=${apiKey.isNotEmpty()} keyLen=${apiKey.length} hasEdgeWhitespace=${apiKey != apiKey.trim()} timeout=${attemptTimeoutSec}s"
        )

        val attemptClientBuilder = client.newBuilder()
            .connectTimeout(attemptTimeoutMs, TimeUnit.MILLISECONDS)
            .writeTimeout(attemptTimeoutMs, TimeUnit.MILLISECONDS)

        val netInfo = EthernetAwareHttpFactory.applyExplicitNetworkBindingWithLogging(
            context = context,
            builder = attemptClientBuilder,
            component = "LiveVoiceController.openSocketAttempt",
            retryNumber = attemptNumber
        )
        val boundNetLabel = "${netInfo.transportLabel}(id=${netInfo.networkId},validated=${netInfo.isValidated})"

        attemptClientBuilder.eventListener(object : EventListener() {
            override fun dnsStart(call: Call, domainName: String) {
                currentStageRef.set("DNS_RESOLVE")
                JarvisTerminalLog.recordOk(
                    category = TerminalCategory.NETWORK,
                    stage = "DNS_RESOLVE",
                    component = "LiveVoiceController.EventListener",
                    retryNumber = attemptNumber,
                    message = "DNS start: host=$domainName via $boundNetLabel"
                )
            }

            override fun dnsEnd(call: Call, domainName: String, inetAddressList: List<InetAddress>) {
                val ips = inetAddressList.take(6).joinToString(",") { it.hostAddress ?: it.toString() }
                JarvisTerminalLog.recordOk(
                    category = TerminalCategory.NETWORK,
                    stage = "DNS_RESOLVE",
                    component = "LiveVoiceController.EventListener",
                    retryNumber = attemptNumber,
                    message = "DNS ok: host=$domainName ips=[$ips]"
                )
            }

            override fun connectStart(call: Call, inetSocketAddress: InetSocketAddress, proxy: Proxy) {
                currentStageRef.set("TCP_CONNECT")
                JarvisTerminalLog.recordOk(
                    category = TerminalCategory.NETWORK,
                    stage = "TCP_CONNECT",
                    component = "LiveVoiceController.EventListener",
                    retryNumber = attemptNumber,
                    message = "TCP start: remote=$inetSocketAddress proxy=${proxy.type()} net=$boundNetLabel"
                )
            }

            override fun secureConnectStart(call: Call) {
                currentStageRef.set("TLS_HANDSHAKE")
                JarvisTerminalLog.recordOk(
                    category = TerminalCategory.NETWORK,
                    stage = "TLS_HANDSHAKE",
                    component = "LiveVoiceController.EventListener",
                    retryNumber = attemptNumber,
                    message = "TLS handshake start via $boundNetLabel"
                )
            }

            override fun secureConnectEnd(call: Call, handshake: Handshake?) {
                val proto = handshake?.tlsVersion?.javaName ?: "unknown"
                val cipher = handshake?.cipherSuite?.javaName ?: "unknown"
                val subjects = handshake?.peerCertificates
                    ?.take(3)
                    ?.joinToString(" | ") { cert ->
                        (cert as? X509Certificate)?.subjectX500Principal?.name ?: cert.type
                    }
                    .orEmpty()
                JarvisTerminalLog.recordOk(
                    category = TerminalCategory.NETWORK,
                    stage = "TLS_HANDSHAKE",
                    component = "LiveVoiceController.EventListener",
                    retryNumber = attemptNumber,
                    message = "TLS ok: protocol=$proto cipher=$cipher certs=[$subjects]"
                )
            }

            override fun connectEnd(
                call: Call,
                inetSocketAddress: InetSocketAddress,
                proxy: Proxy,
                protocol: Protocol?
            ) {
                JarvisTerminalLog.recordOk(
                    category = TerminalCategory.NETWORK,
                    stage = "TCP_CONNECT",
                    component = "LiveVoiceController.EventListener",
                    retryNumber = attemptNumber,
                    message = "TCP connected: remote=$inetSocketAddress protocol=${protocol?.toString() ?: "pending"} net=$boundNetLabel"
                )
            }

            override fun connectFailed(
                call: Call,
                inetSocketAddress: InetSocketAddress,
                proxy: Proxy,
                protocol: Protocol?,
                ioe: IOException
            ) {
                val failStage = if (currentStageRef.get() == "TLS_HANDSHAKE") "TLS_HANDSHAKE" else "TCP_CONNECT"
                currentStageRef.set(failStage)
                JarvisTerminalLog.recordFailure(
                    category = TerminalCategory.NETWORK,
                    stage = failStage,
                    component = "LiveVoiceController.EventListener",
                    retryNumber = attemptNumber,
                    message = "$failStage failed: remote=$inetSocketAddress net=$boundNetLabel",
                    throwable = ioe
                )
            }

            override fun connectionAcquired(call: Call, connection: Connection) {
                val sock = runCatching { connection.socket() }.getOrNull()
                val local = sock?.localSocketAddress?.toString() ?: "unknown"
                val remote = sock?.remoteSocketAddress?.toString() ?: "unknown"
                JarvisTerminalLog.recordOk(
                    category = TerminalCategory.NETWORK,
                    stage = "TCP_CONNECT",
                    component = "LiveVoiceController.EventListener",
                    retryNumber = attemptNumber,
                    message = "Connection acquired: local=$local remote=$remote net=$boundNetLabel"
                )
            }

            override fun requestHeadersEnd(call: Call, request: Request) {
                currentStageRef.set("WS_UPGRADE")
                val safePath = request.url.encodedPath
                JarvisTerminalLog.recordOk(
                    category = TerminalCategory.NETWORK,
                    stage = "WS_UPGRADE",
                    component = "LiveVoiceController.EventListener",
                    retryNumber = attemptNumber,
                    message = "WS upgrade request sent: host=${request.url.host} path=$safePath"
                )
            }

            override fun responseHeadersEnd(call: Call, response: Response) {
                val safeHeaders = response.headers.names()
                    .filterNot { it.equals("set-cookie", ignoreCase = true) }
                    .take(8)
                    .joinToString("; ") { name -> "$name=${response.header(name)}" }
                JarvisTerminalLog.record(
                    category = TerminalCategory.NETWORK,
                    stage = "WS_UPGRADE",
                    status = if (response.code == 101 || response.isSuccessful) {
                        com.example.diagnostics.TerminalStatus.OK
                    } else {
                        com.example.diagnostics.TerminalStatus.FAIL
                    },
                    component = "LiveVoiceController.EventListener",
                    retryNumber = attemptNumber,
                    httpStatusOrCloseCode = response.code,
                    message = "WS upgrade response: HTTP ${response.code} ${response.message} headers=[$safeHeaders]"
                )
            }
        })

        val attemptClient = attemptClientBuilder.build()

        val wsUrl =
            "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent?key=$apiKey"
        val netName = EthernetAwareHttpFactory.describeActiveNetwork(context)
        val openStartMsg =
            "Opening WS attempt $attemptNumber/$totalAttempts ($liveModel, $modeTag, voice=$voiceName, limit=${attemptTimeoutSec}s) via $netName"
        JarvisTerminalLog.recordOk(
            category = TerminalCategory.NETWORK,
            stage = "WS_OPEN_START",
            component = "LiveVoiceController.openSocketAttempt",
            retryNumber = attemptNumber,
            message = openStartMsg
        )
        postToMain {
            onDiagnosticEvent(openStartMsg)
        }

        val attemptFailedFlag = AtomicBoolean(false)
        fun tryNextAttemptOrFallback(
            errorReason: String,
            failedStage: String = currentStageRef.get(),
            throwable: Throwable? = null,
            code: Int? = null
        ) {
            if (!attemptFailedFlag.compareAndSet(false, true)) return
            if (sessionSeq.get() != sessionId) return
            try {
                watchdogThread?.interrupt()
            } catch (_: Exception) {
            }
            val reasonWithStage = "[$failedStage] $errorReason"
            val isExpectedClose = failedStage == "WS_CLOSED" && (code == 1000 || code == 1001) && setupCompleted && !errorReason.contains("1007")
            val isCode1007OrSetupErr = code == 1007 ||
                errorReason.contains("1007") ||
                !setupCompleted ||
                (System.currentTimeMillis() - attemptStartedAtMs) <= 15_000L

            // v2.43: If server closes with code 1007 or any setup error after sending tools, reconnect ONCE without tools (exact v2.41 setup).
            if (includeTools &&
                !isExpectedClose &&
                !isFatalAuthOrKeyError(errorReason) &&
                isRunning &&
                isCode1007OrSetupErr &&
                retriedWithoutToolsForSession.compareAndSet(false, true)
            ) {
                setupCompleted = false
                firstChunkSentLogged.set(false)
                synchronized(socketLock) {
                    try {
                        webSocket?.cancel()
                    } catch (_: Exception) {
                    }
                    webSocket = null
                }
                JarvisTerminalLog.recordWarn(
                    category = TerminalCategory.LLM,
                    stage = LocalMusicToolRegistry.STAGE_SETUP_RETRY_NO_TOOLS,
                    component = "LiveVoiceController.retryNoTools",
                    retryNumber = attemptIndex + 2,
                    httpStatusOrCloseCode = code,
                    message = "SETUP_RETRY_NO_TOOLS code=${code ?: "none"} stage=$failedStage; reconnecting immediately without tools",
                    reason = errorReason
                )
                JarvisTerminalLog.recordWarn(
                    category = TerminalCategory.LLM,
                    stage = LocalMusicToolRegistry.STAGE_TOOLS_DISABLED_FOR_SESSION,
                    component = "LiveVoiceController.retryNoTools",
                    httpStatusOrCloseCode = code,
                    message = "TOOLS_DISABLED_FOR_SESSION music tools paused; voice continues normally",
                    reason = "ws_1007_or_setup_error"
                )
                postToMain {
                    onDiagnosticEvent("Retrying Live WS without tools after code=${code ?: "none"} ($failedStage)")
                    val nextTimeoutSec = (LiveRetryPolicy.timeoutForAttemptMs(attemptIndex + 1) / 1000L).toInt()
                    onRetryStatus(attemptIndex + 2, totalAttempts, nextTimeoutSec, reasonWithStage)
                }
                val noToolsPlans = attemptPlans.toMutableList()
                val nextIdx = (attemptIndex + 1).coerceAtMost(noToolsPlans.lastIndex)
                noToolsPlans[nextIdx] = AttemptPlan(liveModel, useMinimalSetup = false, includeTools = false)
                openSocketAttempt(
                    sessionId = sessionId,
                    apiKey = apiKey,
                    systemInstruction = systemInstruction,
                    voiceName = voiceName,
                    attemptPlans = noToolsPlans,
                    attemptIndex = nextIdx
                )
                return
            }

            val nextIdx = attemptIndex + 1
            if (!setupCompleted &&
                !isFatalAuthOrKeyError(errorReason) &&
                nextIdx < attemptPlans.size &&
                isRunning
            ) {
                val nextTimeoutSec = (LiveRetryPolicy.timeoutForAttemptMs(nextIdx) / 1000L).toInt()
                synchronized(socketLock) {
                    try {
                        webSocket?.cancel()
                    } catch (_: Exception) {
                    }
                    webSocket = null
                }
                JarvisTerminalLog.recordWarn(
                    category = TerminalCategory.NETWORK,
                    stage = failedStage,
                    component = "LiveVoiceController.retry",
                    retryNumber = nextIdx + 1,
                    httpStatusOrCloseCode = code,
                    message = "Retrying Live WS (${nextIdx + 1}/$totalAttempts, ${nextTimeoutSec}s) after stage=$failedStage",
                    reason = errorReason
                )
                postToMain {
                    val nextPlan = attemptPlans[nextIdx]
                    onDiagnosticEvent(
                        "Retrying Live WS (${nextIdx + 1}/$totalAttempts, ${nextTimeoutSec}s, ${nextPlan.model}, minimal=${nextPlan.useMinimalSetup}, tools=${nextPlan.includeTools}) after stage=$failedStage: $errorReason"
                    )
                    onRetryStatus(nextIdx + 1, totalAttempts, nextTimeoutSec, reasonWithStage)
                }
                openSocketAttempt(
                    sessionId = sessionId,
                    apiKey = apiKey,
                    systemInstruction = systemInstruction,
                    voiceName = voiceName,
                    attemptPlans = attemptPlans,
                    attemptIndex = nextIdx
                )
                return
            }

            val isExpectedNormalClose = failedStage == "WS_CLOSED" && (code == 1000 || code == 1001) && setupCompleted
            if (isExpectedNormalClose) {
                JarvisTerminalLog.recordOk(
                    category = TerminalCategory.NETWORK,
                    stage = failedStage,
                    component = "LiveVoiceController.stop",
                    retryNumber = attemptNumber,
                    httpStatusOrCloseCode = code,
                    message = "Live WS closed normally ($code): $errorReason"
                )
            } else {
                JarvisTerminalLog.recordFailure(
                    category = TerminalCategory.NETWORK,
                    stage = failedStage,
                    component = "LiveVoiceController.stop",
                    retryNumber = attemptNumber,
                    httpStatusOrCloseCode = code,
                    throwable = throwable,
                    message = "Live WS stopped at stage=$failedStage",
                    reason = errorReason
                )
            }

            val wasSetup = setupCompleted
            isRunning = false
            setupCompleted = false
            synchronized(socketLock) { webSocket = null }
            flushRemainingUserTranscript()
            audioLifecycleExecutor.execute { cleanupAudio() }
            postToMain {
                onDiagnosticEvent("Live WS stopped at $failedStage: $errorReason")
                onAmplitudeChanged(0f)
                if (!wasSetup) {
                    onFallbackToOffline(reasonWithStage)
                } else {
                    onSessionEnded()
                }
            }
        }

        try {
            watchdogThread?.interrupt()
        } catch (_: Exception) {
        }
        watchdogThread = thread(start = true, isDaemon = true, name = "LiveVoiceWatchdog-$attemptNumber") {
            try {
                Thread.sleep(attemptTimeoutMs)
                if (sessionSeq.get() == sessionId &&
                    isRunning &&
                    !setupCompleted &&
                    !audioSendStopped.get() &&
                    closeInfoRef.get() == null
                ) {
                    val stuckStage = currentStageRef.get()
                    tryNextAttemptOrFallback(
                        errorReason = "SocketTimeoutException: timeout (${attemptTimeoutSec}s) stuck at $stuckStage",
                        failedStage = stuckStage
                    )
                }
            } catch (_: InterruptedException) {
            }
        }

        val request = Request.Builder().url(wsUrl).build()
        val socket = attemptClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (sessionSeq.get() != sessionId || !isRunning) return
                currentStageRef.set("SETUP_SEND")
                JarvisTerminalLog.recordOk(
                    category = TerminalCategory.NETWORK,
                    stage = "WS_UPGRADE",
                    component = "LiveVoiceController.onOpen",
                    retryNumber = attemptNumber,
                    httpStatusOrCloseCode = response.code,
                    message = "WS opened HTTP ${response.code} ${response.message}"
                )
                postToMain {
                    onDiagnosticEvent("Live WS connected (HTTP ${response.code}), sending setup...")
                }

                val setupPayload = if (useMinimalSetup) {
                    buildMinimalSetupPayload(
                        liveModel = liveModel,
                        systemInstruction = systemInstruction,
                        voiceName = voiceName,
                        includeTools = includeTools,
                        availableTrackTitles = activeSessionTrackTitles
                    )
                } else {
                    buildSetupPayload(
                        liveModel = liveModel,
                        systemInstruction = systemInstruction,
                        voiceName = voiceName,
                        includeTools = includeTools,
                        availableTrackTitles = activeSessionTrackTitles
                    )
                }
                LocalMusicToolRegistry.logSetupShape(
                    setupPayload = setupPayload,
                    inputAudioMimeType = INPUT_AUDIO_MIME_TYPE,
                    component = "LiveVoiceController.onOpen",
                    retryNumber = attemptNumber
                )
                LocalMusicToolRegistry.logDeclaredTools(
                    setupPayload = setupPayload,
                    component = "LiveVoiceController.onOpen",
                    retryNumber = attemptNumber
                )
                try {
                    val sent = webSocket.send(setupPayload.toString())
                    currentStageRef.set("SETUP_WAIT")
                    JarvisTerminalLog.record(
                        category = TerminalCategory.NETWORK,
                        stage = "SETUP_SEND",
                        status = if (sent) com.example.diagnostics.TerminalStatus.OK else com.example.diagnostics.TerminalStatus.FAIL,
                        component = "LiveVoiceController.onOpen",
                        retryNumber = attemptNumber,
                        message = "Setup message sent=$sent model=$liveModel mode=$modeTag"
                    )
                } catch (e: Exception) {
                    JarvisTerminalLog.recordFailure(
                        category = TerminalCategory.NETWORK,
                        stage = "SETUP_SEND",
                        component = "LiveVoiceController.onOpen",
                        retryNumber = attemptNumber,
                        throwable = e,
                        message = "Failed sending setup payload"
                    )
                    tryNextAttemptOrFallback("Setup send failed: ${e.javaClass.simpleName}: ${e.message}", failedStage = "SETUP_SEND", throwable = e)
                }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (sessionSeq.get() != sessionId || !isRunning) return
                val errorBeforeSetup = parsePreSetupError(text)
                if (!setupCompleted && errorBeforeSetup != null) {
                    try {
                        webSocket.close(1000, "Retry setup")
                    } catch (_: Exception) {
                    }
                    tryNextAttemptOrFallback(errorBeforeSetup, failedStage = "SETUP_WAIT")
                    return
                }
                handleServerMessage(sessionId, text)
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                if (sessionSeq.get() != sessionId || !isRunning) return
                val text = bytes.utf8()
                val errorBeforeSetup = parsePreSetupError(text)
                if (!setupCompleted && errorBeforeSetup != null) {
                    try {
                        webSocket.close(1000, "Retry setup")
                    } catch (_: Exception) {
                    }
                    tryNextAttemptOrFallback(errorBeforeSetup, failedStage = "SETUP_WAIT")
                    return
                }
                handleServerMessage(sessionId, text)
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                if (sessionSeq.get() != sessionId) return
                closeInfoRef.set(code to reason)
                currentStageRef.set("WS_CLOSING")
                stopAudioSending(sessionId, trigger = "onClosing", code = code, reason = reason)
                JarvisTerminalLog.recordWarn(
                    category = TerminalCategory.NETWORK,
                    stage = "WS_CLOSING",
                    component = "LiveVoiceController.onClosing",
                    retryNumber = attemptNumber,
                    httpStatusOrCloseCode = code,
                    message = "WS closing code=$code reason=${reason.ifBlank { "(none)" }}"
                )
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (sessionSeq.get() != sessionId) return
                synchronized(socketLock) {
                    if (this@LiveVoiceController.webSocket !== webSocket) {
                        return
                    }
                }
                closeInfoRef.set(code to reason)
                currentStageRef.set("WS_CLOSED")
                stopAudioSending(sessionId, trigger = "onClosed", code = code, reason = reason)
                val detail = if (reason.isNotBlank()) " ($code: $reason)" else " (code $code)"
                tryNextAttemptOrFallback(
                    errorReason = "Live closed$detail — using VoiceController.",
                    failedStage = "WS_CLOSED",
                    code = code
                )
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (sessionSeq.get() != sessionId) return
                synchronized(socketLock) {
                    if (this@LiveVoiceController.webSocket !== webSocket) {
                        return
                    }
                }
                val recordedClose = closeInfoRef.get()
                val effectiveCode = recordedClose?.first ?: response?.code
                val recordedReason = recordedClose?.second.orEmpty()
                stopAudioSending(
                    sessionId,
                    trigger = "onFailure",
                    code = effectiveCode,
                    reason = recordedReason.ifBlank { t.message.orEmpty() }
                )
                val httpInfo = response?.let { " HTTP ${it.code} ${it.message}" }.orEmpty()
                val failStage = if (recordedClose != null) "WS_CLOSED" else currentStageRef.get()
                val errMsg = if (recordedClose != null) {
                    val reasonText = recordedReason.ifBlank { t.message ?: "closed by server" }
                    "Server closed WS (code=$effectiveCode: $reasonText)$httpInfo"
                } else {
                    "${t.javaClass.simpleName}: ${t.message ?: "connection failed"}$httpInfo"
                }
                JarvisTerminalLog.recordFailure(
                    category = TerminalCategory.NETWORK,
                    stage = failStage,
                    component = "LiveVoiceController.onFailure",
                    retryNumber = attemptNumber,
                    httpStatusOrCloseCode = effectiveCode,
                    throwable = t,
                    message = "WS failure at stage=$failStage code=${effectiveCode ?: "none"} reason=$errMsg"
                )
                tryNextAttemptOrFallback(
                    errorReason = "Live failed ($errMsg) — using VoiceController.",
                    failedStage = failStage,
                    throwable = t,
                    code = effectiveCode
                )
            }
        })
        synchronized(socketLock) {
            if (sessionSeq.get() == sessionId && isRunning) {
                webSocket = socket
            } else {
                try {
                    socket.cancel()
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun parsePreSetupError(raw: String): String? {
        return try {
            val json = JSONObject(raw)
            val errObj = json.optJSONObject("error") ?: return null
            val errCode = errObj.optInt("code", -1)
            val errMsg = errObj.optString("message", "Unknown Gemini Live error")
            "Gemini Live error ($errCode): $errMsg"
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Streams a compressed JPEG frame from camera or screen share into the active Gemini Live session.
     */
    fun sendImageFrame(jpegBytes: ByteArray) {
        if (audioSendStopped.get() || !isRunning || !setupCompleted || jpegBytes.isEmpty()) return
        val socket = synchronized(socketLock) { webSocket } ?: return
        if (socket.queueSize() > 512_000L) return

        val b64 = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)
        try {
            socket.send(
                """{"realtimeInput":{"mediaChunks":[{"mimeType":"image/jpeg","data":"$b64"}]}}"""
            )
        } catch (_: Exception) {
        }
    }

    private fun handleServerMessage(sessionId: Int, raw: String) {
        if (sessionSeq.get() != sessionId || !isRunning) return
        try {
            val json = JSONObject(raw)

            val errorObj = json.optJSONObject("error")
            if (errorObj != null) {
                val errCode = errorObj.optInt("code", -1)
                val errMsg = errorObj.optString("message", "Unknown Gemini Live error")
                postToMain { onDiagnosticEvent("Gemini Live error $errCode: $errMsg") }
                if (!setupCompleted) {
                    stopSession(notifyEnded = false)
                    postToMain { onFallbackToOffline("Gemini Live error ($errCode): $errMsg") }
                }
                return
            }

            if (json.has("setupComplete")) {
                if (sessionSeq.get() != sessionId || !isRunning) return
                setupCompleted = true
                setupCompletedAtMs = System.currentTimeMillis()
                JarvisTerminalLog.recordOk(
                    category = TerminalCategory.NETWORK,
                    stage = "SETUP_COMPLETE",
                    component = "LiveVoiceController.handleServerMessage",
                    message = "setupComplete received; starting audio capture & playback"
                )
                audioLifecycleExecutor.execute {
                    if (sessionSeq.get() == sessionId && isRunning) {
                        if (audioTrack == null) {
                            initAudioPlayback(sessionId)
                        }
                        startAudioCapture(sessionId)
                    }
                }
                playReadyChime()
                postToMain {
                    onDiagnosticEvent("LiveVoiceController ready! Streaming 20ms AudioRecord -> AudioTrack")
                    onSetupReady()
                }
                return
            }

            val toolCallCancellation = json.optJSONObject("toolCallCancellation")
            if (toolCallCancellation != null) {
                val ids = toolCallCancellation.optJSONArray("ids")
                val idCount = ids?.length() ?: 0
                JarvisTerminalLog.recordWarn(
                    category = TerminalCategory.LLM,
                    stage = LocalMusicToolRegistry.STAGE_TOOL_CALL,
                    component = "LiveVoiceController.handleServerMessage",
                    message = "toolCallCancellation received count=$idCount"
                )
            }

            val toolCallObj = json.optJSONObject("toolCall")
            if (toolCallObj != null) {
                handleToolCallMessage(sessionId, toolCallObj)
            }

            val serverContent = json.optJSONObject("serverContent") ?: return

            if (serverContent.optBoolean("interrupted", false)) {
                turnInterrupted.set(true)
                stallWatchdogSeq.incrementAndGet()
                turnContinuationAttempts.set(0)
                turnStartedAtMs.set(0L)
                turnTextCharsAccum.set(0)
                turnAudioEndLogged.set(false)
                turnTextEndLogged.set(false)
                flushAudioPlayback()
                synchronized(transcriptLock) {
                    pendingOutputTranscript.clear()
                }
            }

            val inputTranscript = serverContent.optJSONObject("inputTranscription")
                ?.optString("text")
                .orEmpty()
            if (inputTranscript.isNotBlank()) {
                turnHadInputTranscript.set(true)
                val partial = synchronized(transcriptLock) {
                    pendingInputTranscript.append(inputTranscript)
                    pendingInputTranscript.toString().trim()
                }
                val normalized = BengaliCommandDictionary.normalizeTranscriptForAssistant(partial)
                postToMain { onUserTranscriptPartial(normalized) }
            }

            if (silencedMode) {
                // Keep inputTranscription running above so resume/farewell phrases are still heard,
                // but drop all assistant text, audio, and stall checks while silenced.
                if (serverContent.optBoolean("turnComplete", false)) {
                    stallWatchdogSeq.incrementAndGet()
                    turnHadAudioOutput.set(false)
                    turnHadInputTranscript.set(false)
                    turnInterrupted.set(false)
                    turnStartedAtMs.set(0L)
                    turnTextCharsAccum.set(0)
                    turnCompleteForAudio.set(true)
                    turnFirstTokenLogged.set(false)
                    turnFirstAudioLogged.set(false)
                    speechEndLoggedForBurst.set(false)
                    toolCallCountInTurn.set(0)
                    turnContinuationAttempts.set(0)
                    synchronized(transcriptLock) {
                        pendingOutputTranscript.clear()
                    }
                    flushRemainingUserTranscript()
                }
                return
            }

            var filteredThoughtPartsCount = 0
            val outputTranscriptRaw = serverContent.optJSONObject("outputTranscription")
                ?.optString("text")
                .orEmpty()
            val outputTranscriptFiltered = if (outputTranscriptRaw.isNotBlank()) {
                LiveThoughtFilter.filterResponseText(outputTranscriptRaw)
            } else {
                LiveThoughtFilter.FilterResult("", 0)
            }
            filteredThoughtPartsCount += outputTranscriptFiltered.filteredCount
            val outputTranscript = outputTranscriptFiltered.cleanedText
            if (outputTranscript.isNotBlank()) {
                beginModelTurnIfNeeded()
                turnTextCharsAccum.addAndGet(outputTranscript.length)
                logFirstTokenIfNeeded("outputTranscription")
                val partialOut = synchronized(transcriptLock) {
                    pendingOutputTranscript.append(outputTranscriptRaw)
                    pendingOutputTranscript.toString()
                }
                val partialClean = LiveThoughtFilter.filterResponseText(partialOut)
                if (partialClean.cleanedText.isNotEmpty()) {
                    postToMain { onAssistantTranscriptPartial(partialClean.cleanedText) }
                }
                scheduleStallCheckIfAwaitingTurnComplete(sessionId)
            }

            val modelTurn = serverContent.optJSONObject("modelTurn")
            val parts = modelTurn?.optJSONArray("parts")
            if (parts != null) {
                for (i in 0 until parts.length()) {
                    val part = parts.optJSONObject(i) ?: continue
                    if (part.optBoolean("thought", false)) {
                        // v2.55 FIX 1: Thinking/internal parts do NOT end the turn — keep awaiting turnComplete.
                        beginModelTurnIfNeeded()
                        filteredThoughtPartsCount++
                        continue
                    }
                    val partTextRaw = part.optString("text")
                    if (partTextRaw.isNotBlank()) {
                        beginModelTurnIfNeeded()
                        val partFiltered = LiveThoughtFilter.filterResponseText(partTextRaw)
                        filteredThoughtPartsCount += partFiltered.filteredCount
                        if (partFiltered.cleanedText.isNotBlank()) {
                            turnTextCharsAccum.addAndGet(partFiltered.cleanedText.length)
                            logFirstTokenIfNeeded("modelTurnText")
                            if (outputTranscriptRaw.isBlank()) {
                                val partialOut = synchronized(transcriptLock) {
                                    pendingOutputTranscript.append(partTextRaw)
                                    pendingOutputTranscript.toString()
                                }
                                val partialClean = LiveThoughtFilter.filterResponseText(partialOut)
                                if (partialClean.cleanedText.isNotEmpty()) {
                                    postToMain { onAssistantTranscriptPartial(partialClean.cleanedText) }
                                }
                            }
                            scheduleStallCheckIfAwaitingTurnComplete(sessionId)
                        }
                    }
                    val inlineData = part.optJSONObject("inlineData")
                    val mimeType = inlineData?.optString("mimeType").orEmpty()
                    val base64Audio = inlineData?.optString("data").orEmpty()
                    if (mimeType.startsWith("audio/pcm") && base64Audio.isNotEmpty()) {
                        beginModelTurnIfNeeded()
                        turnHadAudioOutput.set(true)
                        turnAudioEndLogged.set(false)
                        val decoded = Base64.decode(base64Audio, Base64.DEFAULT)
                        val nowAudio = System.currentTimeMillis()
                        val setupToAudioMs = if (setupCompletedAtMs > 0L) (nowAudio - setupCompletedAtMs).coerceAtLeast(0L) else -1L
                        val reqToAudioMs = if (lastRequestSentAtMs > 0L) (nowAudio - lastRequestSentAtMs).coerceAtLeast(0L) else -1L
                        val speechEndToAudioMs = if (lastSpeechEndAtMs > 0L) (nowAudio - lastSpeechEndAtMs).coerceAtLeast(0L) else -1L
                        if (firstAudioFrameLogged.compareAndSet(false, true)) {
                            JarvisTerminalLog.recordOk(
                                category = TerminalCategory.NETWORK,
                                stage = "FIRST_AUDIO",
                                component = "LiveVoiceController.handleServerMessage",
                                message = "First audio frame received: mime=$mimeType bytes=${decoded.size} setupToAudioMs=$setupToAudioMs"
                            )
                        }
                        if (turnFirstAudioLogged.compareAndSet(false, true)) {
                            JarvisTerminalLog.recordOk(
                                category = TerminalCategory.LLM,
                                stage = "FIRST_AUDIO",
                                component = "LiveVoiceController.handleServerMessage",
                                message = "First audio frame: speechEndToReqMs=$lastSpeechEndToReqMs reqToFirstAudioMs=$reqToAudioMs speechEndToFirstAudioMs=$speechEndToAudioMs setupToFirstAudioMs=$setupToAudioMs bytes=${decoded.size}"
                            )
                        }
                        enqueuePcmAudio(decoded)
                    }
                }
            }

            if (filteredThoughtPartsCount > 0) {
                JarvisTerminalLog.recordOk(
                    category = TerminalCategory.LLM,
                    stage = LiveThoughtFilter.STAGE_THOUGHT_FILTERED,
                    component = "LiveVoiceController.handleServerMessage",
                    message = "filteredCount=$filteredThoughtPartsCount"
                )
            }

            if (serverContent.optBoolean("turnComplete", false)) {
                stallWatchdogSeq.incrementAndGet()
                val hadAudio = turnHadAudioOutput.getAndSet(false)
                val hadInput = turnHadInputTranscript.getAndSet(false)
                val wasInterrupted = turnInterrupted.getAndSet(false)
                val startedAt = turnStartedAtMs.getAndSet(0L)
                val turnDurationMs = if (startedAt > 0L) (System.currentTimeMillis() - startedAt).coerceAtLeast(0L) else -1L
                val writtenBytes = turnAudioBytesWritten.get()
                turnCompleteForAudio.set(true)
                turnFirstTokenLogged.set(false)
                turnFirstAudioLogged.set(false)
                speechEndLoggedForBurst.set(false)
                flushRemainingUserTranscript()
                val rawReply = synchronized(transcriptLock) {
                    val text = pendingOutputTranscript.toString().trim()
                    pendingOutputTranscript.clear()
                    text
                }
                val finalFiltered = LiveThoughtFilter.filterResponseText(rawReply)
                if (finalFiltered.filteredCount > 0) {
                    JarvisTerminalLog.recordOk(
                        category = TerminalCategory.LLM,
                        stage = LiveThoughtFilter.STAGE_THOUGHT_FILTERED,
                        component = "LiveVoiceController.handleServerMessage",
                        message = "filteredCount=${finalFiltered.filteredCount} turnComplete=true"
                    )
                }
                val hadToolCall = toolCallCountInTurn.getAndSet(0) > 0
                val rawVerifiedReply = finalFiltered.cleanedText
                val reply = if (!hadToolCall &&
                    rawVerifiedReply.isNotEmpty() &&
                    com.example.music.MusicPlaybackGuard.isPlayClaimWithoutTool(rawVerifiedReply)
                ) {
                    com.example.music.MusicPlaybackGuard.logNoToolCall("LiveVoiceController.handleServerMessage")
                    com.example.music.MusicPlaybackGuard.sanitizeUnverifiedPlayClaim(
                        rawVerifiedReply,
                        com.example.music.MusicPlaybackGuard.detectLanguageFromText(rawVerifiedReply)
                    )
                } else {
                    rawVerifiedReply
                }

                // v2.55 FIX 1: Log distinct TEXT_END, AUDIO_END, and TURN_COMPLETE signals
                val charsCount = maxOf(reply.length, turnTextCharsAccum.getAndSet(0))
                if (charsCount > 0 && !turnTextEndLogged.getAndSet(true)) {
                    LiveTurnCompletionGuard.logTextEnd(
                        turnComplete = true,
                        textChars = charsCount,
                        durationMs = turnDurationMs
                    )
                }
                if (hadAudio && !turnAudioEndLogged.getAndSet(true)) {
                    LiveTurnCompletionGuard.logAudioEnd(
                        turnComplete = true,
                        bytesWritten = writtenBytes,
                        durationMs = turnDurationMs,
                        component = "LiveVoiceController.handleServerMessage"
                    )
                }
                LiveTurnCompletionGuard.logTurnComplete(
                    hadAudio = hadAudio,
                    textChars = charsCount,
                    hadToolCall = hadToolCall,
                    durationMs = turnDurationMs,
                    filteredThoughts = finalFiltered.filteredCount + filteredThoughtPartsCount
                )
                turnAudioEndLogged.set(false)
                turnTextEndLogged.set(false)

                if (reply.isNotEmpty()) {
                    postToMain { onAssistantTurnComplete(reply) }
                } else if (hadAudio) {
                    JarvisTerminalLog.recordWarn(
                        category = TerminalCategory.LLM,
                        stage = LiveTranscriptReducer.STAGE_TRANSCRIPT_MISSING,
                        component = "LiveVoiceController.handleServerMessage",
                        message = "missing=output hadAudio=true hadInput=$hadInput"
                    )
                    postToMain { onTranscriptMissing("output") }
                }
                if (hadAudio && !hadInput && reply.isNotEmpty()) {
                    JarvisTerminalLog.recordWarn(
                        category = TerminalCategory.LLM,
                        stage = LiveTranscriptReducer.STAGE_TRANSCRIPT_MISSING,
                        component = "LiveVoiceController.handleServerMessage",
                        message = "missing=input hadAudio=true hadOutput=true"
                    )
                }

                // v2.55 FIX 1: Detect abruptly truncated responses and ask the model to finish
                val looksCutOff = !hadToolCall && LiveTurnCompletionGuard.looksIncomplete(
                    text = reply,
                    hadTurnComplete = true,
                    hadAudio = hadAudio,
                    interrupted = wasInterrupted
                )
                if (looksCutOff && turnContinuationAttempts.get() < LiveTurnCompletionGuard.MAX_CONTINUATION_ATTEMPTS) {
                    val attempt = turnContinuationAttempts.incrementAndGet()
                    LiveTurnCompletionGuard.logResponseIncomplete(
                        lengthChars = reply.length,
                        durationMs = turnDurationMs,
                        reason = "abrupt_end",
                        component = "LiveVoiceController.handleServerMessage"
                    )
                    val sent = sendContinuationPrompt(LiveTurnCompletionGuard.CONTINUE_PROMPT_BN)
                    LiveTurnCompletionGuard.logResponseContinue(
                        attempt = attempt,
                        sent = sent,
                        reason = "abrupt_end",
                        component = "LiveVoiceController.handleServerMessage"
                    )
                } else {
                    turnContinuationAttempts.set(0)
                    postToMain { onTurnCompleteSignal?.invoke() }
                }
            }
        } catch (e: Exception) {
            postToMain { onDiagnosticEvent("Live frame note: ${e.message}") }
        }
    }

    private fun beginModelTurnIfNeeded() {
        if (turnStartedAtMs.compareAndSet(0L, System.currentTimeMillis())) {
            turnCompleteForAudio.set(false)
            turnInterrupted.set(false)
            turnAudioEndLogged.set(false)
            turnTextEndLogged.set(false)
        }
    }

    private fun scheduleStallCheckIfAwaitingTurnComplete(sessionId: Int) {
        val seq = stallWatchdogSeq.incrementAndGet()
        thread(start = true, isDaemon = true, name = "LiveTurnStallCheck-$seq") {
            try {
                Thread.sleep(LiveTurnCompletionGuard.STALL_WAIT_BEFORE_CONTINUE_MS)
                if (stallWatchdogSeq.get() != seq) return@thread
                if (sessionSeq.get() != sessionId || !isRunning || !setupCompleted) return@thread
                if (turnCompleteForAudio.get() || turnInterrupted.get()) return@thread
                if (isModelSpeaking.get()) return@thread
                if (toolCallCountInTurn.get() > 0) return@thread
                val startedAt = turnStartedAtMs.get()
                if (startedAt <= 0L) return@thread
                val elapsedMs = (System.currentTimeMillis() - startedAt).coerceAtLeast(0L)
                val charsSoFar = synchronized(transcriptLock) { pendingOutputTranscript.length }
                    .coerceAtLeast(turnTextCharsAccum.get())
                if (charsSoFar > 0 && !turnTextEndLogged.getAndSet(true)) {
                    LiveTurnCompletionGuard.logTextEnd(
                        turnComplete = false,
                        textChars = charsSoFar,
                        durationMs = elapsedMs,
                        component = "LiveVoiceController.stallWatchdog"
                    )
                }
                if (turnContinuationAttempts.get() < LiveTurnCompletionGuard.MAX_CONTINUATION_ATTEMPTS) {
                    val attempt = turnContinuationAttempts.incrementAndGet()
                    LiveTurnCompletionGuard.logResponseIncomplete(
                        lengthChars = charsSoFar,
                        durationMs = elapsedMs,
                        reason = "missing_turn_complete",
                        component = "LiveVoiceController.stallWatchdog"
                    )
                    val sent = sendContinuationPrompt(LiveTurnCompletionGuard.CONTINUE_PROMPT_BN)
                    LiveTurnCompletionGuard.logResponseContinue(
                        attempt = attempt,
                        sent = sent,
                        reason = "missing_turn_complete",
                        component = "LiveVoiceController.stallWatchdog"
                    )
                }
            } catch (_: InterruptedException) {
            }
        }
    }

    /**
     * v2.55 FIX 1: Sends "কথাটা শেষ করো।" (clientContent) when the model paused without finishing.
     */
    fun sendContinuationPrompt(promptText: String = LiveTurnCompletionGuard.CONTINUE_PROMPT_BN): Boolean {
        if (!isRunning || !setupCompleted || silencedMode) return false
        val socket = synchronized(socketLock) { webSocket } ?: return false
        val payload = LiveTurnCompletionGuard.buildClientContentContinuePayload(promptText)
        return try {
            socket.send(payload.toString())
        } catch (_: Exception) {
            false
        }
    }

    private fun handleToolCallMessage(sessionId: Int, toolCallObj: JSONObject) {
        val functionCalls = toolCallObj.optJSONArray("functionCalls") ?: return
        for (i in 0 until functionCalls.length()) {
            val call = functionCalls.optJSONObject(i) ?: continue
            val callId = call.optString("id").trim()
            val fnName = call.optString("name").trim()
            val fnArgs = call.optJSONObject("args") ?: JSONObject()
            toolCallCountInTurn.incrementAndGet()
            val safeArgs = LocalMusicToolRegistry.formatToolCallArgsSummary(fnArgs)
            JarvisTerminalLog.recordOk(
                category = TerminalCategory.LLM,
                stage = LocalMusicToolRegistry.STAGE_TOOL_CALL,
                component = "LiveVoiceController.handleToolCall",
                message = "fn=$fnName id=${callId.ifBlank { "none" }} args=$safeArgs"
            )
            val handler = onToolCall
            val responded = AtomicBoolean(false)
            val responder: (String, String?) -> Unit = { result, spokenConfirmation ->
                if (responded.compareAndSet(false, true)) {
                    sendToolResponse(
                        sessionId = sessionId,
                        callId = callId,
                        name = fnName,
                        result = result,
                        spokenConfirmation = spokenConfirmation
                    )
                }
            }
            if (handler == null) {
                responder("error: no tool handler registered", null)
            } else {
                postToMain {
                    try {
                        handler.invoke(callId, fnName, fnArgs, responder)
                    } catch (t: Throwable) {
                        JarvisTerminalLog.recordFailure(
                            category = TerminalCategory.LLM,
                            stage = LocalMusicToolRegistry.STAGE_TOOL_CALL,
                            component = "LiveVoiceController.handleToolCall",
                            message = "Tool handler crashed fn=$fnName",
                            throwable = t
                        )
                        responder("error: ${t.javaClass.simpleName}: ${t.message ?: "failed"}", null)
                    }
                }
            }
        }
    }

    private fun sendToolResponse(
        sessionId: Int,
        callId: String,
        name: String,
        result: String,
        spokenConfirmation: String?
    ) {
        if (sessionSeq.get() != sessionId || !isRunning) {
            JarvisTerminalLog.recordWarn(
                category = TerminalCategory.LLM,
                stage = LocalMusicToolRegistry.STAGE_TOOL_RESPONSE,
                component = "LiveVoiceController.sendToolResponse",
                message = "Skipped response (session inactive) fn=$name result=$result"
            )
            return
        }
        val payload = LocalMusicToolRegistry.buildToolResponsePayload(
            callId = callId,
            name = name,
            result = result,
            spokenConfirmation = spokenConfirmation
        )
        val socket = synchronized(socketLock) { webSocket }
        val sent = try {
            socket?.send(payload.toString()) == true
        } catch (e: Exception) {
            JarvisTerminalLog.recordFailure(
                category = TerminalCategory.LLM,
                stage = LocalMusicToolRegistry.STAGE_TOOL_RESPONSE,
                component = "LiveVoiceController.sendToolResponse",
                message = "Failed sending toolResponse fn=$name result=$result",
                throwable = e
            )
            return
        }
        val status = when {
            !sent -> com.example.diagnostics.TerminalStatus.FAIL
            result.startsWith("error", ignoreCase = true) -> com.example.diagnostics.TerminalStatus.FAIL
            result.equals("not found", ignoreCase = true) -> com.example.diagnostics.TerminalStatus.WARN
            else -> com.example.diagnostics.TerminalStatus.OK
        }
        JarvisTerminalLog.record(
            category = TerminalCategory.LLM,
            stage = LocalMusicToolRegistry.STAGE_TOOL_RESPONSE,
            status = status,
            component = "LiveVoiceController.sendToolResponse",
            message = "fn=$name sent=$sent result=$result"
        )
        if (sent && !result.startsWith("error", ignoreCase = true) && !result.equals("not found", ignoreCase = true)) {
            JarvisTerminalLog.recordOk(
                category = TerminalCategory.LLM,
                stage = LocalMusicToolRegistry.STAGE_TOOLS_ACTIVE,
                component = "LiveVoiceController.sendToolResponse",
                message = "TOOLS_ACTIVE fn=$name"
            )
        }
    }

    private fun flushRemainingUserTranscript() {
        val spoken = synchronized(transcriptLock) {
            val text = pendingInputTranscript.toString().trim()
            pendingInputTranscript.clear()
            text
        }
        if (spoken.isNotEmpty()) {
            val normalized = BengaliCommandDictionary.normalizeTranscriptForAssistant(spoken)
            postToMain { onUserTranscript(normalized) }
        }
    }

    private fun playReadyChime() {
        thread(start = true, isDaemon = true, name = "LiveReadyTone") {
            var toneGen: ToneGenerator? = null
            try {
                toneGen = ToneGenerator(AudioManager.STREAM_MUSIC, 65)
                toneGen.startTone(ToneGenerator.TONE_PROP_BEEP2, 65)
                Thread.sleep(90)
            } catch (_: Exception) {
            } finally {
                try {
                    toneGen?.release()
                } catch (_: Exception) {
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startAudioCapture(sessionId: Int) {
        if (audioRecord != null || !isRunning || sessionSeq.get() != sessionId) return
        MicOwnershipManager.acquireExclusive(MIC_OWNER_ID, settleDelayMs = 95L)
        if (!isRunning || sessionSeq.get() != sessionId) {
            MicOwnershipManager.release(MIC_OWNER_ID)
            return
        }

        val wantEchoAndNoise = noiseSuppressionEnabled || bargeInEnabled
        val preferredSources = if (wantEchoAndNoise) {
            listOf(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                MediaRecorder.AudioSource.MIC
            )
        } else {
            listOf(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                MediaRecorder.AudioSource.MIC,
                MediaRecorder.AudioSource.VOICE_COMMUNICATION
            )
        }
        openAndStartCapture(sessionId, preferredSources, allowFallbackRetry = true)
    }

    @SuppressLint("MissingPermission")
    private fun openAndStartCapture(
        sessionId: Int,
        sources: List<Int>,
        allowFallbackRetry: Boolean
    ) {
        if (audioRecord != null || !isRunning || sessionSeq.get() != sessionId) return
        val sampleRate = INPUT_SAMPLE_RATE_HZ
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(CHUNK_BYTES * 2)

        var chosenSource = -1
        var recorder: AudioRecord? = null
        for (source in sources) {
            try {
                val candidate = AudioRecord(
                    source,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuf
                )
                if (candidate.state == AudioRecord.STATE_INITIALIZED) {
                    recorder = candidate
                    chosenSource = source
                    break
                } else {
                    candidate.release()
                }
            } catch (_: Exception) {
            }
        }

        if (recorder == null || recorder.state != AudioRecord.STATE_INITIALIZED) {
            try {
                recorder?.release()
            } catch (_: Exception) {
            }
            MicOwnershipManager.release(MIC_OWNER_ID)
            if (sessionSeq.get() == sessionId && isRunning) {
                stopSession(notifyEnded = false)
                postToMain {
                    onDiagnosticEvent("AudioRecord init failed (mic busy or denied)")
                    onFallbackToOffline("Microphone stream unavailable; switching to standard voice.")
                }
            }
            return
        }

        // Attach hardware AEC/NS when Noise Handling or Barge-In is ON so Jarvis ignores its own voice
        if (noiseSuppressionEnabled || bargeInEnabled) {
            try {
                if (AcousticEchoCanceler.isAvailable()) {
                    echoCanceler = AcousticEchoCanceler.create(recorder.audioSessionId)?.apply {
                        enabled = true
                    }
                }
            } catch (_: Exception) {
            }
            try {
                if (NoiseSuppressor.isAvailable()) {
                    noiseSuppressor = NoiseSuppressor.create(recorder.audioSessionId)?.apply {
                        enabled = true
                    }
                }
            } catch (_: Exception) {
            }
        }

        if (sessionSeq.get() != sessionId || !isRunning) {
            try {
                echoCanceler?.release()
            } catch (_: Exception) {
            }
            echoCanceler = null
            try {
                noiseSuppressor?.release()
            } catch (_: Exception) {
            }
            noiseSuppressor = null
            try {
                recorder.release()
            } catch (_: Exception) {
            }
            MicOwnershipManager.release(MIC_OWNER_ID)
            return
        }

        audioRecord = recorder
        MicOwnershipManager.registerActiveHandle(
            ownerId = MIC_OWNER_ID,
            closeAudioRecord = {
                val r = audioRecord
                audioRecord = null
                if (r != null) {
                    try {
                        if (r.recordingState == AudioRecord.RECORDSTATE_RECORDING) r.stop()
                    } catch (_: Throwable) {
                    }
                    try {
                        r.release()
                    } catch (_: Throwable) {
                    }
                }
            },
            threadProvider = { recordThread }
        )
        try {
            recorder.startRecording()
        } catch (e: Exception) {
            cleanupAudio()
            if (sessionSeq.get() == sessionId) {
                isRunning = false
                postToMain {
                    onDiagnosticEvent("AudioRecord start failed: ${e.message}")
                    onFallbackToOffline("Microphone start failed; using standard voice.")
                }
            }
            return
        }

        recordThread = thread(start = true, name = "LiveVoiceAudioRecord") {
            try {
                Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            } catch (_: Exception) {
            }
            val buffer = ByteArray(CHUNK_BYTES) // 20ms PCM16 mono chunks @ 16kHz
            var startupChunks = 0
            var maxStartupAmp = 0f
            var deadMicDetected = false
            var lastErrorRead = 0

            try {
                while (isRunning &&
                    sessionSeq.get() == sessionId &&
                    recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING
                ) {
                    val read = recorder.read(buffer, 0, buffer.size)
                    if (!isRunning || sessionSeq.get() != sessionId) break
                    if (read > 0) {
                        val now = System.currentTimeMillis()
                        val amplitude = computeNormalizedRms(buffer, read)
                        if (startupChunks < 100) {
                            startupChunks++
                            if (amplitude > maxStartupAmp) maxStartupAmp = amplitude
                            if (startupChunks == 100 && maxStartupAmp == 0f) {
                                deadMicDetected = true
                                break
                            }
                        }

                        if (now - lastAmplitudePostedAtMs >= 40L) {
                            lastAmplitudePostedAtMs = now
                            postToMain {
                                if (isRunning && sessionSeq.get() == sessionId) {
                                    onAmplitudeChanged(amplitude)
                                }
                            }
                        }

                        val chunk = buffer.copyOf(read)
                        val verifier = speakerVerifier
                        val aiSpeakingNow = isModelSpeaking.get() ||
                            (System.currentTimeMillis() - lastAudioEnqueuedAtMs < 400L)
                        if (aiSpeakingNow && !bargeInEnabled) {
                            // Barge-in turned OFF: ignore mic input while Jarvis speaks so it won't stop
                            synchronized(gateLock) {
                                preRollFrames.clear()
                                pendingTurnFrames.clear()
                                verifyPcmStream.reset()
                                gateState = GateState.IDLE_SILENCE
                            }
                            resetBargeInBuffer()
                        } else if (aiSpeakingNow && bargeInEnabled) {
                            val policy = CrowdModeBargeInPolicy.evaluate(
                                crowdModeEnabled = crowdModeEnabled,
                                speakerLockActive = verifier?.shouldGateSpeech() == true
                            )
                            if (policy.pauseVoiceCheckWhileSpeaking || verifier == null) {
                                // Crowd Mode ON (or voice lock inactive): pause voice-check while speaking
                                // and enforce CrowdModeBargeInPolicy RMS/VAD thresholds.
                                synchronized(gateLock) {
                                    preRollFrames.clear()
                                    pendingTurnFrames.clear()
                                    verifyPcmStream.reset()
                                    gateState = GateState.IDLE_SILENCE
                                }
                                handleSpeakingBargeInChunk(sessionId, chunk, policy)
                            } else {
                                // Crowd Mode OFF with voice lock active: verify owner voiceprint before interrupting
                                resetBargeInBuffer()
                                handleGatedAudioChunk(sessionId, verifier, chunk)
                            }
                        } else if (verifier?.shouldGateSpeech() == true) {
                            resetBargeInBuffer()
                            handleGatedAudioChunk(sessionId, verifier, chunk)
                        } else {
                            resetBargeInBuffer()
                            if (verifier != null) {
                                synchronized(gateLock) {
                                    recentUnverifiedRing.addLast(chunk)
                                    while (recentUnverifiedRing.size > 150) {
                                        recentUnverifiedRing.removeFirst()
                                    }
                                }
                            }
                            sendAudioChunkToSocket(chunk)
                        }
                    } else if (read < 0) {
                        lastErrorRead = read
                        deadMicDetected = true
                        break
                    } else {
                        startupChunks++
                        if (startupChunks >= 100 && maxStartupAmp == 0f) {
                            deadMicDetected = true
                            break
                        }
                    }
                }
            } catch (_: Throwable) {
            }

            if (deadMicDetected && isRunning && sessionSeq.get() == sessionId) {
                try {
                    if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) recorder.stop()
                } catch (_: Exception) {
                }
                try {
                    echoCanceler?.release()
                } catch (_: Exception) {
                }
                echoCanceler = null
                try {
                    noiseSuppressor?.release()
                } catch (_: Exception) {
                }
                noiseSuppressor = null
                try {
                    recorder.release()
                } catch (_: Exception) {
                }
                if (audioRecord === recorder) {
                    audioRecord = null
                }

                if (allowFallbackRetry && chosenSource != MediaRecorder.AudioSource.MIC) {
                    postToMain { onDiagnosticEvent("Mic source returned 0 signal — retrying MIC source") }
                    audioLifecycleExecutor.execute {
                        if (isRunning && sessionSeq.get() == sessionId) {
                            openAndStartCapture(
                                sessionId = sessionId,
                                sources = listOf(MediaRecorder.AudioSource.MIC),
                                allowFallbackRetry = false
                            )
                        }
                    }
                } else {
                    stopSession(notifyEnded = false)
                    postToMain {
                        val reason = if (lastErrorRead < 0) {
                            "Live microphone read error ($lastErrorRead) — switching to standard voice."
                        } else {
                            "Live microphone delivered 0 audio signal — switching to standard voice."
                        }
                        onDiagnosticEvent(reason)
                        onFallbackToOffline(reason)
                    }
                }
            }
        }
    }

    private fun logFirstTokenIfNeeded(source: String) {
        if (!turnFirstTokenLogged.compareAndSet(false, true)) return
        val now = System.currentTimeMillis()
        val reqToTokenMs = if (lastRequestSentAtMs > 0L) (now - lastRequestSentAtMs).coerceAtLeast(0L) else -1L
        val speechEndToTokenMs = if (lastSpeechEndAtMs > 0L) (now - lastSpeechEndAtMs).coerceAtLeast(0L) else -1L
        JarvisTerminalLog.recordOk(
            category = TerminalCategory.LLM,
            stage = "FIRST_TOKEN",
            component = "LiveVoiceController.handleServerMessage",
            message = "First response token ($source): speechEndToReqMs=$lastSpeechEndToReqMs reqToFirstTokenMs=$reqToTokenMs speechEndToFirstTokenMs=$speechEndToTokenMs"
        )
    }

    private fun sendAudioChunkToSocket(chunk: ByteArray) {
        if (audioSendStopped.get() || !isRunning || !setupCompleted || chunk.isEmpty()) return
        val now = System.currentTimeMillis()
        val rms = SpeakerFeatureExtractor.computeRmsPcm16(chunk, chunk.size)
        if (rms >= SPEECH_CONTINUE_RMS) {
            userSpeechActive = true
            lastSpeechDetectedAtMs = now
            speechEndLoggedForBurst.set(false)
        } else if (userSpeechActive && lastSpeechDetectedAtMs > 0L && (now - lastSpeechDetectedAtMs) >= 320L) {
            userSpeechActive = false
            lastSpeechEndAtMs = lastSpeechDetectedAtMs
            val speechEndToReqMs = (now - lastSpeechEndAtMs).coerceAtLeast(0L)
            lastSpeechEndToReqMs = speechEndToReqMs
            if (speechEndLoggedForBurst.compareAndSet(false, true)) {
                JarvisTerminalLog.recordOk(
                    category = TerminalCategory.LLM,
                    stage = "SPEECH_END_TO_REQ",
                    component = "LiveVoiceController.sendAudioChunkToSocket",
                    message = "Speech end -> request sent: speechEndToReqMs=${speechEndToReqMs}ms chunkBytes=${chunk.size}"
                )
            }
        }

        val b64 = Base64.encodeToString(chunk, Base64.NO_WRAP)
        if (audioSendStopped.get() || !isRunning) return
        val socket = synchronized(socketLock) { webSocket } ?: return
        try {
            val sent = socket.send(
                """{"realtimeInput":{"mediaChunks":[{"mimeType":"$INPUT_AUDIO_MIME_TYPE","data":"$b64"}]}}"""
            )
            if (sent) {
                lastRequestSentAtMs = now
                if (firstChunkSentLogged.compareAndSet(false, true)) {
                    val setupToChunkMs = if (setupCompletedAtMs > 0L) (now - setupCompletedAtMs).coerceAtLeast(0L) else -1L
                    JarvisTerminalLog.recordOk(
                        category = TerminalCategory.LLM,
                        stage = "FIRST_CHUNK_SENT",
                        component = "LiveVoiceController.sendAudioChunkToSocket",
                        message = "First 20ms mic chunk sent (no batching): chunkBytes=${chunk.size} setupToFirstChunkMs=${setupToChunkMs}ms"
                    )
                }
            }
        } catch (_: Exception) {
        }
    }

    /**
     * Monitors user audio while Jarvis is speaking with on-device voice-check temporarily paused.
     * Relies on hardware AEC + NoiseSuppressor, a 250ms speaker-onset echo guard, and an
     * echo-safe RMS/VAD threshold so Jarvis never self-interrupts on its own speaker output.
     * When clear user speech is detected, playback stops immediately, pending output transcript
     * is cleared, [onBargeInTriggered] is posted, and buffered opening frames stream through.
     */
    private fun handleSpeakingBargeInChunk(
        sessionId: Int,
        chunk: ByteArray,
        policy: CrowdModeBargeInConfig
    ) {
        if (!isRunning || sessionSeq.get() != sessionId) return
        val now = System.currentTimeMillis()
        if (now - lastPlaybackStartedAtMs < policy.echoGuardMs) {
            return
        }
        val rms = SpeakerFeatureExtractor.computeRmsPcm16(chunk, chunk.size)
        var triggerFrames: List<ByteArray>? = null
        var candidateBytes: ByteArray? = null

        synchronized(bargeInLock) {
            if (!bargeInActive) {
                bargeInPreRoll.addLast(chunk)
                while (bargeInPreRoll.size > BARGE_IN_PRE_ROLL_CHUNKS) {
                    bargeInPreRoll.removeFirst()
                }
                if (rms >= policy.onsetRms) {
                    bargeInActive = true
                    bargeInQuietChunks = 0
                    bargeInSpeechFrames.clear()
                    bargeInSpeechStream.reset()
                    for (pre in bargeInPreRoll) {
                        bargeInSpeechFrames.add(pre)
                        bargeInSpeechStream.write(pre)
                    }
                    bargeInPreRoll.clear()
                }
            } else {
                bargeInSpeechFrames.add(chunk)
                bargeInSpeechStream.write(chunk)
                bargeInQuietChunks = if (rms >= policy.continueRms) 0 else bargeInQuietChunks + 1

                if (bargeInQuietChunks >= BARGE_IN_DROP_SILENCE_CHUNKS &&
                    bargeInSpeechStream.size() < policy.minCheckBytes
                ) {
                    bargeInActive = false
                    bargeInQuietChunks = 0
                    bargeInSpeechFrames.clear()
                    bargeInSpeechStream.reset()
                } else if (bargeInSpeechStream.size() >= policy.checkWindowBytes ||
                    (bargeInQuietChunks >= BARGE_IN_DROP_SILENCE_CHUNKS &&
                        bargeInSpeechStream.size() >= policy.minCheckBytes)
                ) {
                    candidateBytes = bargeInSpeechStream.toByteArray()
                    triggerFrames = bargeInSpeechFrames.toList()
                    bargeInActive = false
                    bargeInQuietChunks = 0
                    bargeInSpeechFrames.clear()
                    bargeInSpeechStream.reset()
                    bargeInPreRoll.clear()
                }
            }
        }

        val pcm = candidateBytes ?: return
        val floats = SpeakerFeatureExtractor.pcm16ToFloatArray(pcm)
        val vad = SpeakerFeatureExtractor.analyzeVoiceActivity(floats)
        if (vad.hasClearSpeech && vad.meanActiveRms >= policy.minActiveVadRms) {
            flushAudioPlayback()
            lastAudioEnqueuedAtMs = 0L
            synchronized(transcriptLock) {
                pendingOutputTranscript.clear()
            }
            synchronized(gateLock) {
                gateState = GateState.IDLE_SILENCE
                quietChunkStreak = 0
            }
            postToMain {
                if (isRunning && sessionSeq.get() == sessionId) {
                    val modeLabel = if (policy.crowdModeEnabled) "Crowd Mode ON" else "voice lock off"
                    onDiagnosticEvent("Live barge-in triggered ($modeLabel, voice-check paused)")
                    onBargeInTriggered?.invoke()
                }
            }
            triggerFrames?.forEach { sendAudioChunkToSocket(it) }
        }
    }

    /**
     * Buffers speech onset + 300ms pre-roll frames so an on-device speaker embedding (~0.75s speech)
     * can be verified via cosine similarity before any audio reaches Gemini Live.
     * Unverified voices are silently dropped.
     */
    private fun handleGatedAudioChunk(
        sessionId: Int,
        verifier: SpeakerVerificationCoordinator,
        chunk: ByteArray
    ) {
        val rms = SpeakerFeatureExtractor.computeRmsPcm16(chunk, chunk.size)
        val isAiAudible = isModelSpeaking.get() ||
            (System.currentTimeMillis() - lastAudioEnqueuedAtMs < 650L)
        var bytesToVerify: ByteArray? = null
        var chunksToStreamNow: List<ByteArray>? = null

        synchronized(gateLock) {
            if (gateState == GateState.IDLE_SILENCE && !isAiAudible && rms < 0.025f) {
                ambientNoiseRms = (ambientNoiseRms * 0.96f + rms * 0.04f).coerceIn(0.001f, 0.015f)
            }
            val dynamicOnset = kotlin.math.max(SPEECH_ONSET_RMS, ambientNoiseRms * 2.3f).coerceAtMost(0.024f)
            val onsetThreshold = if (isAiAudible) kotlin.math.max(0.028f, dynamicOnset * 2.2f) else dynamicOnset
            val isSpeech = rms >= onsetThreshold
            val isContinuation = rms >= SPEECH_CONTINUE_RMS

            when (gateState) {
                GateState.IDLE_SILENCE -> {
                    preRollFrames.addLast(chunk)
                    while (preRollFrames.size > PRE_ROLL_CHUNKS) {
                        preRollFrames.removeFirst()
                    }
                    if (isSpeech) {
                        gateState = GateState.BUFFERING_FOR_VERIFY
                        pendingTurnFrames.clear()
                        verifyPcmStream.reset()
                        for (pre in preRollFrames) {
                            pendingTurnFrames.add(pre)
                            verifyPcmStream.write(pre)
                        }
                        preRollFrames.clear()
                        quietChunkStreak = 0
                    }
                }

                GateState.BUFFERING_FOR_VERIFY -> {
                    pendingTurnFrames.add(chunk)
                    verifyPcmStream.write(chunk)
                    quietChunkStreak = if (isContinuation) 0 else quietChunkStreak + 1
                    val targetVerifyBytes = if (isAiAudible && bargeInEnabled) {
                        BARGE_IN_VERIFY_WINDOW_BYTES
                    } else {
                        VERIFY_WINDOW_BYTES
                    }
                    if (verifyPcmStream.size() >= targetVerifyBytes) {
                        gateState = GateState.VERIFYING_IN_FLIGHT
                        bytesToVerify = verifyPcmStream.toByteArray()
                        verifyPcmStream.reset()
                    } else if (quietChunkStreak >= SILENCE_RESET_CHUNKS) {
                        if (verifyPcmStream.size() >= MIN_SHORT_VERIFY_BYTES) {
                            // Short word/phrase completed -> verify instead of dropping silently
                            gateState = GateState.VERIFYING_IN_FLIGHT
                            bytesToVerify = verifyPcmStream.toByteArray()
                            verifyPcmStream.reset()
                        } else {
                            gateState = GateState.IDLE_SILENCE
                            pendingTurnFrames.clear()
                            verifyPcmStream.reset()
                            quietChunkStreak = 0
                        }
                    }
                }

                GateState.VERIFYING_IN_FLIGHT -> {
                    // Keep buffering chronologically while ONNX inference (~40ms) finishes
                    if (pendingTurnFrames.size < MAX_BUFFERED_CHUNKS) {
                        pendingTurnFrames.add(chunk)
                    }
                }

                GateState.VERIFIED_STREAMING -> {
                    chunksToStreamNow = listOf(chunk)
                    if (isContinuation) {
                        quietChunkStreak = 0
                    } else {
                        quietChunkStreak++
                        if (quietChunkStreak >= SILENCE_END_TURN_CHUNKS) {
                            gateState = GateState.IDLE_SILENCE
                            quietChunkStreak = 0
                        }
                    }
                }

                GateState.REJECTED_WAIT_SILENCE -> {
                    if (isContinuation) {
                        quietChunkStreak = 0
                    } else {
                        quietChunkStreak++
                        if (quietChunkStreak >= SILENCE_RESET_CHUNKS) {
                            gateState = GateState.IDLE_SILENCE
                            quietChunkStreak = 0
                        }
                    }
                }
            }
        }

        chunksToStreamNow?.forEach { sendAudioChunkToSocket(it) }

        val payload = bytesToVerify
        if (payload != null) {
            verificationExecutor.execute {
                if (!isRunning || sessionSeq.get() != sessionId) return@execute
                val floats = SpeakerFeatureExtractor.pcm16ToFloatArray(payload)
                val eval = verifier.evaluateWithOutcome(
                    samples = floats,
                    allowAdaptiveLearning = true,
                    isAssistantSpeaking = isModelSpeaking.get()
                )
                val flushBatch: List<ByteArray>? = synchronized(gateLock) {
                    if (!isRunning || sessionSeq.get() != sessionId) {
                        pendingTurnFrames.clear()
                        gateState = GateState.IDLE_SILENCE
                        null
                    } else when (eval.status) {
                        SpeakerEvalStatus.MATCHED -> {
                            lastVerifiedEvalScore = eval.score
                            gateState = GateState.VERIFIED_STREAMING
                            quietChunkStreak = 0
                            if (verifier.shouldCaptureForAutoEnrollment()) {
                                val framesCopy = pendingTurnFrames.toList()
                                recentUnverifiedRing.clear()
                                for (f in framesCopy) {
                                    recentUnverifiedRing.addLast(f)
                                    while (recentUnverifiedRing.size > 150) {
                                        recentUnverifiedRing.removeFirst()
                                    }
                                }
                            }
                            // Voiceprint matched while Jarvis is speaking -> cut playback immediately (~<100ms)
                            if (bargeInEnabled && isModelSpeaking.get()) {
                                flushAudioPlayback()
                                synchronized(transcriptLock) {
                                    pendingOutputTranscript.clear()
                                }
                            }
                            pendingTurnFrames.toList().also { pendingTurnFrames.clear() }
                        }
                        SpeakerEvalStatus.SILENCE_NO_SPEECH,
                        SpeakerEvalStatus.ERROR -> {
                            gateState = GateState.IDLE_SILENCE
                            quietChunkStreak = 0
                            pendingTurnFrames.clear()
                            null
                        }
                        SpeakerEvalStatus.REJECTED_STRANGER -> {
                            lastVerifiedEvalScore = null
                            // Clear all buffers immediately so odd sounds ("আং"/"উং") do not block subsequent normal speech
                            preRollFrames.clear()
                            verifyPcmStream.reset()
                            pendingTurnFrames.clear()
                            gateState = GateState.REJECTED_WAIT_SILENCE
                            quietChunkStreak = 0
                            null
                        }
                    }
                }
                postToMain {
                    when (eval.status) {
                        SpeakerEvalStatus.MATCHED -> {
                            eval.score?.let { sc ->
                                onSpeakerMatched?.invoke(sc)
                                val note = if (eval.adaptationApplied) {
                                    String.format(java.util.Locale.US, "Speaker matched (%.2f) • Adapted", sc)
                                } else {
                                    String.format(java.util.Locale.US, "Speaker matched (%.2f)", sc)
                                }
                                onDiagnosticEvent(note)
                            }
                        }
                        SpeakerEvalStatus.REJECTED_STRANGER -> {
                            onStrangerRejected?.invoke(eval.score ?: 0f, eval.threshold)
                        }
                        SpeakerEvalStatus.SILENCE_NO_SPEECH -> {
                            // Silence/noise never triggers stranger alerts or warning text
                        }
                        SpeakerEvalStatus.ERROR -> {
                            eval.errorMessage?.let { onDiagnosticEvent(it) }
                        }
                    }
                }
                flushBatch?.forEach { frame -> sendAudioChunkToSocket(frame) }
            }
        }
    }

    private fun initAudioPlayback(sessionId: Int) {
        if (audioTrack != null || !isRunning || sessionSeq.get() != sessionId) return

        // Keep MODE_NORMAL + USAGE_MEDIA so speaker output is never trapped in the call earpiece
        try {
            val am = context?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            if (am != null) {
                if (previousAudioMode == null) {
                    previousAudioMode = am.mode
                }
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

        val sampleRate = OUTPUT_SAMPLE_RATE_HZ
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        // v2.29: Larger 4x steady playback buffer prevents tiny gaps/underruns.
        val bufferBytes = (minBuf * 4).coerceAtLeast(19200)

        fun createAudioTrack(lowLatency: Boolean): AudioTrack {
            val builder = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(bufferBytes)
                .setTransferMode(AudioTrack.MODE_STREAM)
            if (lowLatency && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                builder.setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            }
            return builder.build().also { it.play() }
        }

        val track = try {
            createAudioTrack(lowLatency = true)
        } catch (_: Exception) {
            try {
                createAudioTrack(lowLatency = false)
            } catch (e: Exception) {
                postToMain { onDiagnosticEvent("AudioTrack init failed: ${e.message ?: "error"}") }
                null
            }
        } ?: return

        if (!isRunning || sessionSeq.get() != sessionId) {
            try {
                track.stop()
            } catch (_: Exception) {
            }
            try {
                track.release()
            } catch (_: Exception) {
            }
            return
        }

        synchronized(audioTrackLock) {
            audioTrack = track
        }
        playbackQueue.clear()

        playbackThread = thread(start = true, name = "LiveVoiceAudioTrack") {
            try {
                Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            } catch (_: Exception) {
            }
            var writeErrorLogged = false
            var prebuffering = true
            val prebufferTargetBytes = 5760 // ~120ms cushion at 24kHz PCM16 mono
            val stagedChunks = ArrayList<ByteArray>(4)
            var stagedBytes = 0
            try {
                while (isRunning && sessionSeq.get() == sessionId) {
                    val chunk = playbackQueue.poll(80, TimeUnit.MILLISECONDS)
                    if (chunk == null) {
                        if (prebuffering && stagedBytes > 0) {
                            prebuffering = false
                            for (buffered in stagedChunks) {
                                writePcmChunkToTrack(track, buffered, sessionId) { err ->
                                    if (!writeErrorLogged) {
                                        writeErrorLogged = true
                                        postToMain { onDiagnosticEvent("AudioTrack write returned $err") }
                                    }
                                }
                            }
                            stagedChunks.clear()
                            stagedBytes = 0
                        }
                        if (isModelSpeaking.get() &&
                            System.currentTimeMillis() - lastAudioEnqueuedAtMs > 550L
                        ) {
                            prebuffering = true
                            val isTurnDone = turnCompleteForAudio.get()
                            val startedAt = turnStartedAtMs.get()
                            val elapsedMs = if (startedAt > 0L) (System.currentTimeMillis() - startedAt).coerceAtLeast(0L) else -1L
                            if (!turnAudioEndLogged.getAndSet(true)) {
                                LiveTurnCompletionGuard.logAudioEnd(
                                    turnComplete = isTurnDone,
                                    bytesWritten = turnAudioBytesWritten.get(),
                                    durationMs = elapsedMs,
                                    component = "LiveVoiceController.playbackLoop"
                                )
                            }
                            if (!isTurnDone && !turnInterrupted.get()) {
                                // v2.55 FIX 1: Audio paused without turnComplete — keep waiting & check for stall.
                                scheduleStallCheckIfAwaitingTurnComplete(sessionId)
                            }
                            postToMain {
                                if (isRunning && sessionSeq.get() == sessionId) {
                                    onAssistantAudioProgress(if (isTurnDone) 1f else 0.95f)
                                }
                            }
                            updateModelSpeaking(false)
                        }
                        continue
                    }
                    // Empty sentinel wakes the loop immediately when stopping
                    if (chunk.isEmpty() || !isRunning || sessionSeq.get() != sessionId) break

                    if (prebuffering) {
                        stagedChunks.add(chunk)
                        stagedBytes += chunk.size
                        if (stagedBytes < prebufferTargetBytes) {
                            continue
                        }
                        prebuffering = false
                        for (buffered in stagedChunks) {
                            writePcmChunkToTrack(track, buffered, sessionId) { err ->
                                if (!writeErrorLogged) {
                                    writeErrorLogged = true
                                    postToMain { onDiagnosticEvent("AudioTrack write returned $err") }
                                }
                            }
                        }
                        stagedChunks.clear()
                        stagedBytes = 0
                        continue
                    }

                    writePcmChunkToTrack(track, chunk, sessionId) { err ->
                        if (!writeErrorLogged) {
                            writeErrorLogged = true
                            postToMain { onDiagnosticEvent("AudioTrack write returned $err") }
                        }
                    }
                }
            } catch (_: InterruptedException) {
            } catch (_: Throwable) {
            }
        }
    }

    private fun writePcmChunkToTrack(
        track: AudioTrack,
        chunk: ByteArray,
        sessionId: Int,
        onErrorCode: (Int) -> Unit
    ) {
        var offset = 0
        val playAmp = computeNormalizedRms(chunk, chunk.size)
        val nowPlay = System.currentTimeMillis()
        if (playAmp > 0.01f && nowPlay - lastAmplitudePostedAtMs >= 45L) {
            lastAmplitudePostedAtMs = nowPlay
            postToMain {
                if (isRunning && sessionSeq.get() == sessionId) {
                    onAmplitudeChanged(playAmp)
                }
            }
        }
        while (offset < chunk.size && isRunning && sessionSeq.get() == sessionId) {
            val written = synchronized(audioTrackLock) {
                if (!isRunning || audioTrack !== track) {
                    -1
                } else {
                    track.write(chunk, offset, chunk.size - offset)
                }
            }
            if (written < 0 && isRunning && sessionSeq.get() == sessionId) {
                onErrorCode(written)
            }
            if (written <= 0) break
            offset += written
            val totalWritten = turnAudioBytesWritten.addAndGet(written.toLong())
            val nowProgress = System.currentTimeMillis()
            val prevProgressAt = lastAudioProgressPostedAtMs.get()
            if (nowProgress - prevProgressAt >= 65L && lastAudioProgressPostedAtMs.compareAndSet(prevProgressAt, nowProgress)) {
                val enqueued = turnAudioBytesEnqueued.get().coerceAtLeast(1L)
                val rawRatio = (totalWritten.toFloat() / enqueued.toFloat()).coerceIn(0f, 1f)
                val displayRatio = if (turnCompleteForAudio.get()) rawRatio else rawRatio.coerceAtMost(0.95f)
                postToMain {
                    if (isRunning && sessionSeq.get() == sessionId) {
                        onAssistantAudioProgress(displayRatio)
                    }
                }
            }
        }
    }

    private fun enqueuePcmAudio(bytes: ByteArray) {
        if (isRunning && !silencedMode && bytes.isNotEmpty()) {
            if (turnCompleteForAudio.compareAndSet(true, false) || !isModelSpeaking.get()) {
                turnAudioBytesEnqueued.set(0L)
                turnAudioBytesWritten.set(0L)
                lastAudioProgressPostedAtMs.set(0L)
            }
            turnAudioBytesEnqueued.addAndGet(bytes.size.toLong())
            lastAudioEnqueuedAtMs = System.currentTimeMillis()
            updateModelSpeaking(true)
            playbackQueue.offer(bytes)
        }
    }

    private fun flushAudioPlayback() {
        turnAudioBytesEnqueued.set(0L)
        turnAudioBytesWritten.set(0L)
        turnCompleteForAudio.set(false)
        postToMain { onAssistantAudioProgress(1f) }
        updateModelSpeaking(false)
        playbackQueue.clear()
        synchronized(audioTrackLock) {
            try {
                audioTrack?.let { track ->
                    if (track.state == AudioTrack.STATE_INITIALIZED) {
                        track.pause()
                        track.flush()
                        if (isRunning) {
                            track.play()
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun computeNormalizedRms(pcm: ByteArray, length: Int): Float {
        var sum = 0.0
        var samples = 0
        var i = 0
        while (i + 1 < length) {
            val sample = ((pcm[i + 1].toInt() shl 8) or (pcm[i].toInt() and 0xFF)).toShort()
            sum += sample * sample
            samples++
            i += 2
        }
        if (samples == 0) return 0f
        val rms = sqrt(sum / samples)
        val norm = (rms / 8000.0).toFloat()
        return if (norm.isFinite()) norm.coerceIn(0f, 1f) else 0f
    }

    fun stopSession(notifyEnded: Boolean = true) {
        val wasRunning = isRunning || setupCompleted || synchronized(socketLock) { webSocket != null }
        sessionSeq.incrementAndGet()
        isRunning = false
        setupCompleted = false
        silencedMode = false
        isModelSpeaking.set(false)

        try {
            watchdogThread?.interrupt()
        } catch (_: Exception) {
        }
        watchdogThread = null

        flushRemainingUserTranscript()

        val socketToClose = synchronized(socketLock) {
            val existing = webSocket
            webSocket = null
            existing
        }
        try {
            socketToClose?.close(1000, "User ended session")
        } catch (_: Exception) {
        }

        // Wake playback thread immediately without blocking the Main thread
        playbackQueue.clear()
        playbackQueue.offer(STOP_SENTINEL)
        try {
            playbackThread?.interrupt()
        } catch (_: Exception) {
        }

        audioLifecycleExecutor.execute {
            cleanupAudio()
        }

        if (notifyEnded && wasRunning) {
            postToMain {
                onAmplitudeChanged(0f)
                onSessionEnded()
            }
        } else {
            postToMain {
                onAmplitudeChanged(0f)
            }
        }
    }

    fun release() {
        stopSession(notifyEnded = false)
    }

    private fun cleanupAudio() {
        synchronized(cleanupLock) {
            isModelSpeaking.set(false)
            playbackQueue.clear()
            playbackQueue.offer(STOP_SENTINEL)

            val rec = audioRecord
            val recThread = recordThread
            val playThread = playbackThread
            val trk = synchronized(audioTrackLock) { audioTrack }

            try {
                playThread?.interrupt()
            } catch (_: Exception) {
            }

            // 1. Stop AudioRecord & AudioTrack FIRST so any native read()/write() unblocks immediately
            try {
                if (rec != null && rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    rec.stop()
                }
            } catch (_: Exception) {
            }

            synchronized(audioTrackLock) {
                try {
                    if (trk != null && trk.state == AudioTrack.STATE_INITIALIZED) {
                        trk.pause()
                        trk.flush()
                        trk.stop()
                    }
                } catch (_: Exception) {
                }
            }

            // 2. Join audio worker threads (bounded 500ms -> interrupt + log on timeout) BEFORE releasing native handles
            MicOwnershipManager.joinThreadBounded(
                thread = recThread,
                ownerId = MIC_OWNER_ID,
                timeoutMs = MicOwnershipManager.DEFAULT_THREAD_JOIN_TIMEOUT_MS,
                contextLabel = "LiveVoiceController.cleanupAudio"
            )
            if (playThread != null && playThread !== Thread.currentThread()) {
                try {
                    playThread.join(500)
                } catch (_: Exception) {
                }
            }

            // 3. Safely release AudioEffect handles before releasing AudioRecord
            try {
                echoCanceler?.release()
            } catch (_: Exception) {
            }
            echoCanceler = null

            try {
                noiseSuppressor?.release()
            } catch (_: Exception) {
            }
            noiseSuppressor = null

            try {
                rec?.release()
            } catch (_: Exception) {
            }
            audioRecord = null
            recordThread = null
            MicOwnershipManager.clearActiveHandle(MIC_OWNER_ID)

            synchronized(audioTrackLock) {
                try {
                    trk?.release()
                } catch (_: Exception) {
                }
                if (audioTrack === trk) {
                    audioTrack = null
                }
            }
            playbackThread = null
            playbackQueue.clear()

            synchronized(gateLock) {
                gateState = GateState.IDLE_SILENCE
                preRollFrames.clear()
                pendingTurnFrames.clear()
                recentUnverifiedRing.clear()
                verifyPcmStream.reset()
                quietChunkStreak = 0
                ambientNoiseRms = 0.004f
            }

            MicOwnershipManager.release(MIC_OWNER_ID)

            try {
                val am = context?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                if (am != null) {
                    @Suppress("DEPRECATION")
                    am.abandonAudioFocus(null)
                    val prevMode = previousAudioMode
                    if (prevMode != null) {
                        am.mode = prevMode
                        previousAudioMode = null
                    }
                }
            } catch (_: Exception) {
            }
        }
    }

    companion object {
        const val MIC_OWNER_ID = "live_voice"
        const val INPUT_SAMPLE_RATE_HZ = 16000
        const val OUTPUT_SAMPLE_RATE_HZ = 24000
        const val CHUNK_BYTES = 640 // 20ms at 16kHz PCM16 mono
        const val DEFAULT_LIVE_MODEL = "gemini-2.5-flash-native-audio-preview-12-2025"
        val FALLBACK_LIVE_MODELS = listOf(
            DEFAULT_LIVE_MODEL,
            "gemini-2.5-flash-native-audio-latest",
            "gemini-2.5-flash-native-audio-preview-09-2025"
        )
        private const val SPEECH_ONSET_RMS = 0.0085f
        private const val SPEECH_CONTINUE_RMS = 0.0055f
        private const val PRE_ROLL_CHUNKS = 12 // 240ms pre-roll before onset
        private const val VERIFY_WINDOW_BYTES = 24_000 // ~0.75s (240ms pre-roll + ~510ms speech) @ 16kHz PCM16
        private const val BARGE_IN_VERIFY_WINDOW_BYTES = 16_000 // ~0.50s for fast barge-in interruption
        private const val BARGE_IN_ECHO_GUARD_MS = 250L
        private const val BARGE_IN_PRE_ROLL_CHUNKS = 6 // 120ms pre-roll
        private const val BARGE_IN_CHECK_BYTES = 9_600 // ~300ms echo-safe check window
        private const val BARGE_IN_MIN_BYTES = 6_400 // ~200ms minimum
        private const val BARGE_IN_DROP_SILENCE_CHUNKS = 8 // 160ms pause
        private const val BARGE_IN_ONSET_RMS = 0.044f
        private const val BARGE_IN_CONTINUE_RMS = 0.022f
        private const val BARGE_IN_ECHO_SAFE_MIN_RMS = 0.048f
        private const val MIN_SHORT_VERIFY_BYTES = 9_600 // 0.30s minimum for short words
        private const val SILENCE_RESET_CHUNKS = 12 // 240ms so rejected odd sounds clear fast
        private const val SILENCE_END_TURN_CHUNKS = 60 // 1.2s faster speech-end handoff
        private const val MAX_BUFFERED_CHUNKS = 160
        private val STOP_SENTINEL = ByteArray(0)

        fun shouldUseLiveVoice(
            liveSwitchEnabled: Boolean,
            isInternetAvailable: Boolean,
            hasGeminiKey: Boolean
        ): Boolean = liveSwitchEnabled && isInternetAvailable && hasGeminiKey

        fun resolveLiveModel(preferred: String): String {
            val clean = preferred.removePrefix("models/").trim()
            return if (clean.contains("live", ignoreCase = true) ||
                clean.contains("native-audio", ignoreCase = true)
            ) {
                clean
            } else {
                DEFAULT_LIVE_MODEL
            }
        }

        fun buildMinimalSetupPayload(
            liveModel: String,
            systemInstruction: String,
            voiceName: String = "Puck",
            includeTools: Boolean = false,
            availableTrackTitles: List<String> = emptyList()
        ): JSONObject {
            val generationConfig = JSONObject()
                .put("responseModalities", JSONArray().put("AUDIO"))
                .put(
                    "speechConfig",
                    JSONObject().put(
                        "voiceConfig",
                        JSONObject().put(
                            "prebuiltVoiceConfig",
                            JSONObject().put("voiceName", voiceName)
                        )
                    )
                )

            val setup = JSONObject()
                .put("model", "models/$liveModel")
                .put("generationConfig", generationConfig)
                .put(
                    "systemInstruction",
                    JSONObject().put(
                        "parts",
                        JSONArray().put(JSONObject().put("text", systemInstruction))
                    )
                )
            if (includeTools) {
                setup.put("tools", LocalMusicToolRegistry.buildToolsJsonArray(availableTrackTitles))
            }
            return JSONObject().put("setup", setup)
        }

        const val INPUT_AUDIO_MIME_TYPE = "audio/pcm;rate=16000"

        fun shouldAttachTools(
            liveModel: String,
            hasAudioModality: Boolean,
            hasInputAudioTranscription: Boolean,
            hasOutputAudioTranscription: Boolean,
            includeToolsRequested: Boolean,
            toolsDisabledForSession: Boolean
        ): Boolean {
            if (!includeToolsRequested || toolsDisabledForSession) return false
            if (liveModel.isBlank()) return false
            return hasAudioModality && hasInputAudioTranscription && hasOutputAudioTranscription
        }

        fun buildSetupPayload(
            liveModel: String,
            systemInstruction: String,
            voiceName: String = "Puck",
            includeTools: Boolean = false,
            availableTrackTitles: List<String> = emptyList(),
            toolsDisabledForSession: Boolean = false
        ): JSONObject {
            val generationConfig = JSONObject()
                .put("responseModalities", JSONArray().put("AUDIO"))
                .put(
                    "speechConfig",
                    JSONObject().put(
                        "voiceConfig",
                        JSONObject().put(
                            "prebuiltVoiceConfig",
                            JSONObject().put("voiceName", voiceName)
                        )
                    )
                )

            val vadConfig = JSONObject()
                .put("disabled", false)
                .put("startOfSpeechSensitivity", "START_SENSITIVITY_HIGH")
                .put("endOfSpeechSensitivity", "END_SENSITIVITY_HIGH")
                .put("prefixPaddingMs", 100)
                .put("silenceDurationMs", 350)

            val setup = JSONObject()
                .put("model", "models/$liveModel")
                .put("generationConfig", generationConfig)
                .put(
                    "realtimeInputConfig",
                    JSONObject().put("automaticActivityDetection", vadConfig)
                )
                .put("inputAudioTranscription", JSONObject())
                .put("outputAudioTranscription", JSONObject())
                .put(
                    "systemInstruction",
                    JSONObject().put(
                        "parts",
                        JSONArray().put(JSONObject().put("text", systemInstruction))
                    )
                )
            val modalities = generationConfig.optJSONArray("responseModalities")
            val hasAudioModality = modalities != null && (0 until modalities.length()).any {
                modalities.optString(it).equals("AUDIO", ignoreCase = true)
            }
            val attachTools = shouldAttachTools(
                liveModel = liveModel,
                hasAudioModality = hasAudioModality,
                hasInputAudioTranscription = setup.has("inputAudioTranscription"),
                hasOutputAudioTranscription = setup.has("outputAudioTranscription"),
                includeToolsRequested = includeTools,
                toolsDisabledForSession = toolsDisabledForSession
            )
            if (attachTools) {
                setup.put("tools", LocalMusicToolRegistry.buildToolsJsonArray(availableTrackTitles))
            } else if (includeTools) {
                JarvisTerminalLog.recordWarn(
                    category = TerminalCategory.LLM,
                    stage = LocalMusicToolRegistry.STAGE_TOOLS_DISABLED_FOR_SESSION,
                    component = "LiveVoiceController.buildSetupPayload",
                    message = "TOOLS_DISABLED_FOR_SESSION setup validation skipped tools",
                    reason = if (toolsDisabledForSession) "disabled_for_session" else "invalid_setup_config"
                )
            }
            return JSONObject().put("setup", setup)
        }
    }
}
