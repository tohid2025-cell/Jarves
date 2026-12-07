package com.example.data.resources

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.data.network.AppUpdateChecker
import com.example.data.network.EthernetAwareHttpFactory
import com.example.voice.BengaliCommandDictionary
import com.example.voice.verification.SpeakerVerificationCoordinator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap

enum class ResourcePackKind {
    SPEAKER_MODEL,
    SPEECH_MODEL,
    AI_MODEL,
    KNOWLEDGE_PACK,
    DATA_ASSET
}

enum class ResourceDownloadStatus {
    NOT_DOWNLOADED,
    DOWNLOADING,
    DOWNLOADED
}

data class ResourcePackUiItem(
    val id: String,
    val titleEn: String,
    val titleBn: String,
    val purposeEn: String,
    val purposeBn: String,
    val descriptionEn: String,
    val descriptionBn: String,
    val kind: ResourcePackKind,
    val featureKey: String = "",
    val version: String,
    val approxSizeMb: Float,
    val fileName: String,
    val downloadUrls: List<String>,
    val sha256: String? = null,
    val isInstalled: Boolean = false,
    val installedSizeBytes: Long = 0L,
    val isDownloading: Boolean = false,
    val downloadProgress: Float? = null,
    val downloadedMb: Float = 0f,
    val totalMb: Float = 0f,
    val etaSeconds: Long? = null,
    val partialBytes: Long = 0L,
    val error: String? = null
) {
    val status: ResourceDownloadStatus
        get() = when {
            isDownloading -> ResourceDownloadStatus.DOWNLOADING
            isInstalled -> ResourceDownloadStatus.DOWNLOADED
            else -> ResourceDownloadStatus.NOT_DOWNLOADED
        }

    val hasPartialDownload: Boolean
        get() = !isInstalled && !isDownloading && partialBytes > 0L

    val partialMb: Float
        get() = partialBytes.toFloat() / (1024f * 1024f)

    val installedSizeMb: Float
        get() = installedSizeBytes.toFloat() / (1024f * 1024f)
}

data class ResourceCenterSnapshot(
    val packs: List<ResourcePackUiItem> = emptyList(),
    val isSyncingCatalog: Boolean = false,
    val lastSyncMessage: String? = null,
    val lastSyncError: String? = null,
    val freeStorageBytes: Long = 0L
) {
    val installedCount: Int
        get() = packs.count { it.isInstalled }
    val totalInstalledMb: Float
        get() = packs.filter { it.isInstalled }.sumOf { it.installedSizeBytes }.toFloat() / (1024f * 1024f)
    val freeStorageMb: Float
        get() = freeStorageBytes.toFloat() / (1024f * 1024f)
    val freeStorageGb: Float
        get() = freeStorageBytes.toFloat() / (1024f * 1024f * 1024f)
}

/**
 * Manages downloadable AI/Voice/Dictionary resources declared in GitHub `resources/models_manifest.json`.
 *
 * - Reads only from the manifest (never searches the web dynamically); adding/changing entries in
 *   GitHub `resources/models_manifest.json` updates available downloads without an app update.
 * - Uses `ResumableFileDownloader` for HTTP Range resume, ETA, low-storage precheck, and SHA-256 checks.
 * - Play-policy compliant: strictly blocks executable extensions (.dex/.jar/.so/.apk/.sh).
 * - Clear-Cache & app-update safe: stores files in `filesDir/speaker_models` and `filesDir/jarvis_resources`.
 */
