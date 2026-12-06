package com.example.data.resources

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.data.network.AppUpdateChecker
import com.example.data.network.EthernetAwareHttpFactory
import com.example.voice.BengaliCommandDictionary
import com.example.voice.verification.SpeakerVerificationCoordinator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

enum class ResourcePackKind {
    SPEAKER_MODEL,
    KNOWLEDGE_PACK,
    DATA_ASSET
}

data class ResourcePackUiItem(
    val id: String,
    val titleEn: String,
    val titleBn: String,
    val descriptionEn: String,
    val descriptionBn: String,
    val kind: ResourcePackKind,
    val version: String,
    val approxSizeMb: Float,
    val fileName: String,
    val downloadUrls: List<String>,
    val isInstalled: Boolean = false,
    val installedSizeBytes: Long = 0L,
    val isDownloading: Boolean = false,
    val downloadProgress: Float? = null,
    val downloadedMb: Float = 0f,
    val totalMb: Float = 0f,
    val error: String? = null
) {
    val installedSizeMb: Float
        get() = installedSizeBytes.toFloat() / (1024f * 1024f)
}

data class ResourceCenterSnapshot(
    val packs: List<ResourcePackUiItem> = emptyList(),
    val isSyncingCatalog: Boolean = false,
    val lastSyncMessage: String? = null,
    val lastSyncError: String? = null
) {
    val installedCount: Int
        get() = packs.count { it.isInstalled }
    val totalInstalledMb: Float
        get() = packs.filter { it.isInstalled }.sumOf { it.installedSizeBytes }.toFloat() / (1024f * 1024f)
}

