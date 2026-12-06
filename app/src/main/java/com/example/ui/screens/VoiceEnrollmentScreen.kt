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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import com.example.ui.theme.JarvisIcons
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
import com.example.i18n.AppStrings
import com.example.model.AppLanguage
import com.example.ui.JarvisUiState
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.BgObsidian
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.RoseAlert
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.voice.verification.EnrollmentRecorder
import com.example.voice.verification.SpeakerFeatureExtractor
import kotlinx.coroutines.CancellationException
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

private val ENROLLMENT_PHRASES_EN = listOf(
    "Hey Jarvis, check my schedule for today and tell me the weather.",
    "Jarvis, remember that I prefer short and direct voice answers.",
    "Turn on private mode and keep my notes organized on this phone.",
    "Clear the chat cache, keep my saved memories safe, and stay ready."
)

private val ENROLLMENT_PHRASES_BN = listOf(
    "হ্যালো জারভিস, আজকের সময়সূচি আর আবহাওয়ার খবর বলো।",
    "জারভিস, মনে রাখো আমি সংক্ষিপ্ত এবং স্পষ্ট উত্তর পছন্দ করি।",
    "আমার ফোনের সব নোট নিরাপদে রাখো এবং এখন কথা বলার জন্য প্রস্তুত হও।",
    "চ্যাট ক্যাশ পরিষ্কার করো, কিন্তু আমার সেভ করা মেমোরি সবসময় সুরক্ষিত রাখো।"
)