class AppResourceManager(
    context: Context,
    private val speakerVerifier: SpeakerVerificationCoordinator
) {
    private val appContext = context.applicationContext
    private val resourcesRoot = File(appContext.filesDir, RESOURCES_DIR_NAME).apply { mkdirs() }
    private val cachedManifestFile = File(resourcesRoot, CACHED_MANIFEST_FILE)

    private val client = EthernetAwareHttpFactory.createBuilder(
        context = appContext,
        connectTimeoutSeconds = 20,
        readTimeoutSeconds = 180
    )
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val _state = MutableStateFlow(ResourceCenterSnapshot())
    val state: StateFlow<ResourceCenterSnapshot> = _state.asStateFlow()

    @Volatile
    private var lastRepoSlug: String = AppUpdateChecker.DEFAULT_REPO

    private data class ActiveDownloadMetrics(
        val progress: Float?,
        val downloadedMb: Float,
        val totalMb: Float,
        val etaSeconds: Long?
    )

    private val activeDownloads = ConcurrentHashMap<String, ActiveDownloadMetrics>()
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val packErrors = ConcurrentHashMap<String, String?>()

    init {
        applyInstalledBengaliDictionary()
        rebuildPackList(lastRepoSlug)
    }

    fun applyInstalledBengaliDictionary() {
        try {
            val file = File(File(resourcesRoot, BENGALI_COMMANDS_PACK_ID), "bengali_commands.json")
            if (file.isFile && file.length() > 0L) {
                BengaliCommandDictionary.updateFromJson(file.readText(Charsets.UTF_8))
            }
        } catch (_: Exception) {
        }
    }

    suspend fun syncBengaliDictionaryFromGithub(repoInput: String = lastRepoSlug): Boolean = withContext(Dispatchers.IO) {
        val ownerRepo = AppUpdateChecker.parseGithubOwnerRepo(repoInput) ?: lastRepoSlug
        for (branch in listOf("main", "master")) {
            val url = "https://raw.githubusercontent.com/$ownerRepo/$branch/resources/bengali_commands.json"
            try {
                val req = Request.Builder()
                    .url(url)
                    .addHeader("Cache-Control", "no-cache")
                    .addHeader("User-Agent", "Jarvis-Android-App")
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val raw = resp.body?.string().orEmpty()
                        if (raw.isNotBlank() && BengaliCommandDictionary.updateFromJson(raw)) {
                            val dir = File(resourcesRoot, BENGALI_COMMANDS_PACK_ID).apply { mkdirs() }
                            File(dir, "bengali_commands.json").writeText(raw, Charsets.UTF_8)
                            rebuildPackList(ownerRepo)
                            return@withContext true
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }
        false
    }

    fun refreshState(repoInput: String = lastRepoSlug) {
        val ownerRepo = AppUpdateChecker.parseGithubOwnerRepo(repoInput) ?: lastRepoSlug
        lastRepoSlug = ownerRepo
        applyInstalledBengaliDictionary()
        rebuildPackList(ownerRepo)
    }

    fun findPackById(packId: String): ResourcePackUiItem? =
        _state.value.packs.firstOrNull { it.id == packId }

    fun findMissingPackForFeature(featureKey: String): ResourcePackUiItem? {
        return _state.value.packs.firstOrNull {
            it.featureKey.equals(featureKey, ignoreCase = true) && !it.isInstalled
        }
    }

    suspend fun syncCatalogFromGithub(repoInput: String): Result<Int> = withContext(Dispatchers.IO) {
        val ownerRepo = AppUpdateChecker.parseGithubOwnerRepo(repoInput)
            ?: AppUpdateChecker.DEFAULT_REPO
        lastRepoSlug = ownerRepo

        _state.update {
            it.copy(
                isSyncingCatalog = true,
                lastSyncError = null,
                freeStorageBytes = ResumableFileDownloader.getAvailableBytes(appContext.filesDir)
            )
        }

        if (!EthernetAwareHttpFactory.isInternetAvailable(appContext)) {
            rebuildPackList(ownerRepo)
            val errMsg = "No internet connection — showing cached resource list."
            _state.update {
                it.copy(
                    isSyncingCatalog = false,
                    lastSyncMessage = null,
                    lastSyncError = errMsg
                )
            }
            return@withContext Result.failure(IllegalStateException(errMsg))
        }

        var fetchedJson: String? = null
        var lastError: Throwable? = null
        val candidatePaths = listOf(REMOTE_MODELS_MANIFEST_PATH, REMOTE_LEGACY_MANIFEST_PATH)

        outer@ for (path in candidatePaths) {
            for (branch in listOf("main", "master")) {
                val url = "https://raw.githubusercontent.com/$ownerRepo/$branch/$path"
                try {
                    val req = Request.Builder()
                        .url(url)
                        .addHeader("Cache-Control", "no-cache")
                        .addHeader("User-Agent", "Jarvis-Android-App")
                        .build()
                    client.newCall(req).execute().use { resp ->
                        if (resp.isSuccessful) {
                            val body = resp.body?.string().orEmpty()
                            if (body.isNotBlank()) {
                                val parsed = parseManifestJson(body)
                                if (parsed.isEmpty()) {
                                    lastError = IllegalArgumentException("Manifest '$path' contains no valid entries.")
                                } else {
                                    fetchedJson = body
                                }
                            }
                        } else if (resp.code != 404) {
                            lastError = IllegalStateException("GitHub manifest HTTP ${resp.code} ($path)")
                        } else {
                            lastError = IllegalStateException("Manifest not found (HTTP 404): $path")
                        }
                    }
                    if (fetchedJson != null) break@outer
                } catch (t: Throwable) {
                    lastError = IllegalStateException(
                        "Failed to load manifest ($path): ${t.message ?: t.javaClass.simpleName}",
                        t
                    )
                }
            }
        }

        val syncedJson = fetchedJson
        if (syncedJson != null) {
            try {
                cachedManifestFile.writeText(syncedJson, Charsets.UTF_8)
            } catch (_: Exception) {
            }
            rebuildPackList(ownerRepo)
            val count = _state.value.packs.size
            _state.update {
                it.copy(
                    isSyncingCatalog = false,
                    lastSyncMessage = "Synced $count models from models_manifest.json",
                    lastSyncError = null
                )
            }
            return@withContext Result.success(count)
        }

        rebuildPackList(ownerRepo)
        val errText = lastError?.message ?: "Could not fetch resources/models_manifest.json from GitHub."
        _state.update {
            it.copy(
                isSyncingCatalog = false,
                lastSyncMessage = null,
                lastSyncError = errText
            )
        }
        return@withContext Result.failure(lastError ?: IllegalStateException(errText))
    }

    fun cancelOrPauseDownload(packId: String) {
        activeJobs[packId]?.cancel()
        activeJobs.remove(packId)
        activeDownloads.remove(packId)
        if (packId == SPEAKER_MODEL_PACK_ID) {
            speakerVerifier.markModelDownloadPaused()
        }
        rebuildPackList(lastRepoSlug)
    }

    suspend fun downloadPack(packId: String): Result<Long> {
        val pack = _state.value.packs.firstOrNull { it.id == packId }
            ?: return Result.failure(IllegalArgumentException("Unknown resource: $packId"))
        if (!isSafeDataFileName(pack.fileName)) {
            return Result.failure(SecurityException("Blocked unsafe file extension: ${pack.fileName}"))
        }
        if (activeJobs.containsKey(packId) || activeDownloads.containsKey(packId)) {
            return Result.failure(IllegalStateException("Download already in progress."))
        }
        if (!EthernetAwareHttpFactory.isInternetAvailable(appContext)) {
            val msg = "No internet connection (${EthernetAwareHttpFactory.describeActiveNetwork(appContext)})."
            packErrors[packId] = msg
            rebuildPackList(lastRepoSlug)
            return Result.failure(IllegalStateException(msg))
        }

        return withContext(Dispatchers.IO) {
            packErrors.remove(packId)
            val approxBytes = (pack.approxSizeMb * 1024f * 1024f).toLong().coerceAtLeast(4096L)

            if (packId == SPEAKER_MODEL_PACK_ID) {
                var result: Result<Long> = Result.failure(IllegalStateException("Download cancelled."))
                coroutineScope {
                    val job = launch {
                        result = speakerVerifier.downloadDefaultModel(
                            customUrls = pack.downloadUrls,
                            expectedSha256 = pack.sha256,
                            approxSizeBytes = approxBytes
                        ) { _, _, _, _ ->
                            rebuildPackList(lastRepoSlug)
                        }
                    }
                    activeJobs[packId] = job
                    try {
                        job.join()
                    } catch (ce: CancellationException) {
                        job.cancel(ce)
                        throw ce
                    } finally {
                        activeJobs.remove(packId)
                    }
                }
                result.onFailure { err ->
                    if (err !is CancellationException) {
                        packErrors[packId] = err.message
                    }
                }
                rebuildPackList(lastRepoSlug)
                return@withContext result
            }

            val packDir = File(resourcesRoot, pack.id).apply { mkdirs() }
            val partFile = File(packDir, "${pack.fileName}.part")
            val initialPartMb = if (partFile.exists()) partFile.length().toFloat() / (1024f * 1024f) else 0f
            val initialProgress = if (initialPartMb > 0f && pack.approxSizeMb > 0f) {
                (initialPartMb / pack.approxSizeMb).coerceIn(0f, 1f)
            } else 0f

            activeDownloads[packId] = ActiveDownloadMetrics(
                progress = initialProgress,
                downloadedMb = initialPartMb,
                totalMb = pack.approxSizeMb,
                etaSeconds = null
            )
            rebuildPackList(lastRepoSlug)

            var outcome: Result<File> = Result.failure(IllegalStateException("Download cancelled."))
            try {
                coroutineScope {
                    val job = launch {
                        outcome = ResumableFileDownloader.downloadWithResumeAndChecksum(
                            client = client,
                            urls = pack.downloadUrls,
                            targetDir = packDir,
                            targetFileName = pack.fileName,
                            approxTotalBytes = approxBytes,
                            expectedSha256 = pack.sha256,
                            onProgress = { progressUpdate ->
                                val prog = if (progressUpdate.totalBytes > 0L) {
                                    (progressUpdate.downloadedBytes.toFloat() / progressUpdate.totalBytes.toFloat()).coerceIn(0f, 1f)
                                } else null
                                val dlMb = progressUpdate.downloadedBytes.toFloat() / (1024f * 1024f)
                                val totMb = if (progressUpdate.totalBytes > 0L) {
                                    progressUpdate.totalBytes.toFloat() / (1024f * 1024f)
                                } else pack.approxSizeMb
                                activeDownloads[packId] = ActiveDownloadMetrics(
                                    progress = prog,
                                    downloadedMb = dlMb,
                                    totalMb = totMb,
                                    etaSeconds = progressUpdate.etaSeconds
                                )
                                rebuildPackList(lastRepoSlug)
                            },
                            extraValidator = { downloadedFile ->
                                validateDownloadedResource(pack, downloadedFile)
                            }
                        )
                    }
                    activeJobs[packId] = job
                    try {
                        job.join()
                    } catch (ce: CancellationException) {
                        job.cancel(ce)
                        throw ce
                    } finally {
                        activeJobs.remove(packId)
                    }
                }

                outcome.fold(
                    onSuccess = { finalFile ->
                        if (pack.id == BENGALI_COMMANDS_PACK_ID) {
                            applyInstalledBengaliDictionary()
                        }
                        Result.success(finalFile.length())
                    },
                    onFailure = { err ->
                        packErrors[packId] = err.message ?: "Failed to download ${pack.titleEn}."
                        Result.failure(err)
                    }
                )
            } catch (ce: CancellationException) {
                // Keep .part on pause/cancellation
                throw ce
            } catch (t: Throwable) {
                packErrors[packId] = t.message
                Result.failure(t)
            } finally {
                activeJobs.remove(packId)
                activeDownloads.remove(packId)
                rebuildPackList(lastRepoSlug)
            }
        }
    }

    suspend fun importPackFromUri(packId: String, uri: Uri): Result<Long> {
        if (packId == SPEAKER_MODEL_PACK_ID) {
            packErrors.remove(packId)
            val res = speakerVerifier.importModelFromUri(uri)
            res.onFailure { err -> packErrors[packId] = err.message }
            rebuildPackList(lastRepoSlug)
            return res
        }

        val pack = _state.value.packs.firstOrNull { it.id == packId }
            ?: return Result.failure(IllegalArgumentException("Unknown resource pack: $packId"))

        return withContext(Dispatchers.IO) {
            val resolvedName = queryDisplayName(uri) ?: pack.fileName
            if (!isSafeDataFileName(resolvedName) && !isSafeDataFileName(pack.fileName)) {
                return@withContext Result.failure(SecurityException("Unsupported file type."))
            }

            val packDir = File(resourcesRoot, pack.id).apply { mkdirs() }
            val targetFile = File(packDir, pack.fileName)
            val tempFile = File(packDir, "${pack.fileName}.import.tmp")

            try {
                if (tempFile.exists()) tempFile.delete()
                val input = appContext.contentResolver.openInputStream(uri)
                    ?: return@withContext Result.failure(IllegalArgumentException("Unable to open selected file."))
                input.use { stream ->
                    FileOutputStream(tempFile).use { output ->
                        stream.copyTo(output)
                        output.flush()
                    }
                }
                validateDownloadedResource(pack, tempFile).getOrElse { err ->
                    tempFile.delete()
                    packErrors[packId] = err.message
                    return@withContext Result.failure(err)
                }
                if (targetFile.exists()) targetFile.delete()
                if (!tempFile.renameTo(targetFile)) {
                    tempFile.copyTo(targetFile, overwrite = true)
                    tempFile.delete()
                }
                val partFile = File(packDir, "${pack.fileName}.part")
                if (partFile.exists()) partFile.delete()

                if (pack.id == BENGALI_COMMANDS_PACK_ID) {
                    applyInstalledBengaliDictionary()
                }
                packErrors.remove(packId)
                rebuildPackList(lastRepoSlug)
                Result.success(targetFile.length())
            } catch (t: Throwable) {
                if (tempFile.exists()) tempFile.delete()
                packErrors[packId] = t.message
                rebuildPackList(lastRepoSlug)
                Result.failure(t)
            }
        }
    }

    fun deletePack(packId: String) {
        activeJobs[packId]?.cancel()
        activeJobs.remove(packId)
        activeDownloads.remove(packId)
        packErrors.remove(packId)
        if (packId == SPEAKER_MODEL_PACK_ID) {
            speakerVerifier.deleteModel()
        } else {
            val dir = File(resourcesRoot, packId)
            if (dir.exists()) {
                dir.deleteRecursively()
            }
        }
        rebuildPackList(lastRepoSlug)
    }

    /**
     * Reads installed JSON knowledge/prompt packs so downloaded resources immediately enrich
     * Jarvis's offline & bilingual capabilities without inflating the APK.
     */
    fun loadInstalledKnowledgeSnippets(): List<String> {
        val snippets = mutableListOf<String>()
        val packDirs = resourcesRoot.listFiles()?.filter { it.isDirectory }.orEmpty()
        for (dir in packDirs) {
            val files = dir.listFiles()?.filter { it.isFile && it.name.endsWith(".json", ignoreCase = true) }.orEmpty()
            for (file in files) {
                try {
                    val json = JSONObject(file.readText(Charsets.UTF_8))
                    val promptAddition = json.optString("system_prompt_addon").trim()
                    if (promptAddition.isNotEmpty()) {
                        snippets.add(promptAddition)
                    }
                    val hints = json.optJSONArray("hints")
                    if (hints != null) {
                        for (i in 0 until hints.length()) {
                            val h = hints.optString(i).trim()
                            if (h.isNotEmpty()) snippets.add(h)
                        }
                    }
                } catch (_: Exception) {
                }
            }
        }
        return snippets.take(8)
    }

    private fun queryDisplayName(uri: Uri): String? {
        return try {
            appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        } catch (_: Exception) {
            null
        }
    }

    private fun validateDownloadedResource(pack: ResourcePackUiItem, file: File): Result<Unit> {
        if (!file.exists() || file.length() == 0L) {
            return Result.failure(IllegalArgumentException("Downloaded resource is empty."))
        }
        if (pack.kind == ResourcePackKind.KNOWLEDGE_PACK || pack.fileName.endsWith(".json", ignoreCase = true)) {
            return try {
                JSONObject(file.readText(Charsets.UTF_8))
                Result.success(Unit)
            } catch (e: Exception) {
                Result.failure(IllegalArgumentException("Invalid JSON resource pack: ${e.message}"))
            }
        }
        return Result.success(Unit)
    }

    private fun rebuildPackList(ownerRepo: String) {
        val speakerSnap = speakerVerifier.state.value
        val remoteEntries = if (cachedManifestFile.exists()) {
            try {
                parseManifestJson(cachedManifestFile.readText(Charsets.UTF_8))
            } catch (_: Exception) {
                emptyList()
            }
        } else emptyList()

        // Strictly use the fetched GitHub manifest once available so adding/changing/removing
        // models in resources/models_manifest.json reflects without an app update.
        val sourceItems = if (remoteEntries.isNotEmpty()) {
            remoteEntries.filter { isSafeDataFileName(it.fileName) }
        } else {
            buildBuiltInCatalog(ownerRepo)
        }

        val resolvedList = sourceItems.map { item ->
            if (item.id == SPEAKER_MODEL_PACK_ID) {
                item.copy(
                    isInstalled = speakerSnap.isModelPresent,
                    installedSizeBytes = speakerSnap.modelSizeBytes,
                    fileName = speakerSnap.modelAssetName ?: item.fileName,
                    isDownloading = speakerSnap.isDownloadingModel,
                    downloadProgress = speakerSnap.downloadProgress,
                    downloadedMb = speakerSnap.downloadedMb,
                    totalMb = if (speakerSnap.totalMb > 0f) speakerSnap.totalMb else item.approxSizeMb,
                    etaSeconds = speakerSnap.etaSeconds,
                    partialBytes = if (speakerSnap.isModelPresent) 0L else speakerSnap.partialBytes,
                    error = speakerSnap.modelActionError ?: packErrors[item.id]
                )
            } else {
                val packDir = File(resourcesRoot, item.id)
                val installedFile = File(packDir, item.fileName)
                val partFile = File(packDir, "${item.fileName}.part")
                val active = activeDownloads[item.id]
                val installed = installedFile.isFile && installedFile.length() > 0L
                val partialSize = if (!installed && partFile.isFile) partFile.length() else 0L
                item.copy(
                    isInstalled = installed,
                    installedSizeBytes = if (installed) installedFile.length() else 0L,
                    isDownloading = active != null,
                    downloadProgress = active?.progress ?: if (partialSize > 0L && item.approxSizeMb > 0f) {
                        ((partialSize.toFloat() / (1024f * 1024f)) / item.approxSizeMb).coerceIn(0f, 1f)
                    } else null,
                    downloadedMb = active?.downloadedMb ?: (partialSize.toFloat() / (1024f * 1024f)),
                    totalMb = active?.totalMb ?: item.approxSizeMb,
                    etaSeconds = active?.etaSeconds,
                    partialBytes = partialSize,
                    error = packErrors[item.id]
                )
            }
        }

        val freeBytes = ResumableFileDownloader.getAvailableBytes(appContext.filesDir)
        _state.update { it.copy(packs = resolvedList, freeStorageBytes = freeBytes) }
    }

    private fun buildBuiltInCatalog(ownerRepo: String): List<ResourcePackUiItem> {
        return listOf(
            ResourcePackUiItem(
                id = SPEAKER_MODEL_PACK_ID,
                titleEn = "ECAPA-TDNN512 Voice Model",
                titleBn = "ECAPA-TDNN ভয়েস চেনা মডেল",
                purposeEn = "Voice Recognition (Only My Voice on-device speaker lock)",
                purposeBn = "ভয়েস চেনা (ফোনের ভেতরেই শুধু আপনার কণ্ঠ চেনার জন্য)",
                descriptionEn = "On-device neural speaker recognition model. Verifies your voiceprint before forwarding audio.",
                descriptionBn = "ফোনের ভেতরেই আপনার ভয়েসপ্রিন্ট যাচাই করে। অন্য কারও কণ্ঠ নীরবে বাদ দেয়।",
                kind = ResourcePackKind.SPEAKER_MODEL,
                featureKey = FEATURE_SPEAKER_VERIFICATION,
                version = "1.0",
                approxSizeMb = 23.71f,
                fileName = "speaker_embedding.onnx",
                downloadUrls = listOf(
                    "https://huggingface.co/Wespeaker/wespeaker-ecapa-tdnn512-LM/resolve/main/voxceleb_ECAPA512_LM.onnx"
                ),
                sha256 = "d71b85d9b48058ef68004f04f1b78acebefb9dfcf542e19b976a12a5ad1f10b0"
            ),
            ResourcePackUiItem(
                id = BENGALI_COMMANDS_PACK_ID,
                titleEn = "Bengali Command & Pronunciation Dictionary",
                titleBn = "বাংলা কথা বোঝা ও কমান্ড ডিকশনারি",
                purposeEn = "Speech Understanding (Hey/Bye Jarvis, Bengali voice fixes)",
                purposeBn = "কথা বোঝা (হেই/বাই জারভিস ও বাংলা উচ্চারণ সংশোধন)",
                descriptionEn = "Updatable GitHub dictionary of Bengali/English command variants and fuzzy ASR fixes.",
                descriptionBn = "GitHub থেকে আপডেটযোগ্য বাংলা-ইংরেজি কমান্ড ও কাছাকাছি উচ্চারণ মেলানোর তালিকা।",
                kind = ResourcePackKind.KNOWLEDGE_PACK,
                featureKey = FEATURE_BENGALI_COMMANDS,
                version = "1.3",
                approxSizeMb = 0.01f,
                fileName = "bengali_commands.json",
                downloadUrls = listOf(
                    "https://raw.githubusercontent.com/$ownerRepo/main/resources/bengali_commands.json",
                    "https://raw.githubusercontent.com/$ownerRepo/master/resources/bengali_commands.json"
                ),
                sha256 = "20dbaa0532f3c84eae79766dc4b94bf3da2c35cd170cf3a287010995e453d755"
            ),
            ResourcePackUiItem(
                id = BILINGUAL_PACK_ID,
                titleEn = "Bilingual Assistant Prompt Pack",
                titleBn = "বাংলা-ইংরেজি এআই প্রম্পট প্যাক",
                purposeEn = "AI Guidance (Natural Bengali/English voice answers)",
                purposeBn = "এআই (স্বাভাবিক বাংলা ও ইংরেজি ভয়েস উত্তরের নির্দেশনা)",
                descriptionEn = "Downloadable expansion pack from GitHub with Bengali & English voice shortcuts.",
                descriptionBn = "APK বড় না করে গিটহাব থেকে ডাউনলোডযোগ্য বাংলা ও ইংরেজি ভয়েস শর্টকাট ও অ্যাসিস্ট্যান্ট প্যাক।",
                kind = ResourcePackKind.KNOWLEDGE_PACK,
                featureKey = FEATURE_BILINGUAL_AI,
                version = "1.0",
                approxSizeMb = 0.01f,
                fileName = "bilingual_pack.json",
                downloadUrls = listOf(
                    "https://raw.githubusercontent.com/$ownerRepo/main/resources/bilingual_pack.json",
                    "https://raw.githubusercontent.com/$ownerRepo/master/resources/bilingual_pack.json"
                ),
                sha256 = "f7a2a91fd39ffe7103b0b2f4d6fc7e7c663a5d0604c66c5bb6a742bbb74c0af0"
            )
        )
    }

    companion object {
        const val RESOURCES_DIR_NAME = "jarvis_resources"
        const val CACHED_MANIFEST_FILE = "cached_models_manifest.json"
        const val REMOTE_MODELS_MANIFEST_PATH = "resources/models_manifest.json"
        const val REMOTE_LEGACY_MANIFEST_PATH = "resources/manifest.json"

        const val SPEAKER_MODEL_PACK_ID = "speaker_ecapa_tdnn"
        const val BENGALI_COMMANDS_PACK_ID = "bengali_commands_pack"
        const val BILINGUAL_PACK_ID = "bilingual_prompt_pack"

        const val FEATURE_SPEAKER_VERIFICATION = "speaker_verification"
        const val FEATURE_BENGALI_COMMANDS = "bengali_commands"
        const val FEATURE_BILINGUAL_AI = "bilingual_ai"

        private val ALLOWED_EXTENSIONS = setOf("onnx", "tflite", "json", "txt", "bin", "wav", "ogg", "mp3", "gguf")
        private val BLOCKED_EXTENSIONS = setOf("dex", "jar", "apk", "so", "sh", "exe", "bat")

        fun isSafeDataFileName(fileName: String): Boolean {
            val clean = fileName.trim().lowercase()
            if (clean.isEmpty() || clean.contains("..") || clean.contains("/") || clean.contains("\\")) {
                return false
            }
            val ext = clean.substringAfterLast('.', "")
            if (ext in BLOCKED_EXTENSIONS) return false
            return ext in ALLOWED_EXTENSIONS
        }

        fun parseManifestJson(rawJson: String): List<ResourcePackUiItem> {
            val root = JSONObject(rawJson)
            val arr = root.optJSONArray("models")
                ?: root.optJSONArray("resources")
                ?: JSONArray()
            val out = mutableListOf<ResourcePackUiItem>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").trim()
                val fileName = obj.optString("file_name").trim()
                if (id.isEmpty() || !isSafeDataFileName(fileName)) continue

                val urls = mutableListOf<String>()
                val primaryUrl = obj.optString("download_url").trim()
                    .ifBlank { obj.optString("url").trim() }
                if (primaryUrl.startsWith("https://")) {
                    urls.add(primaryUrl)
                }
                val urlArr = obj.optJSONArray("urls")
                if (urlArr != null) {
                    for (j in 0 until urlArr.length()) {
                        val u = urlArr.optString(j).trim()
                        if (u.startsWith("https://") && u !in urls) urls.add(u)
                    }
                }
                if (urls.isEmpty()) continue

                val kind = when (obj.optString("kind").lowercase()) {
                    "speaker_model" -> ResourcePackKind.SPEAKER_MODEL
                    "speech_model" -> ResourcePackKind.SPEECH_MODEL
                    "ai_model" -> ResourcePackKind.AI_MODEL
                    "knowledge_pack" -> ResourcePackKind.KNOWLEDGE_PACK
                    else -> ResourcePackKind.DATA_ASSET
                }

                val nameEn = obj.optString("name_en")
                    .ifBlank { obj.optString("name") }
                    .ifBlank { obj.optString("title_en") }
                    .ifBlank { id }
                val nameBn = obj.optString("name_bn")
                    .ifBlank { obj.optString("title_bn") }
                    .ifBlank { nameEn }

                val purposeEn = obj.optString("purpose_en")
                    .ifBlank { obj.optString("purpose") }
                    .ifBlank { obj.optString("description_en") }
                val purposeBn = obj.optString("purpose_bn")
                    .ifBlank { obj.optString("description_bn") }
                    .ifBlank { purposeEn }

                val descEn = obj.optString("description_en").ifBlank { purposeEn }
                val descBn = obj.optString("description_bn").ifBlank { purposeBn.ifBlank { descEn } }
                val sha256 = obj.optString("sha256").trim().lowercase().takeIf { it.isNotBlank() }

                out.add(
                    ResourcePackUiItem(
                        id = id,
                        titleEn = nameEn,
                        titleBn = nameBn,
                        purposeEn = purposeEn,
                        purposeBn = purposeBn,
                        descriptionEn = descEn,
                        descriptionBn = descBn,
                        kind = kind,
                        featureKey = obj.optString("feature_key").trim(),
                        version = obj.optString("version").ifBlank { "1.0" },
                        approxSizeMb = obj.optDouble("size_mb", 1.0).toFloat().coerceAtLeast(0.01f),
                        fileName = fileName,
                        downloadUrls = urls,
                        sha256 = sha256
                    )
                )
            }
            return out
        }
    }
}