/**
 * Manages lightweight APK add-on resources (ML weights like .onnx, JSON prompt/knowledge packs,
 * offline data assets) downloaded after install from GitHub or imported from phone storage.
 *
 * Play-policy compliant: strictly allows non-executable data/model formats only (never .dex/.jar/.so/.apk).
 * Clear-Cache safe: stores everything in `filesDir/speaker_models` and `filesDir/jarvis_resources`,
 * completely isolated from `cacheDir` and Room `ChatMessageEntity`.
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

    private val activeDownloads = mutableMapOf<String, Pair<Float?, Pair<Float, Float>>>()
    private val packErrors = mutableMapOf<String, String?>()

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

    suspend fun syncCatalogFromGithub(repoInput: String): Result<Int> = withContext(Dispatchers.IO) {
        val ownerRepo = AppUpdateChecker.parseGithubOwnerRepo(repoInput)
            ?: AppUpdateChecker.DEFAULT_REPO
        lastRepoSlug = ownerRepo

        _state.update { it.copy(isSyncingCatalog = true, lastSyncError = null) }

        var fetchedJson: String? = null
        var lastError: Throwable? = null
        for (branch in listOf("main", "master")) {
            val url = "https://raw.githubusercontent.com/$ownerRepo/$branch/$REMOTE_MANIFEST_PATH"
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
                            // Verify valid JSON before saving
                            parseManifestJson(body)
                            fetchedJson = body
                        }
                    } else if (resp.code != 404) {
                        lastError = IllegalStateException("GitHub catalog returned HTTP ${resp.code}")
                    }
                }
                if (fetchedJson != null) break
            } catch (t: Throwable) {
                lastError = t
            }
        }

        if (fetchedJson != null) {
            try {
                cachedManifestFile.writeText(fetchedJson!!, Charsets.UTF_8)
            } catch (_: Exception) {
            }
            rebuildPackList(ownerRepo)
            val count = _state.value.packs.size
            _state.update {
                it.copy(
                    isSyncingCatalog = false,
                    lastSyncMessage = "Synced $count resource packs from $ownerRepo",
                    lastSyncError = null
                )
            }
            return@withContext Result.success(count)
        }

        // Still show built-in + previously cached packs gracefully even if remote manifest isn't pushed yet
        rebuildPackList(ownerRepo)
        val count = _state.value.packs.size
        _state.update {
            it.copy(
                isSyncingCatalog = false,
                lastSyncMessage = if (lastError == null) {
                    "Built-in resource catalog ready ($count packs)"
                } else null,
                lastSyncError = lastError?.message
            )
        }
        return@withContext Result.success(count)
    }

    suspend fun downloadPack(packId: String): Result<Long> {
        if (packId == SPEAKER_MODEL_PACK_ID) {
            packErrors.remove(packId)
            val res = speakerVerifier.downloadDefaultModel()
            res.onFailure { err -> packErrors[packId] = err.message }
            rebuildPackList(lastRepoSlug)
            return res
        }

        val pack = _state.value.packs.firstOrNull { it.id == packId }
            ?: return Result.failure(IllegalArgumentException("Unknown resource pack: $packId"))
        if (!isSafeDataFileName(pack.fileName)) {
            return Result.failure(SecurityException("Unsafe resource extension blocked: ${pack.fileName}"))
        }
        if (activeDownloads.containsKey(packId)) {
            return Result.failure(IllegalStateException("Download already in progress."))
        }

        return withContext(Dispatchers.IO) {
            packErrors.remove(packId)
            activeDownloads[packId] = 0f to (0f to pack.approxSizeMb)
            rebuildPackList(lastRepoSlug)

            val packDir = File(resourcesRoot, pack.id).apply { mkdirs() }
            val targetFile = File(packDir, pack.fileName)
            val tempFile = File(packDir, "${pack.fileName}.tmp")

            try {
                if (tempFile.exists()) tempFile.delete()
                var lastErr: Throwable? = null
                var ok = false

                for (url in pack.downloadUrls) {
                    try {
                        val req = Request.Builder()
                            .url(url)
                            .addHeader("Cache-Control", "no-cache")
                            .addHeader("User-Agent", "Jarvis-Android-App")
                            .build()
                        client.newCall(req).execute().use { resp ->
                            if (!resp.isSuccessful) error("HTTP ${resp.code} from server")
                            val body = resp.body ?: error("Empty download response")
                            val totalBytes = body.contentLength()
                            var copied = 0L
                            body.byteStream().use { input ->
                                FileOutputStream(tempFile).use { output ->
                                    val buffer = ByteArray(16 * 1024)
                                    var lastReported = 0L
                                    while (true) {
                                        val read = input.read(buffer)
                                        if (read == -1) break
                                        output.write(buffer, 0, read)
                                        copied += read
                                        if (copied - lastReported >= 32 * 1024 || read == 0) {
                                            lastReported = copied
                                            val prog = if (totalBytes > 0L) {
                                                (copied.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                                            } else null
                                            val dlMb = copied.toFloat() / (1024f * 1024f)
                                            val totMb = if (totalBytes > 0L) {
                                                totalBytes.toFloat() / (1024f * 1024f)
                                            } else pack.approxSizeMb
                                            activeDownloads[packId] = prog to (dlMb to totMb)
                                            rebuildPackList(lastRepoSlug)
                                        }
                                    }
                                    output.flush()
                                }
                            }
                            ok = true
                        }
                        if (ok) break
                    } catch (t: Throwable) {
                        lastErr = t
                        if (tempFile.exists()) tempFile.delete()
                    }
                }

                if (!ok) {
                    val msg = lastErr?.message ?: "Failed to download ${pack.titleEn}."
                    packErrors[packId] = msg
                    return@withContext Result.failure(lastErr ?: IllegalStateException(msg))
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
                if (pack.id == BENGALI_COMMANDS_PACK_ID) {
                    applyInstalledBengaliDictionary()
                }
                Result.success(targetFile.length())
            } catch (t: Throwable) {
                if (tempFile.exists()) tempFile.delete()
                packErrors[packId] = t.message
                Result.failure(t)
            } finally {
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
        val builtins = buildBuiltInCatalog(ownerRepo)
        val cachedRemote = if (cachedManifestFile.exists()) {
            try {
                parseManifestJson(cachedManifestFile.readText(Charsets.UTF_8))
            } catch (_: Exception) {
                emptyList()
            }
        } else emptyList()

        // Remote catalog overrides matching IDs cleanly and appends new future packs
        val mergedById = linkedMapOf<String, ResourcePackUiItem>()
        for (item in builtins) mergedById[item.id] = item
        for (remote in cachedRemote) {
            if (isSafeDataFileName(remote.fileName)) {
                mergedById[remote.id] = remote
            }
        }

        val resolvedList = mergedById.values.map { item ->
            if (item.id == SPEAKER_MODEL_PACK_ID) {
                item.copy(
                    isInstalled = speakerSnap.isModelPresent,
                    installedSizeBytes = speakerSnap.modelSizeBytes,
                    fileName = speakerSnap.modelAssetName ?: item.fileName,
                    isDownloading = speakerSnap.isDownloadingModel,
                    downloadProgress = speakerSnap.downloadProgress,
                    downloadedMb = speakerSnap.downloadedMb,
                    totalMb = if (speakerSnap.totalMb > 0f) speakerSnap.totalMb else item.approxSizeMb,
                    error = speakerSnap.modelActionError ?: packErrors[item.id]
                )
            } else {
                val installedFile = File(File(resourcesRoot, item.id), item.fileName)
                val active = activeDownloads[item.id]
                item.copy(
                    isInstalled = installedFile.isFile && installedFile.length() > 0L,
                    installedSizeBytes = if (installedFile.isFile) installedFile.length() else 0L,
                    isDownloading = active != null,
                    downloadProgress = active?.first,
                    downloadedMb = active?.second?.first ?: 0f,
                    totalMb = active?.second?.second ?: item.approxSizeMb,
                    error = packErrors[item.id]
                )
            }
        }

        _state.update { it.copy(packs = resolvedList) }
    }

    private fun buildBuiltInCatalog(ownerRepo: String): List<ResourcePackUiItem> {
        return listOf(
            ResourcePackUiItem(
                id = SPEAKER_MODEL_PACK_ID,
                titleEn = "Only My Voice • ECAPA-TDNN Model",
                titleBn = "শুধু আমার ভয়েস • ECAPA-TDNN মডেল",
                descriptionEn = "On-device neural speaker recognition model (~24 MB). Verifies your voiceprint before AI hears audio.",
                descriptionBn = "ফোনের ভেতরেই আপনার কণ্ঠস্বর চেনার মডেল (~২৪ MB)। অন্য কারও কণ্ঠ নীরবে বাদ দেয়।",
                kind = ResourcePackKind.SPEAKER_MODEL,
                version = "1.0",
                approxSizeMb = 24.0f,
                fileName = "speaker_embedding.onnx",
                downloadUrls = listOf(
                    "https://huggingface.co/Wespeaker/wespeaker-ecapa-tdnn512-LM/resolve/main/voxceleb_ECAPA512_LM.onnx",
                    "https://huggingface.co/Wespeaker/wespeaker-voxceleb-ecapa-tdnn512/resolve/main/voxceleb_ECAPA512.onnx"
                )
            ),
            ResourcePackUiItem(
                id = BENGALI_COMMANDS_PACK_ID,
                titleEn = "Bengali Fuzzy Voice & Command Dictionary",
                titleBn = "বাংলা ভয়েস ও উচ্চারণ ডিকশনারি প্যাক",
                descriptionEn = "Updatable GitHub dictionary of Bengali/English command variants and fuzzy ASR fixes.",
                descriptionBn = "GitHub থেকে আপডেটযোগ্য বাংলা-ইংরেজি কমান্ড ও কাছাকাছি উচ্চারণ মেলানোর তালিকা।",
                kind = ResourcePackKind.KNOWLEDGE_PACK,
                version = "1.1",
                approxSizeMb = 0.01f,
                fileName = "bengali_commands.json",
                downloadUrls = listOf(
                    "https://raw.githubusercontent.com/$ownerRepo/main/resources/bengali_commands.json",
                    "https://raw.githubusercontent.com/$ownerRepo/master/resources/bengali_commands.json"
                )
            ),
            ResourcePackUiItem(
                id = BILINGUAL_PACK_ID,
                titleEn = "Bilingual Voice & Prompt Pack",
                titleBn = "বাংলা-ইংরেজি ভয়েস ও স্মার্ট প্রম্পট প্যাক",
                descriptionEn = "Downloadable expansion pack from GitHub with Bengali & English voice shortcuts without inflating the APK.",
                descriptionBn = "APK বড় না করে গিটহাব থেকে ডাউনলোডযোগ্য বাংলা ও ইংরেজি ভয়েস শর্টকাট ও অ্যাসিস্ট্যান্ট প্যাক।",
                kind = ResourcePackKind.KNOWLEDGE_PACK,
                version = "1.0",
                approxSizeMb = 0.02f,
                fileName = "bilingual_pack.json",
                downloadUrls = listOf(
                    "https://raw.githubusercontent.com/$ownerRepo/main/resources/bilingual_pack.json",
                    "https://raw.githubusercontent.com/$ownerRepo/master/resources/bilingual_pack.json"
                )
            )
        )
    }

    companion object {
        const val RESOURCES_DIR_NAME = "jarvis_resources"
        const val CACHED_MANIFEST_FILE = "cached_manifest.json"
        const val REMOTE_MANIFEST_PATH = "resources/manifest.json"
        const val SPEAKER_MODEL_PACK_ID = "speaker_ecapa_tdnn"
        const val BENGALI_COMMANDS_PACK_ID = "bengali_commands_pack"
        const val BILINGUAL_PACK_ID = "bilingual_prompt_pack"

        private val ALLOWED_EXTENSIONS = setOf("onnx", "tflite", "json", "txt", "bin", "wav", "ogg", "mp3")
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
            val arr = root.optJSONArray("resources") ?: JSONArray()
            val out = mutableListOf<ResourcePackUiItem>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").trim()
                val fileName = obj.optString("file_name").trim()
                if (id.isEmpty() || !isSafeDataFileName(fileName)) continue

                val urls = mutableListOf<String>()
                val urlArr = obj.optJSONArray("urls")
                if (urlArr != null) {
                    for (j in 0 until urlArr.length()) {
                        val u = urlArr.optString(j).trim()
                        if (u.startsWith("https://")) urls.add(u)
                    }
                }
                val singleUrl = obj.optString("url").trim()
                if (singleUrl.startsWith("https://") && singleUrl !in urls) {
                    urls.add(singleUrl)
                }
                if (urls.isEmpty()) continue

                val kind = when (obj.optString("kind").lowercase()) {
                    "speaker_model" -> ResourcePackKind.SPEAKER_MODEL
                    "knowledge_pack" -> ResourcePackKind.KNOWLEDGE_PACK
                    else -> ResourcePackKind.DATA_ASSET
                }

                out.add(
                    ResourcePackUiItem(
                        id = id,
                        titleEn = obj.optString("title_en").ifBlank { id },
                        titleBn = obj.optString("title_bn").ifBlank { obj.optString("title_en").ifBlank { id } },
                        descriptionEn = obj.optString("description_en"),
                        descriptionBn = obj.optString("description_bn").ifBlank { obj.optString("description_en") },
                        kind = kind,
                        version = obj.optString("version").ifBlank { "1.0" },
                        approxSizeMb = obj.optDouble("size_mb", 1.0).toFloat().coerceAtLeast(0.01f),
                        fileName = fileName,
                        downloadUrls = urls
                    )
                )
            }
            return out
        }
    }
}
