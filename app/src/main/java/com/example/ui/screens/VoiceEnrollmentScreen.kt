package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.diagnostics.ActiveFeatureTracker
import com.example.i18n.AppStrings
import com.example.model.AppLanguage
import com.example.ui.JarvisUiState
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.BgObsidian
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.JarvisIcons
import com.example.ui.theme.RoseAlert
import com.example.ui.theme.SkyAccent
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.R
import com.example.voice.AudioDeviceHelper
import com.example.voice.verification.EnrollmentRecorder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

data class EnrollmentPromptItem(
    val styleLabel: String,
    val phraseText: String
)

/**
 * Pure gate enforcing conversation/enrollment mutual exclusion and the "Are you alone?"
 * confirmation requirement before Voice Enrollment can start.
 */
object EnrollmentGatePolicy {
    fun isConversationBusy(
        voiceState: com.example.model.VoiceSessionState,
        isHandsFreeSession: Boolean,
        isLiveModeActive: Boolean
    ): Boolean {
        return voiceState != com.example.model.VoiceSessionState.IDLE ||
            isHandsFreeSession ||
            isLiveModeActive
    }

    fun canStartEnrollment(
        conversationBusy: Boolean,
        aloneConfirmed: Boolean
    ): Boolean = !conversationBusy && aloneConfirmed
}

private val ENROLLMENT_PHRASES_EN = listOf(
    EnrollmentPromptItem("Natural speaking voice", "Tell me in your own words how your morning started today."),
    EnrollmentPromptItem("Everyday chat voice", "Say what kind of answers you like from me when we talk."),
    EnrollmentPromptItem("Relaxed, slightly softer", "Imagine you are talking quietly at night and say what you need reminded."),
    EnrollmentPromptItem("Normal quick chat", "Mention two or three tasks you usually do every day."),
    EnrollmentPromptItem("Natural speaking voice", "Talk briefly about today's weather or what you plan to do outside."),
    EnrollmentPromptItem("From a little farther away", "Call out naturally like you are speaking from across the room."),
    EnrollmentPromptItem("Clear everyday voice", "Say in your own words that I should only respond to your voice."),
    EnrollmentPromptItem("Relaxed, slightly softer", "Say what things you want kept safe even if chat cache is cleared."),
    EnrollmentPromptItem("Natural speaking voice", "Speak as if leaving home and asking for your urgent reminders."),
    EnrollmentPromptItem("Normal quick chat", "Say goodbye naturally to finish and free the microphone.")
)

private val ENROLLMENT_PHRASES_BN = listOf(
    EnrollmentPromptItem("স্বাভাবিক কথা বলার ভয়েস", "নিজের মতো করে বলুন আজকের সকালটা আপনার কেমন কেটেছে।"),
    EnrollmentPromptItem("সাধারণ আড্ডার ভয়েস", "আমার কাছ থেকে আপনি কেমন সহজ ও সংক্ষিপ্ত উত্তর শুনতে চান বলুন।"),
    EnrollmentPromptItem("একটু আস্তে, স্বাভাবিকভাবে", "রাতে চুপচাপ কথা বলার মতো করে আপনার দরকারি নোটের কথা বলুন।"),
    EnrollmentPromptItem("একটু দ্রুত, স্বাভাবিক ভয়েসে", "প্রতিদিনের ২-৩টি জরুরি কাজ বা বাজারের তালিকার কথা নিজের মতো বলুন।"),
    EnrollmentPromptItem("স্বাভাবিক কথা বলার ভয়েস", "আজ বাইরে আবহাওয়া কেমন বা কোথায় যেতে পারেন তা সংক্ষেপে বলুন।"),
    EnrollmentPromptItem("একটু দূর থেকে ডাকুন", "ঘরের অন্য পাশ থেকে স্বাভাবিক গলায় ডাকার মতো করে কথা বলুন।"),
    EnrollmentPromptItem("স্পষ্ট ও স্বাভাবিক ভয়েসে", "নিজের ভাষায় বলুন যে শুধু আপনার কণ্ঠ চিনেই যেন উত্তর দেওয়া হয়।"),
    EnrollmentPromptItem("একটু আস্তে, স্বাভাবিকভাবে", "চ্যাট ক্যাশ পরিষ্কার হলেও মেমোরি যেন নিরাপদ থাকে তা নিজের মতো বলুন।"),
    EnrollmentPromptItem("স্বাভাবিক কথা বলার ভয়েস", "বাইরে বের হওয়ার আগে জরুরি রিমাইন্ডার শোনার কথা স্বাভাবিকভাবে বলুন।"),
    EnrollmentPromptItem("একটু দ্রুত, স্বাভাবিক ভয়েসে", "কথা শেষ করার মতো করে বাই জার্ভিস বলে স্বাভাবিকভাবে বিদায় নিন।")
)