@Composable
fun VoiceEnrollmentScreen(
    uiState: JarvisUiState,
    onEnterEnrollment: () -> Unit = {},
    onLeaveEnrollment: () -> Unit = {},
    onPrepareEnrollment: suspend () -> Result<Unit> = { Result.success(Unit) },
    onComputePhraseEmbedding: suspend (FloatArray) -> Result<FloatArray>,
    onSaveEnrolledEmbeddings: (List<FloatArray>) -> Unit,
    onDeleteVoiceprint: () -> Unit,
    onDownloadModel: () -> Unit,
    onImportModel: (Uri) -> Unit,
    onTestMyVoice: suspend (FloatArray) -> Result<Pair<Float, Boolean>>,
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
    var activeJob by remember { mutableStateOf<Job?>(null) }
    DisposableEffect(Unit) {
        onEnterEnrollment()
        onDispose {
            activeJob?.cancel()
            recorder.release()
            onLeaveEnrollment()
        }
    }

    var currentPhraseIdx by remember { mutableIntStateOf(0) }
    var isRecording by remember { mutableStateOf(false) }
    var isProcessingPhrase by remember { mutableStateOf(false) }
    var isTestingVoice by remember { mutableStateOf(false) }
    var testResultText by remember { mutableStateOf<String?>(null) }
    var testResultMatched by remember { mutableStateOf<Boolean?>(null) }
    var elapsedSeconds by remember { mutableIntStateOf(0) }
    var micAmplitude by remember { mutableFloatStateOf(0f) }
    var enrollmentError by remember { mutableStateOf<String?>(null) }
    var showEnrollFlow by remember(verification.hasVoiceprint) {
        mutableStateOf(!verification.hasVoiceprint)
    }
    val collectedEmbeddings = remember { mutableStateListOf<FloatArray>() }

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

    // Preload speaker model & pause any active mic capture immediately on entry (hard 10s watchdog)
    LaunchedEffect(verification.isModelPresent) {
        if (verification.isModelPresent) {
            val prepResult = try {
                val deferred = kotlinx.coroutines.CompletableDeferred<Result<Unit>>()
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
        val deferred = kotlinx.coroutines.CompletableDeferred<Result<T>>()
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

    fun finishPhraseCapture() {
        if (isProcessingPhrase) return
        isRecording = false
        isProcessingPhrase = true
        enrollmentError = null
        activeJob?.cancel()
        activeJob = scope.launch {
            try {
                runWithTrueDeadline(
                    timeoutMs = 10_000L,
                    onTimeoutCleanup = {
                        scope.launch(Dispatchers.IO + NonCancellable) {
                            recorder.release()
                        }
                    }
                ) {
                    val samples = recorder.stopAndExtractSamples()
                    withContext(Dispatchers.Main) { micAmplitude = 0f }
                    val recorderErr = recorder.getLastError()
                    if (samples.isEmpty()) {
                        enrollmentError = String.format(
                            strings.enrollmentMicErrorPrefix,
                            recorderErr ?: "No audio captured (check mic or speak closer)."
                        )
                        return@runWithTrueDeadline
                    }
                    if (samples.size < SpeakerFeatureExtractor.SAMPLE_RATE_HZ / 3) {
                        enrollmentError = String.format(
                            strings.enrollmentMicErrorPrefix,
                            recorderErr ?: "Too short (${samples.size * 1000 / SpeakerFeatureExtractor.SAMPLE_RATE_HZ} ms) — speak clearly for 3–5 seconds."
                        )
                        return@runWithTrueDeadline
                    }
                    val embResult = onComputePhraseEmbedding(samples)
                    withContext(Dispatchers.Main) {
                        embResult.fold(
                            onSuccess = { emb ->
                                collectedEmbeddings.add(emb)
                                enrollmentError = null
                                if (currentPhraseIdx + 1 >= phrases.size) {
                                    onSaveEnrolledEmbeddings(collectedEmbeddings.toList())
                                    collectedEmbeddings.clear()
                                    currentPhraseIdx = 0
                                    showEnrollFlow = false
                                } else {
                                    currentPhraseIdx += 1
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
                withContext(Dispatchers.IO + NonCancellable) {
                    recorder.release()
                }
                throw ce
            } catch (t: Throwable) {
                withContext(Dispatchers.IO + NonCancellable) {
                    recorder.release()
                }
                enrollmentError = String.format(
                    strings.enrollmentMicErrorPrefix,
                    t.message ?: t.javaClass.simpleName
                )
            } finally {
                isRecording = false
                isProcessingPhrase = false
                micAmplitude = 0f
            }
        }
    }

    // Timer-only LaunchedEffect: delegates stop+embedding to finishPhraseCapture() on scope.launch
    // so changing isRecording=false NEVER cancels the in-flight stop/ONNX coroutine!
    LaunchedEffect(isRecording) {
        if (isRecording) {
            elapsedSeconds = 0
            while (elapsedSeconds < 5) {
                delay(1000)
                elapsedSeconds += 1
            }
            finishPhraseCapture()
        }
    }

    fun startOrStopPhrase() {
        if (isProcessingPhrase || isTestingVoice) return
        if (!verification.isModelPresent) {
            enrollmentError = String.format(
                strings.enrollmentModelErrorPrefix,
                strings.enrollmentMissingModelTitle
            )
            return
        }
        if (isRecording) {
            finishPhraseCapture()
        } else {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                return
            }
            enrollmentError = null
            activeJob?.cancel()
            activeJob = scope.launch {
                try {
                    val started = runWithTrueDeadline(
                        timeoutMs = 10_000L,
                        onTimeoutCleanup = {
                            scope.launch(Dispatchers.IO + NonCancellable) {
                                recorder.release()
                            }
                        }
                    ) {
                        recorder.startRecording(
                            onAmplitude = { amp -> micAmplitude = amp },
                            onError = { msg ->
                                isRecording = false
                                isProcessingPhrase = false
                                enrollmentError = String.format(strings.enrollmentMicErrorPrefix, msg)
                            }
                        )
                    }
                    if (started) {
                        isRecording = true
                    } else {
                        isRecording = false
                        isProcessingPhrase = false
                        if (enrollmentError == null) {
                            enrollmentError = String.format(
                                strings.enrollmentMicErrorPrefix,
                                recorder.getLastError() ?: "Could not start microphone recording."
                            )
                        }
                    }
                } catch (_: TimeoutCancellationException) {
                    isRecording = false
                    isProcessingPhrase = false
                    enrollmentError = strings.enrollmentTimeoutError
                } catch (t: Throwable) {
                    isRecording = false
                    isProcessingPhrase = false
                    enrollmentError = String.format(
                        strings.enrollmentMicErrorPrefix,
                        t.message ?: t.javaClass.simpleName
                    )
                }
            }
        }
    }

    fun runQuickVoiceTest() {
        if (isRecording || isProcessingPhrase || isTestingVoice) return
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
                        scope.launch(Dispatchers.IO + NonCancellable) {
                            recorder.release()
                        }
                    }
                ) {
                    recorder.startRecording(
                        onAmplitude = { amp -> micAmplitude = amp },
                        onError = { msg ->
                            testResultMatched = false
                            testResultText = msg
                            enrollmentError = String.format(strings.enrollmentMicErrorPrefix, msg)
                        }
                    )
                }
                if (!started) {
                    val errMsg = recorder.getLastError() ?: "Could not start microphone."
                    testResultMatched = false
                    testResultText = errMsg
                    enrollmentError = String.format(strings.enrollmentMicErrorPrefix, errMsg)
                    return@launch
                }
                delay(3200)
                runWithTrueDeadline(
                    timeoutMs = 10_000L,
                    onTimeoutCleanup = {
                        scope.launch(Dispatchers.IO + NonCancellable) {
                            recorder.release()
                        }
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
                                testResultText = if (accepted) {
                                    String.format(
                                        Locale.US,
                                        strings.testVoiceResultMatched,
                                        score,
                                        verification.threshold
                                    )
                                } else {
                                    String.format(
                                        Locale.US,
                                        strings.testVoiceResultRejected,
                                        score,
                                        verification.threshold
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
                withContext(Dispatchers.IO + NonCancellable) {
                    recorder.release()
                }
                throw ce
            } catch (t: Throwable) {
                withContext(Dispatchers.IO + NonCancellable) {
                    recorder.release()
                }
                val msg = t.message ?: t.javaClass.simpleName
                testResultMatched = false
                testResultText = msg
                enrollmentError = msg
            } finally {
                isTestingVoice = false
                micAmplitude = 0f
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

            // On-device privacy card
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
                    Text(
                        text = strings.enrollmentPrivacyNote,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }
            }

            // Persistent ONNX model card (one-tap download inside app or protected storage badge)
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
                            text = strings.enrollmentMissingModelDesc,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary
                        )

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
                                val progressText = buildString {
                                    append(strings.downloadingModelLabel)
                                    if (verification.downloadedMb > 0f) {
                                        append(String.format(Locale.US, " %.1f MB", verification.downloadedMb))
                                        if (verification.totalMb > 0f) {
                                            append(String.format(Locale.US, " / %.1f MB", verification.totalMb))
                                        }
                                    }
                                    if (pct != null) {
                                        append(" ($pct%)")
                                    }
                                }
                                Text(
                                    text = progressText,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = CyanPulse
                                )
                            }
                        }

                        Button(
                            onClick = onDownloadModel,
                            enabled = !verification.isDownloadingModel,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CyanPulse,
                                contentColor = BgObsidian
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("download_onnx_model_button")
                        ) {
                            Icon(
                                imageVector = JarvisIcons.CloudDownload,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (verification.isDownloadingModel) {
                                    strings.downloadingModelLabel
                                } else {
                                    strings.downloadModelButton
                                }
                            )
                        }

                        OutlinedButton(
                            onClick = { onnxPickerLauncher.launch(arrayOf("*/*")) },
                            enabled = !verification.isDownloadingModel,
                            border = androidx.compose.foundation.BorderStroke(1.dp, BorderSubtle),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("import_onnx_model_button")
                        ) {
                            Icon(
                                imageVector = JarvisIcons.FolderOpen,
                                contentDescription = null,
                                tint = TextPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(strings.importModelButton, color = TextPrimary)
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
                    color = RoseAlert.copy(alpha = 0.16f),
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

            // Voiceprint status + Re-enroll / Delete controls
            if (verification.hasVoiceprint) {
                val enrolledDate = verification.enrolledAtMs?.let { ts ->
                    SimpleDateFormat("MMM d, yyyy HH:mm", Locale.getDefault()).format(Date(ts))
                }.orEmpty()
                Card(
                    colors = CardDefaults.cardColors(containerColor = SurfaceCard),
                    border = androidx.compose.foundation.BorderStroke(1.dp, EmeraldOk.copy(alpha = 0.5f)),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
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
                                color = EmeraldOk
                            )
                        }
                        if (enrolledDate.isNotBlank()) {
                            Text(
                                text = "Saved: $enrolledDate (${verification.modelAssetName ?: "speaker_embedding.onnx"})",
                                style = MaterialTheme.typography.labelMedium,
                                color = TextSecondary
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    collectedEmbeddings.clear()
                                    currentPhraseIdx = 0
                                    enrollmentError = null
                                    showEnrollFlow = true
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
                                    recorder.release()
                                    isRecording = false
                                    isProcessingPhrase = false
                                    isTestingVoice = false
                                    collectedEmbeddings.clear()
                                    currentPhraseIdx = 0
                                    testResultText = null
                                    testResultMatched = null
                                    enrollmentError = null
                                    onDeleteVoiceprint()
                                    showEnrollFlow = true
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
                                enabled = !isRecording && !isProcessingPhrase && !isTestingVoice,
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
                                    border = androidx.compose.foundation.BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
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

            // Guided 4-phrase recording flow (~15-20s total)
            if (showEnrollFlow) {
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
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = String.format(
                                    strings.enrollmentProgressLabel,
                                    currentPhraseIdx + 1,
                                    phrases.size
                                ),
                                style = MaterialTheme.typography.titleMedium,
                                color = CyanPulse
                            )
                            Text(
                                text = if (isRecording) "${elapsedSeconds}s / 5s" else "~15–20s total",
                                style = MaterialTheme.typography.labelMedium,
                                color = TextSecondary
                            )
                        }

                        LinearProgressIndicator(
                            progress = {
                                (currentPhraseIdx.toFloat() / phrases.size.toFloat()).coerceIn(0f, 1f)
                            },
                            color = CyanPulse,
                            trackColor = SurfaceElevated,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(50))
                        )

                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = SurfaceElevated,
                            border = androidx.compose.foundation.BorderStroke(1.dp, BorderSubtle),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "“${phrases[currentPhraseIdx]}”",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Medium,
                                color = TextPrimary,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(16.dp)
                            )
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
                                enabled = verification.isModelPresent && !isProcessingPhrase,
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
                                        isProcessingPhrase -> CircularProgressIndicator(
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

                        // Live enrollment mic signal meter so user sees audio reaching the microphone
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
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(micAmplitude.coerceIn(0.03f, 1f))
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(50))
                                        .background(if (micAmplitude > 0.08f) EmeraldOk else CyanPulse.copy(alpha = 0.45f))
                                )
                            }
                        }

                        Button(
                            onClick = { startOrStopPhrase() },
                            enabled = verification.isModelPresent && !isProcessingPhrase,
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
                                text = if (isRecording) {
                                    strings.enrollmentStopPhrase
                                } else {
                                    strings.enrollmentRecordPhrase
                                }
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