@Composable
fun VoiceEnrollmentScreen(
    uiState: JarvisUiState,
    onEnterEnrollment: () -> Unit = {},
    onLeaveEnrollment: () -> Unit = {},
    onPrepareEnrollment: suspend () -> Result<Unit> = { Result.success(Unit) },
    onComputePhraseEmbedding: suspend (FloatArray) -> Result<FloatArray>,
    onSaveEnrolledEmbeddings: (List<FloatArray>) -> Unit,
    onSubmitEnrollmentEmbedding: (FloatArray) -> Boolean = { true },
    onResetEnrollmentSession: () -> Unit = {},
    onBackupForReEnrollment: () -> Unit = {},
    onRestoreBackupVoiceprint: () -> Unit = {},
    onDeleteVoiceprint: () -> Unit,
    onResetLearnedVoiceprint: () -> Unit = {},
    onDownloadModel: () -> Unit,
    onImportModel: (Uri) -> Unit,
    onOpenResourceManager: () -> Unit = {},
    onSelectSentenceLengthMode: (com.example.voice.EnrollmentSentenceLengthMode) -> Unit = {},
    onTestMyVoice: suspend (FloatArray) -> Result<Pair<Float, Boolean>>,
    onSkipEnrollment: () -> Unit = {},
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val strings = AppStrings.forLanguage(uiState.language)
    val verification = uiState.speakerVerification
    val phrases = if (uiState.language == AppLanguage.BENGALI) {
        ENROLLMENT_PHRASES_BN
    } else {
        ENROLLMENT_PHRASES_EN
    }

    val recorder = remember { EnrollmentRecorder() }
    val isDisposed = remember { AtomicBoolean(false) }
    val previousFeature = remember {
        ActiveFeatureTracker.resolveReturnFeature(ActiveFeatureTracker.current())
    }
    var activeJob by remember { mutableStateOf<Job?>(null) }
    DisposableEffect(Unit) {
        isDisposed.set(false)
        ActiveFeatureTracker.set("VoiceEnrollment")
        onEnterEnrollment()
        onDispose {
            isDisposed.set(true)
            activeJob?.cancel()
            ActiveFeatureTracker.set(previousFeature)
            recorder.releaseAsync()
            onLeaveEnrollment()
        }
    }

    var currentPhraseIdx by remember { mutableIntStateOf(0) }
    var isStartingMic by remember { mutableStateOf(false) }
    var isRecording by remember { mutableStateOf(false) }
    var isProcessingPhrase by remember { mutableStateOf(false) }
    var isTestingVoice by remember { mutableStateOf(false) }

    var waitingForSpeech by remember { mutableStateOf(true) }
    var speechElapsedMs by remember { mutableLongStateOf(0L) }
    var clearSpeechMs by remember { mutableLongStateOf(0L) }
    var silenceAfterSpeechMs by remember { mutableLongStateOf(0L) }

    var testResultText by remember { mutableStateOf<String?>(null) }
    var testResultMatched by remember { mutableStateOf<Boolean?>(null) }
    var micAmplitude by remember { mutableFloatStateOf(0f) }
    var enrollmentError by remember { mutableStateOf<String?>(null) }
    var retryWarningText by remember { mutableStateOf<String?>(null) }
    var pendingShortConfirmationEmbedding by remember { mutableStateOf<FloatArray?>(null) }
    var pendingShortConfirmationMs by remember { mutableLongStateOf(0L) }
    var aloneConfirmed by remember { mutableStateOf(false) }
    var showAloneConfirmDialog by remember { mutableStateOf(false) }
    var showEnrollFlow by remember { mutableStateOf(false) }
    val collectedEmbeddings = remember { mutableStateListOf<FloatArray>() }
    val sentenceLengthMode = uiState.enrollmentSentenceLengthMode

    fun finalizeAcceptedEmbedding(emb: FloatArray) {
        val acceptedByVm = onSubmitEnrollmentEmbedding(emb)
        if (!acceptedByVm) {
            retryWarningText = AppStrings.get(
                uiState.language,
                R.string.str_enrollment_invalid_speech_rejected
            )
            return
        }
        collectedEmbeddings.add(emb)
        enrollmentError = null
        retryWarningText = null
        pendingShortConfirmationEmbedding = null
        pendingShortConfirmationMs = 0L
        if (!verification.hasVoiceprint && collectedEmbeddings.size == 1) {
            // Save initial voiceprint immediately from the first sample without forcing 2 sentences
            onSaveEnrolledEmbeddings(collectedEmbeddings.toList())
        }
        val totalVerified = maxOf(
            collectedEmbeddings.size,
            uiState.enrollmentVerifiedCount + 1
        ).coerceAtMost(uiState.enrollmentTotalTarget)
        if (totalVerified >= uiState.enrollmentTotalTarget) {
            collectedEmbeddings.clear()
            currentPhraseIdx = 0
            showEnrollFlow = false
        } else {
            currentPhraseIdx = totalVerified % phrases.size
        }
    }
    val isConversationBusy = EnrollmentGatePolicy.isConversationBusy(
        voiceState = uiState.voiceState,
        isHandsFreeSession = uiState.isHandsFreeSession,
        isLiveModeActive = uiState.isLiveSpeaking ||
            uiState.voiceState == com.example.model.VoiceSessionState.LIVE_ACTIVE
    )

    fun requestStartEnrollmentFlow() {
        if (isConversationBusy) {
            showEnrollFlow = false
            enrollmentError = AppStrings.get(
                uiState.language,
                R.string.str_enrollment_conversation_active_block
            )
            return
        }
        enrollmentError = null
        retryWarningText = null
        showAloneConfirmDialog = true
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) {
            enrollmentError = strings.micPermissionNeeded
        }
    }

    val onnxPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onImportModel(uri)
        }
    }

    LaunchedEffect(verification.isModelPresent) {
        if (verification.isModelPresent) {
            val prepResult = try {
                val deferred = CompletableDeferred<Result<Unit>>()
                val runner = scope.launch(Dispatchers.Default) {
                    val res = try {
                        onPrepareEnrollment()
                    } catch (t: Throwable) {
                        Result.failure(t)
                    }
                    deferred.complete(res)
                }
                withTimeout(10_000L) {
                    deferred.await()
                }.also { runner.cancel() }
            } catch (_: TimeoutCancellationException) {
                Result.failure(IllegalStateException(strings.enrollmentTimeoutError))
            } catch (t: Throwable) {
                Result.failure(t)
            }
            prepResult.onFailure { err ->
                enrollmentError = String.format(
                    strings.enrollmentModelErrorPrefix,
                    err.message ?: err.javaClass.simpleName
                )
            }
        }
    }

    suspend fun <T> runWithTrueDeadline(
        timeoutMs: Long = 10_000L,
        onTimeoutCleanup: () -> Unit = {},
        block: suspend () -> T
    ): T {
        val deferred = CompletableDeferred<Result<T>>()
        val worker = scope.launch(Dispatchers.IO) {
            val outcome = try {
                Result.success(block())
            } catch (ce: CancellationException) {
                Result.failure(ce)
            } catch (t: Throwable) {
                Result.failure(t)
            }
            deferred.complete(outcome)
        }
        return try {
            val outcome = withTimeout(timeoutMs) {
                deferred.await()
            }
            outcome.getOrThrow()
        } catch (tce: TimeoutCancellationException) {
            onTimeoutCleanup()
            worker.cancel()
            throw tce
        }
    }

    fun finishPhraseCapture(noSpeechTimeout: Boolean = false) {
        if (isProcessingPhrase) return
        isStartingMic = false
        isRecording = false
        isProcessingPhrase = true
        enrollmentError = null
        retryWarningText = null
        activeJob?.cancel()
        activeJob = scope.launch {
            try {
                runWithTrueDeadline(
                    timeoutMs = 10_000L,
                    onTimeoutCleanup = {
                        ActiveFeatureTracker.set(previousFeature)
                        recorder.releaseAsync()
                    }
                ) {
                    val extraction = recorder.stopAndExtractDetailed(
                        requireMinClearSpeechMs = EnrollmentRecorder.MIN_CLEAR_SPEECH_MS
                    )
                    withContext(Dispatchers.Main) { micAmplitude = 0f }

                    if (noSpeechTimeout && extraction.clearSpeechMs == 0L) {
                        withContext(Dispatchers.Main) {
                            retryWarningText = strings.enrollmentNoSpeechDetected
                        }
                        return@runWithTrueDeadline
                    }

                    if (extraction.error != null) {
                        withContext(Dispatchers.Main) {
                            enrollmentError = String.format(
                                strings.enrollmentMicErrorPrefix,
                                extraction.error
                            )
                        }
                        return@runWithTrueDeadline
                    }

                    // Enforce the active Sentence Length window (default: 3-10s)
                    val durationRejection = sentenceLengthMode.validateDurationMs(extraction.clearSpeechMs)
                    if (extraction.samples.isEmpty() || durationRejection != null) {
                        val secs = extraction.clearSpeechMs / 1000f
                        withContext(Dispatchers.Main) {
                            retryWarningText = if (durationRejection == com.example.voice.AutoEnrollmentRejectionReason.TOO_LONG) {
                                AppStrings.get(
                                    uiState.language,
                                    R.string.str_enroll_speak_again_too_long_fmt,
                                    secs
                                )
                            } else {
                                String.format(
                                    Locale.US,
                                    strings.enrollmentSpeakAgainShort,
                                    secs
                                )
                            }
                        }
                        return@runWithTrueDeadline
                    }

                    if (!verification.hasVoiceprint &&
                        collectedEmbeddings.size < com.example.voice.MandatoryEnrollmentPolicy.INITIAL_REQUIRED_SENTENCES
                    ) {
                        val initialRejection = com.example.voice.MandatoryEnrollmentPolicy.initialSentenceRejection(
                            activeSpeechMs = extraction.clearSpeechMs,
                            peakRms = 0.05f,
                            hasClearSpeech = extraction.clearSpeechMs > 0L,
                            mode = sentenceLengthMode
                        )
                        if (initialRejection != null) {
                            withContext(Dispatchers.Main) {
                                retryWarningText = if (initialRejection == com.example.voice.AutoEnrollmentRejectionReason.TOO_LONG) {
                                    AppStrings.get(uiState.language, R.string.str_enroll_reject_too_long)
                                } else {
                                    AppStrings.get(
                                        uiState.language,
                                        R.string.enrollment_min_duration_hint
                                    )
                                }
                            }
                            return@runWithTrueDeadline
                        }
                    }

                    val embResult = onComputePhraseEmbedding(extraction.samples)
                    withContext(Dispatchers.Main) {
                        embResult.fold(
                            onSuccess = { emb ->
                                when (val gate = com.example.voice.verification.EnrollmentConsistencyGate.evaluatePhrase(
                                    candidate = emb,
                                    acceptedEmbeddings = collectedEmbeddings
                                )) {
                                    is com.example.voice.verification.EnrollmentConsistencyResult.RejectedOtherVoice -> {
                                        retryWarningText = String.format(
                                            Locale.US,
                                            AppStrings.get(
                                                uiState.language,
                                                R.string.str_enrollment_other_voice_rejected
                                            ),
                                            gate.similarityToSession
                                        )
                                        return@fold
                                    }
                                    com.example.voice.verification.EnrollmentConsistencyResult.RejectedInvalidEmbedding -> {
                                        retryWarningText = AppStrings.get(
                                            uiState.language,
                                            R.string.str_enrollment_invalid_speech_rejected
                                        )
                                        return@fold
                                    }
                                    is com.example.voice.verification.EnrollmentConsistencyResult.Accepted -> {
                                        if (AudioDeviceHelper.areEarphonesConnected(context)) {
                                            enrollmentError = AppStrings.get(
                                                uiState.language,
                                                R.string.str_enrollment_earphones_connected_error
                                            )
                                            return@fold
                                        }
                                        if (sentenceLengthMode.requiresConfirmationTick(extraction.clearSpeechMs)) {
                                            pendingShortConfirmationEmbedding = emb
                                            pendingShortConfirmationMs = extraction.clearSpeechMs
                                            enrollmentError = null
                                            retryWarningText = null
                                        } else {
                                            finalizeAcceptedEmbedding(emb)
                                        }
                                    }
                                }
                            },
                            onFailure = { err ->
                                enrollmentError = String.format(
                                    strings.enrollmentModelErrorPrefix,
                                    err.message ?: err.javaClass.simpleName
                                )
                            }
                        )
                    }
                }
            } catch (_: TimeoutCancellationException) {
                enrollmentError = strings.enrollmentTimeoutError
            } catch (ce: CancellationException) {
                ActiveFeatureTracker.set(previousFeature)
                recorder.releaseAsync()
                throw ce
            } catch (t: Throwable) {
                ActiveFeatureTracker.set(previousFeature)
                recorder.releaseAsync()
                enrollmentError = String.format(
                    strings.enrollmentMicErrorPrefix,
                    t.message ?: t.javaClass.simpleName
                )
            } finally {
                isStartingMic = false
                isRecording = false
                isProcessingPhrase = false
                waitingForSpeech = true
                speechElapsedMs = 0L
                clearSpeechMs = 0L
                silenceAfterSpeechMs = 0L
                micAmplitude = 0f
                ActiveFeatureTracker.set(if (isDisposed.get()) previousFeature else "VoiceEnrollment")
            }
        }
    }

    fun startOrStopPhrase() {
        if (isProcessingPhrase || isTestingVoice || isStartingMic) return
        if (isConversationBusy) {
            enrollmentError = AppStrings.get(
                uiState.language,
                R.string.str_enrollment_conversation_active_block
            )
            return
        }
        if (!EnrollmentGatePolicy.canStartEnrollment(isConversationBusy, aloneConfirmed)) {
            showAloneConfirmDialog = true
            return
        }
        if (!verification.isModelPresent) {
            enrollmentError = String.format(
                strings.enrollmentModelErrorPrefix,
                strings.enrollmentMissingModelTitle
            )
            return
        }
        if (isRecording) {
            finishPhraseCapture(noSpeechTimeout = false)
            return
        }
        if (AudioDeviceHelper.areEarphonesConnected(context)) {
            enrollmentError = AppStrings.get(
                uiState.language,
                R.string.str_enrollment_earphones_connected_error
            )
            return
        }

        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return
        }

        enrollmentError = null
        retryWarningText = null
        waitingForSpeech = true
        speechElapsedMs = 0L
        clearSpeechMs = 0L
        silenceAfterSpeechMs = 0L
        isStartingMic = true

        activeJob?.cancel()
        activeJob = scope.launch {
            try {
                val started = runWithTrueDeadline(
                    timeoutMs = 10_000L,
                    onTimeoutCleanup = {
                        ActiveFeatureTracker.set(previousFeature)
                        recorder.releaseAsync()
                    }
                ) {
                    recorder.startRecording(
                        maxSpeechMs = EnrollmentRecorder.MAX_SPEECH_DURATION_MS,
                        autoStopSilenceMs = EnrollmentRecorder.AUTO_STOP_SILENCE_MS,
                        enableVadTiming = true,
                        onProgress = { progress ->
                            waitingForSpeech = progress.waitingForSpeech
                            speechElapsedMs = progress.speechElapsedMs
                            clearSpeechMs = progress.clearSpeechMs
                            silenceAfterSpeechMs = progress.silenceAfterSpeechMs
                            micAmplitude = progress.amplitude
                        },
                        onAutoStop = { noSpeechTimeout ->
                            finishPhraseCapture(noSpeechTimeout = noSpeechTimeout)
                        },
                        onError = { _ ->
                            isStartingMic = false
                            isRecording = false
                            isProcessingPhrase = false
                            ActiveFeatureTracker.set("VoiceEnrollment")
                            enrollmentError = AppStrings.get(
                                uiState.language,
                                R.string.str_mic_busy_try_again
                            )
                        }
                    )
                }
                isStartingMic = false
                if (started) {
                    isRecording = true
                    ActiveFeatureTracker.set("VoiceEnrollment:Recording")
                } else {
                    isRecording = false
                    isProcessingPhrase = false
                    ActiveFeatureTracker.set("VoiceEnrollment")
                    if (enrollmentError == null) {
                        enrollmentError = AppStrings.get(
                            uiState.language,
                            R.string.str_mic_busy_try_again
                        )
                    }
                }
            } catch (_: TimeoutCancellationException) {
                isStartingMic = false
                isRecording = false
                isProcessingPhrase = false
                ActiveFeatureTracker.set("VoiceEnrollment")
                enrollmentError = strings.enrollmentTimeoutError
            } catch (t: Throwable) {
                isStartingMic = false
                isRecording = false
                isProcessingPhrase = false
                ActiveFeatureTracker.set("VoiceEnrollment")
                enrollmentError = AppStrings.get(
                    uiState.language,
                    R.string.str_mic_busy_try_again
                )
            }
        }
    }

    fun runQuickVoiceTest() {
        if (isRecording || isProcessingPhrase || isTestingVoice || isStartingMic) return
        if (!verification.isModelPresent) {
            enrollmentError = String.format(
                strings.enrollmentModelErrorPrefix,
                strings.enrollmentMissingModelTitle
            )
            return
        }
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        testResultText = null
        testResultMatched = null
        enrollmentError = null
        isTestingVoice = true
        activeJob?.cancel()
        activeJob = scope.launch {
            try {
                val started = runWithTrueDeadline(
                    timeoutMs = 10_000L,
                    onTimeoutCleanup = {
                        ActiveFeatureTracker.set(previousFeature)
                        recorder.releaseAsync()
                    }
                ) {
                    recorder.startRecording(
                        enableVadTiming = false,
                        onProgress = { progress -> micAmplitude = progress.amplitude },
                        onError = { _ ->
                            val friendly = AppStrings.get(
                                uiState.language,
                                R.string.str_mic_busy_try_again
                            )
                            testResultMatched = false
                            testResultText = friendly
                            enrollmentError = friendly
                        }
                    )
                }
                if (!started) {
                    val friendly = AppStrings.get(
                        uiState.language,
                        R.string.str_mic_busy_try_again
                    )
                    testResultMatched = false
                    testResultText = friendly
                    enrollmentError = friendly
                    return@launch
                }
                ActiveFeatureTracker.set("VoiceEnrollment:Recording")
                delay(3200)
                runWithTrueDeadline(
                    timeoutMs = 10_000L,
                    onTimeoutCleanup = {
                        ActiveFeatureTracker.set(previousFeature)
                        recorder.releaseAsync()
                    }
                ) {
                    val samples = recorder.stopAndExtractSamples()
                    withContext(Dispatchers.Main) { micAmplitude = 0f }
                    if (samples.isEmpty()) {
                        val errMsg = recorder.getLastError() ?: "No audio captured."
                        withContext(Dispatchers.Main) {
                            testResultMatched = false
                            testResultText = errMsg
                            enrollmentError = String.format(strings.enrollmentMicErrorPrefix, errMsg)
                        }
                        return@runWithTrueDeadline
                    }
                    val res = onTestMyVoice(samples)
                    withContext(Dispatchers.Main) {
                        res.fold(
                            onSuccess = { (score, accepted) ->
                                testResultMatched = accepted
                                val delta = abs(score - verification.threshold)
                                testResultText = if (accepted) {
                                    String.format(
                                        Locale.US,
                                        strings.testVoiceResultDetailedMatched,
                                        score,
                                        verification.threshold,
                                        delta
                                    )
                                } else {
                                    String.format(
                                        Locale.US,
                                        strings.testVoiceResultDetailedRejected,
                                        score,
                                        verification.threshold,
                                        delta
                                    )
                                }
                            },
                            onFailure = { err ->
                                val msg = String.format(
                                    strings.enrollmentModelErrorPrefix,
                                    err.message ?: err.javaClass.simpleName
                                )
                                testResultMatched = false
                                testResultText = msg
                                enrollmentError = msg
                            }
                        )
                    }
                }
            } catch (_: TimeoutCancellationException) {
                testResultMatched = false
                testResultText = strings.enrollmentTimeoutError
                enrollmentError = strings.enrollmentTimeoutError
            } catch (ce: CancellationException) {
                ActiveFeatureTracker.set(previousFeature)
                recorder.releaseAsync()
                throw ce
            } catch (t: Throwable) {
                ActiveFeatureTracker.set(previousFeature)
                recorder.releaseAsync()
                val friendly = AppStrings.get(
                    uiState.language,
                    R.string.str_mic_busy_try_again
                )
                testResultMatched = false
                testResultText = friendly
                enrollmentError = friendly
            } finally {
                isTestingVoice = false
                micAmplitude = 0f
                ActiveFeatureTracker.set(if (isDisposed.get()) previousFeature else "VoiceEnrollment")
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(BgObsidian),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 700.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("enrollment_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = strings.cancel,
                        tint = TextPrimary
                    )
                }
                Text(
                    text = strings.enrollmentTitle,
                    style = MaterialTheme.typography.headlineMedium,
                    color = TextPrimary
                )
            }

            if (showAloneConfirmDialog) {
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = {
                        showAloneConfirmDialog = false
                        if (!aloneConfirmed) showEnrollFlow = false
                    },
                    containerColor = SurfaceElevated,
                    title = {
                        Text(
                            text = AppStrings.get(uiState.language, R.string.str_enrollment_alone_dialog_title),
                            color = TextPrimary
                        )
                    },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = AppStrings.get(uiState.language, R.string.str_enrollment_alone_dialog_question),
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextPrimary
                            )
                            Text(
                                text = AppStrings.get(uiState.language, R.string.str_enrollment_natural_voice_tip),
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                showAloneConfirmDialog = false
                                if (isConversationBusy) {
                                    aloneConfirmed = false
                                    showEnrollFlow = false
                                    enrollmentError = AppStrings.get(
                                        uiState.language,
                                        R.string.str_enrollment_conversation_active_block
                                    )
                                } else {
                                    aloneConfirmed = true
                                    currentPhraseIdx = uiState.enrollmentVerifiedCount % phrases.size
                                    enrollmentError = null
                                    retryWarningText = null
                                    showEnrollFlow = true
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CyanPulse,
                                contentColor = BgObsidian
                            ),
                            modifier = Modifier.testTag("enrollment_alone_confirm_button")
                        ) {
                            Text(AppStrings.get(uiState.language, R.string.str_enrollment_alone_confirm_yes))
                        }
                    },
                    dismissButton = {
                        androidx.compose.material3.TextButton(
                            onClick = {
                                showAloneConfirmDialog = false
                                aloneConfirmed = false
                                showEnrollFlow = false
                            },
                            modifier = Modifier.testTag("enrollment_alone_cancel_button")
                        ) {
                            Text(
                                AppStrings.get(uiState.language, R.string.str_enrollment_alone_confirm_no),
                                color = TextSecondary
                            )
                        }
                    }
                )
            }

            // Prominent top button requiring "Are you alone?" confirmation before enrollment starts
            Button(
                onClick = { requestStartEnrollmentFlow() },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isConversationBusy) SurfaceElevated else CyanPulse,
                    contentColor = if (isConversationBusy) AmberWarn else BgObsidian
                ),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("enrollment_top_start_button")
            ) {
                Icon(
                    imageVector = JarvisIcons.Mic,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = AppStrings.get(
                        uiState.language,
                        if (verification.hasVoiceprint) {
                            R.string.str_enrollment_top_reenroll_button
                        } else {
                            R.string.str_enrollment_top_start_button
                        }
                    ),
                    fontWeight = FontWeight.SemiBold
                )
            }

            OutlinedButton(
                onClick = {
                    activeJob?.cancel()
                    recorder.releaseAsync()
                    showEnrollFlow = false
                    onSkipEnrollment()
                },
                border = androidx.compose.foundation.BorderStroke(1.dp, BorderSubtle),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("enrollment_skip_button")
            ) {
                Text(
                    text = "${AppStrings.get(uiState.language, R.string.enrollment_skip_button)} (${AppStrings.get(uiState.language, R.string.enrollment_optional_label)})",
                    color = TextSecondary,
                    fontWeight = FontWeight.Medium
                )
            }

            if (isConversationBusy) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = AmberWarn.copy(alpha = 0.16f),
                    border = androidx.compose.foundation.BorderStroke(1.dp, AmberWarn.copy(alpha = 0.65f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("enrollment_conversation_busy_banner")
                ) {
                    Text(
                        text = AppStrings.get(uiState.language, R.string.str_enrollment_conversation_active_block),
                        style = MaterialTheme.typography.bodySmall,
                        color = AmberWarn,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            // On-device privacy & replace info card
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceCard),
                border = androidx.compose.foundation.BorderStroke(1.dp, EmeraldOk.copy(alpha = 0.4f)),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Lock,
                        contentDescription = null,
                        tint = EmeraldOk,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = strings.enrollmentPrivacyNote,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                        Text(
                            text = strings.enrollmentReplaceNote,
                            style = MaterialTheme.typography.labelSmall,
                            color = EmeraldOk
                        )
                        Text(
                            text = AppStrings.get(uiState.language, R.string.str_enrollment_phone_mic_only_note),
                            style = MaterialTheme.typography.labelSmall,
                            color = AmberWarn,
                            modifier = Modifier.testTag("enrollment_phone_mic_note")
                        )
                    }
                }
            }

            // Missing ONNX model card -> directs to Resource Manager or quick download
            if (!verification.isModelPresent) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = AmberWarn.copy(alpha = 0.14f)),
                    border = androidx.compose.foundation.BorderStroke(1.dp, AmberWarn.copy(alpha = 0.6f)),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("missing_onnx_model_card")
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = JarvisIcons.WarningAmber,
                                contentDescription = null,
                                tint = AmberWarn
                            )
                            Text(
                                text = strings.enrollmentMissingModelTitle,
                                style = MaterialTheme.typography.titleMedium,
                                color = AmberWarn
                            )
                        }
                        Text(
                            text = String.format(
                                strings.missingResourcePromptFormat,
                                if (uiState.language == AppLanguage.BENGALI) {
                                    "ECAPA-TDNN ভয়েস চেনা মডেল"
                                } else {
                                    "ECAPA-TDNN512 Voice Model"
                                }
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary
                        )

                        Button(
                            onClick = onOpenResourceManager,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CyanPulse,
                                contentColor = BgObsidian
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("enrollment_open_resource_manager_button")
                        ) {
                            Icon(
                                imageVector = JarvisIcons.CloudDownload,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(strings.goToResourceManagerButton)
                        }

                        if (verification.isDownloadingModel) {
                            val pct = verification.downloadProgress?.let { (it * 100f).toInt() }
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (verification.downloadProgress != null) {
                                    LinearProgressIndicator(
                                        progress = { verification.downloadProgress },
                                        color = CyanPulse,
                                        trackColor = SurfaceElevated,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(8.dp)
                                            .clip(RoundedCornerShape(50))
                                    )
                                } else {
                                    LinearProgressIndicator(
                                        color = CyanPulse,
                                        trackColor = SurfaceElevated,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(8.dp)
                                            .clip(RoundedCornerShape(50))
                                    )
                                }
                                Text(
                                    text = buildString {
                                        append(strings.downloadingModelLabel)
                                        if (verification.downloadedMb > 0f) {
                                            append(String.format(Locale.US, " %.1f MB", verification.downloadedMb))
                                            if (verification.totalMb > 0f) {
                                                append(String.format(Locale.US, " / %.1f MB", verification.totalMb))
                                            }
                                        }
                                        if (pct != null) append(" ($pct%)")
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = CyanPulse
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = onDownloadModel,
                                enabled = !verification.isDownloadingModel,
                                border = androidx.compose.foundation.BorderStroke(1.dp, AmberWarn),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("download_onnx_model_button")
                            ) {
                                Text(
                                    text = if (verification.modelActionError != null) {
                                        AppStrings.get(uiState.language, R.string.str_model_download_retry_button)
                                    } else {
                                        strings.downloadPackButton
                                    },
                                    color = AmberWarn
                                )
                            }
                            OutlinedButton(
                                onClick = { onnxPickerLauncher.launch(arrayOf("*/*")) },
                                enabled = !verification.isDownloadingModel,
                                border = androidx.compose.foundation.BorderStroke(1.dp, BorderSubtle),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("import_onnx_model_button")
                            ) {
                                Text(strings.importModelButton, color = TextPrimary)
                            }
                        }

                        verification.modelActionError?.let { err ->
                            Text(
                                text = err,
                                style = MaterialTheme.typography.labelMedium,
                                color = RoseAlert
                            )
                        }
                    }
                }
            } else {
                Card(
                    colors = CardDefaults.cardColors(containerColor = SurfaceCard),
                    border = androidx.compose.foundation.BorderStroke(1.dp, EmeraldOk.copy(alpha = 0.45f)),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("persistent_onnx_model_card")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = JarvisIcons.Shield,
                                contentDescription = null,
                                tint = EmeraldOk,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = String.format(
                                    Locale.US,
                                    strings.modelSavedInsideAppBadge,
                                    verification.modelAssetName ?: "speaker_embedding.onnx",
                                    verification.modelSizeMb.coerceAtLeast(0.1f)
                                ),
                                style = MaterialTheme.typography.labelLarge,
                                color = EmeraldOk
                            )
                        }
                        Text(
                            text = strings.modelPersistentDesc,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    }
                }
            }

            // Visible top red error banner for ANY recording, ONNX model load, or timeout failure
            val visibleTopError = enrollmentError
                ?: verification.modelActionError
                ?: uiState.errorMessage
            if (!visibleTopError.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = RoseAlert.copy(alpha = 0.18f),
                    border = androidx.compose.foundation.BorderStroke(1.2.dp, RoseAlert),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("enrollment_error_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = JarvisIcons.WarningAmber,
                            contentDescription = null,
                            tint = RoseAlert,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = visibleTopError,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = RoseAlert
                        )
                    }
                }
            }

            // Voiceprint status (including exact saved phrase count) + Re-enroll / Delete + Test Button
            if (verification.hasVoiceprint) {
                val enrolledDate = verification.enrolledAtMs?.let { ts ->
                    SimpleDateFormat("MMM d, yyyy HH:mm", Locale.getDefault()).format(Date(ts))
                }.orEmpty()
                Card(
                    colors = CardDefaults.cardColors(containerColor = SurfaceCard),
                    border = androidx.compose.foundation.BorderStroke(1.dp, EmeraldOk.copy(alpha = 0.5f)),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("voiceprint_status_card")
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = null,
                                tint = EmeraldOk
                            )
                            Text(
                                text = String.format(
                                    strings.voiceprintEnrolledBadge,
                                    verification.enrolledPhraseCount
                                ),
                                style = MaterialTheme.typography.titleMedium,
                                color = EmeraldOk,
                                modifier = Modifier.testTag("saved_phrase_count_text")
                            )
                        }
                        if (enrolledDate.isNotBlank()) {
                            Text(
                                text = "Saved: $enrolledDate (${verification.modelAssetName ?: "speaker_embedding.onnx"})",
                                style = MaterialTheme.typography.labelMedium,
                                color = TextSecondary
                            )
                        }
                        if (verification.enrolledMinScore != null && verification.enrolledMaxScore != null) {
                            Text(
                                text = AppStrings.get(
                                    uiState.language,
                                    R.string.str_enrollment_score_range_label,
                                    verification.enrolledMinScore,
                                    verification.enrolledMaxScore
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = CyanPulse,
                                modifier = Modifier.testTag("enrollment_score_range_text")
                            )
                        }
                        Text(
                            text = String.format(strings.adaptationCountLabel, verification.adaptationCount),
                            style = MaterialTheme.typography.labelMedium,
                            color = SkyAccent,
                            modifier = Modifier.testTag("enrollment_adaptation_count_text")
                        )
                        if (verification.isDriftLocked) {
                            Text(
                                text = strings.driftLockedWarning,
                                style = MaterialTheme.typography.labelSmall,
                                color = AmberWarn
                            )
                        }
                        OutlinedButton(
                            onClick = onResetLearnedVoiceprint,
                            border = androidx.compose.foundation.BorderStroke(1.dp, AmberWarn.copy(alpha = 0.7f)),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(44.dp)
                                .testTag("enrollment_reset_learned_voiceprint_button")
                        ) {
                            Text(strings.resetLearnedVoiceprintButton, color = AmberWarn)
                        }
                        if (verification.hasBackupVoiceprint) {
                            OutlinedButton(
                                onClick = onRestoreBackupVoiceprint,
                                border = androidx.compose.foundation.BorderStroke(1.dp, EmeraldOk.copy(alpha = 0.7f)),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("enrollment_restore_backup_button")
                            ) {
                                Text(
                                    text = androidx.compose.ui.res.stringResource(R.string.enrollment_backup_restore_button),
                                    color = EmeraldOk
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                        }
                        Text(
                            text = androidx.compose.ui.res.stringResource(R.string.enrollment_reenroll_backup_note),
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    onBackupForReEnrollment()
                                    collectedEmbeddings.clear()
                                    requestStartEnrollmentFlow()
                                },
                                border = androidx.compose.foundation.BorderStroke(1.dp, CyanPulse),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("re_enroll_voiceprint_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = null,
                                    tint = CyanPulse,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(strings.enrollmentReEnroll, color = CyanPulse)
                            }
                            OutlinedButton(
                                onClick = {
                                    activeJob?.cancel()
                                    recorder.releaseAsync()
                                    isStartingMic = false
                                    isRecording = false
                                    isProcessingPhrase = false
                                    isTestingVoice = false
                                    aloneConfirmed = false
                                    collectedEmbeddings.clear()
                                    onResetEnrollmentSession()
                                    currentPhraseIdx = 0
                                    testResultText = null
                                    testResultMatched = null
                                    enrollmentError = null
                                    retryWarningText = null
                                    onDeleteVoiceprint()
                                    showEnrollFlow = false
                                },
                                border = androidx.compose.foundation.BorderStroke(1.dp, RoseAlert),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("delete_voiceprint_button")
                            ) {
                                Icon(
                                    imageVector = JarvisIcons.DeleteOutline,
                                    contentDescription = null,
                                    tint = RoseAlert,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(strings.enrollmentDeleteVoiceprint, color = RoseAlert)
                            }
                        }

                        if (verification.isModelPresent) {
                            OutlinedButton(
                                onClick = { runQuickVoiceTest() },
                                enabled = !isRecording && !isProcessingPhrase && !isTestingVoice && !isStartingMic,
                                border = androidx.compose.foundation.BorderStroke(
                                    1.dp,
                                    if (isTestingVoice) CyanPulse else EmeraldOk.copy(alpha = 0.7f)
                                ),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("test_my_voice_button")
                            ) {
                                Icon(
                                    imageVector = if (isTestingVoice) JarvisIcons.GraphicEq else JarvisIcons.Mic,
                                    contentDescription = null,
                                    tint = if (isTestingVoice) CyanPulse else EmeraldOk,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (isTestingVoice) strings.testingMyVoiceLabel else strings.testMyVoiceButton,
                                    color = if (isTestingVoice) CyanPulse else EmeraldOk
                                )
                            }

                            if (isTestingVoice) {
                                LinearProgressIndicator(
                                    color = CyanPulse,
                                    trackColor = SurfaceElevated,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(50))
                                )
                            }

                            testResultText?.let { msg ->
                                val matched = testResultMatched == true
                                val accent = if (matched) EmeraldOk else RoseAlert
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = accent.copy(alpha = 0.14f),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, accent.copy(alpha = 0.55f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("test_my_voice_result")
                                ) {
                                    Text(
                                        text = msg,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = accent,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // v2.33 Sentence Length Setting (never alters prior X/20 progress)
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceCard),
                border = androidx.compose.foundation.BorderStroke(1.dp, BorderSubtle),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("enrollment_sentence_length_card")
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = AppStrings.get(uiState.language, R.string.str_enroll_sentence_length_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    Text(
                        text = AppStrings.get(uiState.language, R.string.str_enroll_sentence_length_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val options = listOf(
                            Triple(
                                com.example.voice.EnrollmentSentenceLengthMode.LARGE_ONLY,
                                R.string.str_enroll_len_large_only,
                                "enroll_len_large_only"
                            ),
                            Triple(
                                com.example.voice.EnrollmentSentenceLengthMode.BOTH,
                                R.string.str_enroll_len_both,
                                "enroll_len_both"
                            ),
                            Triple(
                                com.example.voice.EnrollmentSentenceLengthMode.SHORT_ONLY,
                                R.string.str_enroll_len_short_only,
                                "enroll_len_short_only"
                            )
                        )
                        options.forEach { (mode, labelRes, tag) ->
                            val selected = sentenceLengthMode == mode
                            val accent = if (selected) CyanPulse else BorderSubtle
                            Surface(
                                onClick = { onSelectSentenceLengthMode(mode) },
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) CyanPulse.copy(alpha = 0.14f) else SurfaceElevated,
                                border = androidx.compose.foundation.BorderStroke(
                                    width = if (selected) 1.5.dp else 1.dp,
                                    color = accent
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .testTag(tag)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = AppStrings.get(uiState.language, labelRes),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        color = if (selected) CyanPulse else TextPrimary
                                    )
                                    if (selected) {
                                        Icon(
                                            imageVector = Icons.Default.CheckCircle,
                                            contentDescription = null,
                                            tint = CyanPulse,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (sentenceLengthMode.usesShortSentences) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = AmberWarn.copy(alpha = 0.14f),
                            border = androidx.compose.foundation.BorderStroke(1.dp, AmberWarn.copy(alpha = 0.65f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("enrollment_short_warning_banner")
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Icon(
                                    imageVector = JarvisIcons.WarningAmber,
                                    contentDescription = null,
                                    tint = AmberWarn,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = AppStrings.get(uiState.language, R.string.str_enroll_short_warning),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AmberWarn
                                )
                            }
                        }
                    }
                }
            }

            // Guided 10-phrase recording flow with speaking style cues & VAD silence auto-stop
            if (showEnrollFlow) {
                val promptItem = phrases[currentPhraseIdx]
                val ampScale by animateFloatAsState(
                    targetValue = if (isRecording) 1.08f + (micAmplitude * 0.25f) else 1f,
                    animationSpec = spring(stiffness = 300f),
                    label = "enrollAmp"
                )
                Card(
                    colors = CardDefaults.cardColors(containerColor = SurfaceCard),
                    border = androidx.compose.foundation.BorderStroke(1.dp, CyanPulse.copy(alpha = 0.45f)),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = String.format(
                                        strings.enrollmentProgressLabel,
                                        currentPhraseIdx + 1,
                                        phrases.size
                                    ),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = CyanPulse,
                                    modifier = Modifier.testTag("enrollment_phrase_progress_text")
                                )
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = AmberWarn.copy(alpha = 0.16f),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, AmberWarn.copy(alpha = 0.6f)),
                                    modifier = Modifier.testTag("enrollment_optional_badge")
                                ) {
                                    Text(
                                        text = AppStrings.get(uiState.language, R.string.enrollment_optional_label),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = AmberWarn,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            val rangeLabel = when (sentenceLengthMode) {
                                com.example.voice.EnrollmentSentenceLengthMode.LARGE_ONLY ->
                                    AppStrings.get(uiState.language, R.string.str_enroll_len_large_only_range)
                                com.example.voice.EnrollmentSentenceLengthMode.BOTH ->
                                    AppStrings.get(uiState.language, R.string.str_enroll_len_both_range)
                                com.example.voice.EnrollmentSentenceLengthMode.SHORT_ONLY ->
                                    AppStrings.get(uiState.language, R.string.str_enroll_len_short_only_range)
                            }
                            Text(
                                text = when {
                                    isStartingMic -> strings.enrollmentStartingMicLabel
                                    isRecording && waitingForSpeech -> "..."
                                    isRecording -> "${(speechElapsedMs / 1000)}s / ${(sentenceLengthMode.maxSpeechMs / 1000)}s"
                                    else -> rangeLabel
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isRecording && !waitingForSpeech && sentenceLengthMode.validateDurationMs(clearSpeechMs) == null) {
                                    EmeraldOk
                                } else {
                                    TextSecondary
                                }
                            )
                        }

                        // Mandatory Yes/No confirmation tick card for short sentences (placed ABOVE X/20 bar)
                        val pendingShortEmb = pendingShortConfirmationEmbedding
                        if (pendingShortEmb != null) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = AmberWarn.copy(alpha = 0.14f),
                                border = androidx.compose.foundation.BorderStroke(1.2.dp, AmberWarn),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("enrollment_short_tick_card")
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = AppStrings.get(
                                            uiState.language,
                                            R.string.str_enroll_short_tick_prompt
                                        ) + String.format(Locale.US, " (%.1fs)", pendingShortConfirmationMs / 1000f),
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = TextPrimary
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Button(
                                            onClick = { finalizeAcceptedEmbedding(pendingShortEmb) },
                                            shape = RoundedCornerShape(10.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = EmeraldOk,
                                                contentColor = BgObsidian
                                            ),
                                            modifier = Modifier
                                                .weight(1f)
                                                .minimumInteractiveComponentSize()
                                                .testTag("enrollment_short_tick_yes_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Check,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(Modifier.width(4.dp))
                                            Text(AppStrings.get(uiState.language, R.string.str_enroll_short_tick_yes))
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                pendingShortConfirmationEmbedding = null
                                                pendingShortConfirmationMs = 0L
                                                retryWarningText = AppStrings.get(
                                                    uiState.language,
                                                    R.string.str_enroll_short_discarded
                                                )
                                            },
                                            shape = RoundedCornerShape(10.dp),
                                            border = androidx.compose.foundation.BorderStroke(1.dp, RoseAlert),
                                            modifier = Modifier
                                                .weight(1f)
                                                .minimumInteractiveComponentSize()
                                                .testTag("enrollment_short_tick_no_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Close,
                                                contentDescription = null,
                                                tint = RoseAlert,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(Modifier.width(4.dp))
                                            Text(
                                                AppStrings.get(uiState.language, R.string.str_enroll_short_tick_no),
                                                color = RoseAlert
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        val totalTarget = uiState.enrollmentTotalTarget.coerceAtLeast(1)
                        val verifiedCount = uiState.enrollmentVerifiedCount.coerceIn(0, totalTarget)
                        val verifiedFraction = com.example.voice.EnrollmentStagePolicy.progressFraction(verifiedCount)
                        val animatedVerifiedFraction by androidx.compose.animation.core.animateFloatAsState(
                            targetValue = verifiedFraction,
                            label = "enrollment_verified_progress"
                        )
                        val verifiedPct = (verifiedFraction * 100f).toInt().coerceIn(0, 100)
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = AppStrings.get(
                                        uiState.language,
                                        R.string.str_enrollment_verified_progress_label,
                                        verifiedCount,
                                        totalTarget,
                                        verifiedPct
                                    ),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (verifiedPct >= 100) EmeraldOk else CyanPulse,
                                    modifier = Modifier.testTag("enrollment_verified_progress_text")
                                )
                            }
                            LinearProgressIndicator(
                                progress = { animatedVerifiedFraction },
                                color = if (verifiedPct >= 100) EmeraldOk else CyanPulse,
                                trackColor = SurfaceElevated,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(10.dp)
                                    .clip(RoundedCornerShape(50))
                                    .testTag("enrollment_verified_progress_bar")
                            )
                            val enrollReject = uiState.enrollmentLastFailureReason
                            if (!enrollReject.isNullOrBlank() && verifiedCount < totalTarget) {
                                Text(
                                    text = enrollReject,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AmberWarn,
                                    modifier = Modifier.testTag("enrollment_failure_reason")
                                )
                            }
                            Text(
                                text = AppStrings.get(
                                    uiState.language,
                                    R.string.str_enrollment_bar_advances_only_user_hint
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                        }

                        // Speaking style cue chip ABOVE the phrase
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = SkyAccent.copy(alpha = 0.16f),
                            border = androidx.compose.foundation.BorderStroke(1.dp, SkyAccent.copy(alpha = 0.55f)),
                            modifier = Modifier.testTag("enrollment_style_cue_badge")
                        ) {
                            Text(
                                text = String.format(strings.enrollmentStyleCuePrefix, promptItem.styleLabel),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = SkyAccent,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = SurfaceElevated,
                            border = androidx.compose.foundation.BorderStroke(1.dp, BorderSubtle),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "“${promptItem.phraseText}”",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Medium,
                                color = TextPrimary,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(16.dp)
                            )
                        }

                        // Live VAD timing readout
                        if (isRecording) {
                            val clearSec = clearSpeechMs / 1000f
                            val elapsedSec = (speechElapsedMs / 1000L).toInt()
                            val minSpeechValid = sentenceLengthMode.validateDurationMs(clearSpeechMs) == null
                            val timingText = when {
                                waitingForSpeech -> strings.enrollmentWaitingSpeech
                                silenceAfterSpeechMs >= 700L && minSpeechValid ->
                                    strings.enrollmentSilenceCountdownLabel
                                else -> String.format(
                                    Locale.US,
                                    strings.enrollmentSpeechTimerLabel,
                                    clearSec,
                                    elapsedSec
                                )
                            }
                            Text(
                                text = timingText,
                                style = MaterialTheme.typography.labelMedium,
                                color = when {
                                    waitingForSpeech -> AmberWarn
                                    minSpeechValid -> EmeraldOk
                                    else -> CyanPulse
                                },
                                textAlign = TextAlign.Center
                            )
                            if (!waitingForSpeech) {
                                LinearProgressIndicator(
                                    progress = { (clearSpeechMs / sentenceLengthMode.targetBarMs).coerceIn(0f, 1f) },
                                    color = if (minSpeechValid) EmeraldOk else CyanPulse,
                                    trackColor = SurfaceElevated,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(50))
                                )
                            }
                        }

                        // "আবার বলুন" retry banner when speech was < 3 seconds
                        retryWarningText?.let { retryMsg ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = AmberWarn.copy(alpha = 0.16f),
                                border = androidx.compose.foundation.BorderStroke(1.2.dp, AmberWarn),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("enrollment_retry_again_banner")
                            ) {
                                Text(
                                    text = retryMsg,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = AmberWarn,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }

                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.size(110.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(98.dp)
                                    .scale(ampScale)
                                    .clip(CircleShape)
                                    .background(
                                        (if (isRecording) RoseAlert else CyanPulse).copy(alpha = 0.18f)
                                    )
                                    .border(
                                        1.dp,
                                        (if (isRecording) RoseAlert else CyanPulse).copy(alpha = 0.45f),
                                        CircleShape
                                    )
                            )
                            Surface(
                                onClick = { startOrStopPhrase() },
                                enabled = verification.isModelPresent && !isProcessingPhrase && !isStartingMic,
                                shape = CircleShape,
                                color = when {
                                    !verification.isModelPresent -> BorderSubtle
                                    isRecording -> RoseAlert
                                    else -> CyanPulse
                                },
                                modifier = Modifier
                                    .size(76.dp)
                                    .testTag("enroll_record_phrase_button")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    when {
                                        isStartingMic || isProcessingPhrase -> CircularProgressIndicator(
                                            color = BgObsidian,
                                            strokeWidth = 3.dp,
                                            modifier = Modifier.size(28.dp)
                                        )
                                        isRecording -> Icon(
                                            imageVector = JarvisIcons.Stop,
                                            contentDescription = strings.enrollmentStopPhrase,
                                            tint = BgObsidian,
                                            modifier = Modifier.size(34.dp)
                                        )
                                        else -> Icon(
                                            imageVector = JarvisIcons.Mic,
                                            contentDescription = strings.enrollmentRecordPhrase,
                                            tint = BgObsidian,
                                            modifier = Modifier.size(34.dp)
                                        )
                                    }
                                }
                            }
                        }

                        // Live enrollment mic signal meter
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = strings.recognitionSignalLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(SurfaceElevated)
                            ) {
                                val safeMicAmp = if (micAmplitude.isFinite()) micAmplitude.coerceIn(0.03f, 1f) else 0.03f
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(safeMicAmp)
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(50))
                                        .background(if (safeMicAmp > 0.08f) EmeraldOk else CyanPulse.copy(alpha = 0.45f))
                                )
                            }
                        }

                        Button(
                            onClick = { startOrStopPhrase() },
                            enabled = verification.isModelPresent && !isProcessingPhrase && !isStartingMic,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isRecording) RoseAlert else CyanPulse,
                                contentColor = BgObsidian
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("enroll_action_button")
                        ) {
                            Icon(
                                imageVector = if (isRecording) JarvisIcons.GraphicEq else JarvisIcons.Mic,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = when {
                                    isStartingMic -> strings.enrollmentStartingMicLabel
                                    isRecording -> strings.enrollmentStopPhrase
                                    else -> strings.enrollmentRecordPhrase
                                }
                            )
                        }

                        androidx.compose.material3.TextButton(
                            onClick = {
                                activeJob?.cancel()
                                recorder.releaseAsync()
                                showEnrollFlow = false
                                onSkipEnrollment()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("enrollment_flow_skip_button")
                        ) {
                            Text(
                                text = AppStrings.get(uiState.language, R.string.enrollment_skip_button),
                                color = TextSecondary
                            )
                        }

                        enrollmentError?.let { err ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = RoseAlert.copy(alpha = 0.16f),
                                border = androidx.compose.foundation.BorderStroke(1.dp, RoseAlert),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("enrollment_inline_error_text")
                            ) {
                                Text(
                                    text = err,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = RoseAlert,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}
