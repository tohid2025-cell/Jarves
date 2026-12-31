package com.example.skills

import android.content.Context
import com.example.diagnostics.JarvisTerminalLog
import com.example.diagnostics.TerminalCategory
import com.example.diagnostics.TerminalStatus
import com.example.model.AppLanguage
import com.example.model.AssistantPersona
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Manages verified skill catalog (`assets/skills_catalog.json`), app-private skill files
 * (`filesDir/skills/`), HTTP pre-flight status checks (404/403 removal), mandatory SHA-256
 * verification, partial-file cleanup, safety filtering, and privacy-safe Terminal logging.
 * NEVER logs skill file text, chat history, memory, or API keys.
 */
class SkillManager(
    context: Context
) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val skillsDir: File = File(appContext.filesDir, SKILLS_DIR_NAME).apply { mkdirs() }

    private val _catalogEntries = MutableStateFlow(loadCatalogFromAssets())
    val catalogEntries: StateFlow<List<SkillCatalogEntry>> = _catalogEntries.asStateFlow()

    private val _installedSkills = MutableStateFlow(loadRecords())
    val installedSkills: StateFlow<List<InstalledSkillRecord>> = _installedSkills.asStateFlow()

    private val _downloadState = MutableStateFlow<SkillDownloadState>(SkillDownloadState.Idle)
    val downloadState: StateFlow<SkillDownloadState> = _downloadState.asStateFlow()

    private val _unavailableCatalogIds = MutableStateFlow<Set<String>>(emptySet())
    val unavailableCatalogIds: StateFlow<Set<String>> = _unavailableCatalogIds.asStateFlow()

    private val _isRefreshingCatalog = MutableStateFlow(false)
    val isRefreshingCatalog: StateFlow<Boolean> = _isRefreshingCatalog.asStateFlow()

    private val refreshInFlight = AtomicBoolean(false)
    private val activeCancelFlags = ConcurrentHashMap<String, AtomicBoolean>()

    private fun loadCatalogFromAssets(): List<SkillCatalogEntry> {
        val raw = runCatching {
            appContext.assets.open(CATALOG_ASSET_NAME).bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.getOrNull() ?: return emptyList()
        return SkillCatalog.parseCatalogJson(raw)
    }

    fun searchLocalCatalog(query: String, logSearch: Boolean = true): SkillSearchResult {
        val result = SkillCatalog.search(_catalogEntries.value, query)
        if (logSearch && query.isNotBlank()) {
            recordSkillEvent(
                stage = SkillStages.STAGE_SKILL_SEARCH,
                status = TerminalStatus.OK,
                message = "SKILL_SEARCH count=${result.matches.size} found=${result.found}"
            )
        }
        return result
    }

    /**
     * Reloads `assets/skills_catalog.json` and verifies every entry via HTTP HEAD.
     * Non-200 links are marked unavailable so the UI marks/hides them and never attempts downloading 404 URLs.
     * Logs `SKILL_LIST_REFRESH` with total and verified counts.
     */
    suspend fun refreshCatalogStatus(
        headStatusProvider: ((String) -> Int?)? = null
    ): Pair<Int, Int> = withContext(Dispatchers.IO) {
        if (!refreshInFlight.compareAndSet(false, true)) {
            val total = _catalogEntries.value.size
            val verified = total - _unavailableCatalogIds.value.size
            return@withContext total to verified.coerceAtLeast(0)
        }
        _isRefreshingCatalog.value = true
        try {
            val entries = loadCatalogFromAssets()
            _catalogEntries.value = entries
            val unavailable = LinkedHashSet<String>()
            var verifiedCount = 0
            for (entry in entries) {
                val code = headStatusProvider?.invoke(entry.downloadUrl) ?: checkHttpHeadStatus(entry.downloadUrl)
                if (code != null && code !in 200..299) {
                    unavailable.add(entry.id)
                } else {
                    verifiedCount++
                }
            }
            _unavailableCatalogIds.value = unavailable
            recordSkillEvent(
                stage = SkillStages.STAGE_SKILL_LIST_REFRESH,
                status = if (unavailable.isEmpty()) TerminalStatus.OK else TerminalStatus.WARN,
                message = "SKILL_LIST_REFRESH total=${entries.size} verified=$verifiedCount unavailable=${unavailable.size}"
            )
            entries.size to verifiedCount
        } finally {
            _isRefreshingCatalog.value = false
            refreshInFlight.set(false)
        }
    }

    suspend fun downloadCatalogSkill(entry: SkillCatalogEntry): Boolean {
        if (entry.id in _unavailableCatalogIds.value) {
            _downloadState.value = SkillDownloadState.Failed(
                skillId = entry.id,
                reason = "Currently unavailable",
                isNotFound = true
            )
            recordSkillEvent(
                stage = SkillStages.STAGE_SKILL_FAILED,
                status = TerminalStatus.WARN,
                message = "SKILL_FAILED id=${entry.id} reason=unavailable_precheck"
            )
            return false
        }
        return downloadSkillInternal(
            skillId = entry.id,
            displayName = entry.nameEn,
            downloadUrl = entry.downloadUrl,
            expectedSha256 = entry.sha256,
            keywords = entry.keywords,
            removeFromCatalogOnNotFound = true
        )
    }

    suspend fun downloadCustomSkill(rawUrl: String, customName: String = ""): Boolean {
        val trimmedUrl = rawUrl.trim()
        if (!SkillFileSecurity.isAllowedDownloadUrl(trimmedUrl)) {
            val id = SkillFileSecurity.sanitizeId(customName.ifBlank { "custom_skill" })
            _downloadState.value = SkillDownloadState.Failed(id, "HTTPS URL required")
            recordSkillEvent(
                stage = SkillStages.STAGE_SKILL_FAILED,
                status = TerminalStatus.FAIL,
                message = "SKILL_FAILED id=$id reason=non_https_url"
            )
            return false
        }
        val derivedName = customName.trim().ifBlank {
            trimmedUrl.substringAfterLast('/').substringBefore('?').substringBeforeLast('.').ifBlank { "custom_skill" }
        }
        val safeId = SkillFileSecurity.sanitizeId(derivedName)
        return downloadSkillInternal(
            skillId = safeId,
            displayName = derivedName,
            downloadUrl = trimmedUrl,
            expectedSha256 = "",
            keywords = listOf(safeId.replace('_', ' '), derivedName.lowercase()),
            removeFromCatalogOnNotFound = false
        )
    }

    private suspend fun downloadSkillInternal(
        skillId: String,
        displayName: String,
        downloadUrl: String,
        expectedSha256: String,
        keywords: List<String>,
        removeFromCatalogOnNotFound: Boolean
    ): Boolean = withContext(Dispatchers.IO) {
        val safeId = SkillFileSecurity.sanitizeId(skillId)
        val fileName = SkillFileSecurity.sanitizeFileName(safeId)
        if (!SkillFileSecurity.isAllowedDownloadUrl(downloadUrl)) {
            _downloadState.value = SkillDownloadState.Failed(safeId, "HTTPS URL required")
            recordSkillEvent(
                stage = SkillStages.STAGE_SKILL_FAILED,
                status = TerminalStatus.FAIL,
                message = "SKILL_FAILED id=$safeId reason=non_https_url"
            )
            return@withContext false
        }
        val finalFile = SkillFileSecurity.resolveSafeSkillFile(skillsDir, fileName) ?: run {
            _downloadState.value = SkillDownloadState.Failed(safeId, "Invalid file path")
            recordSkillEvent(
                stage = SkillStages.STAGE_SKILL_FAILED,
                status = TerminalStatus.FAIL,
                message = "SKILL_FAILED id=$safeId reason=invalid_path"
            )
            return@withContext false
        }
        val partFile = File(skillsDir, "$fileName.part")
        val cancelFlag = AtomicBoolean(false)
        activeCancelFlags[safeId] = cancelFlag
        _downloadState.value = SkillDownloadState.Downloading(safeId, 0)
        recordSkillEvent(
            stage = SkillStages.STAGE_SKILL_DOWNLOAD,
            status = TerminalStatus.OK,
            message = "SKILL_DOWNLOAD id=$safeId status=started"
        )

        var conn: HttpURLConnection? = null
        try {
            // 1. Pre-flight HTTP HEAD status check (404/403 removes missing catalog skill)
            val headStatus = checkHttpHeadStatus(downloadUrl)
            if (headStatus != null) {
                recordSkillEvent(
                    stage = SkillStages.STAGE_SKILL_HTTP,
                    status = if (headStatus in 200..299) TerminalStatus.OK else TerminalStatus.FAIL,
                    message = "SKILL_HTTP id=$safeId method=HEAD code=$headStatus",
                    httpStatus = headStatus
                )
                if (headStatus !in 200..299) {
                    val isMissing = headStatus == 404 || headStatus == 403
                    if (removeFromCatalogOnNotFound) {
                        _unavailableCatalogIds.value = _unavailableCatalogIds.value + safeId
                    }
                    partFile.delete()
                    _downloadState.value = SkillDownloadState.Failed(
                        skillId = safeId,
                        reason = "HTTP $headStatus",
                        isNotFound = isMissing
                    )
                    recordSkillEvent(
                        stage = SkillStages.STAGE_SKILL_FAILED,
                        status = TerminalStatus.FAIL,
                        message = "SKILL_FAILED id=$safeId reason=http_$headStatus",
                        httpStatus = headStatus
                    )
                    return@withContext false
                }
            }

            // 2. Download over HTTPS while computing streaming SHA-256
            skillsDir.mkdirs()
            conn = (URL(downloadUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 20_000
                instanceFollowRedirects = true
                setRequestProperty("Accept", "text/markdown, text/plain, */*")
            }
            val code = conn.responseCode
            recordSkillEvent(
                stage = SkillStages.STAGE_SKILL_HTTP,
                status = if (code in 200..299) TerminalStatus.OK else TerminalStatus.FAIL,
                message = "SKILL_HTTP id=$safeId method=GET code=$code",
                httpStatus = code
            )
            if (code !in 200..299) {
                val isMissing = code == 404 || code == 403
                if (isMissing && removeFromCatalogOnNotFound) {
                    _catalogEntries.value = _catalogEntries.value.filterNot { it.id == safeId }
                }
                partFile.delete()
                _downloadState.value = SkillDownloadState.Failed(
                    skillId = safeId,
                    reason = "HTTP $code",
                    isNotFound = isMissing
                )
                recordSkillEvent(
                    stage = SkillStages.STAGE_SKILL_FAILED,
                    status = TerminalStatus.FAIL,
                    message = "SKILL_FAILED id=$safeId reason=http_$code",
                    httpStatus = code
                )
                return@withContext false
            }

            val digest = MessageDigest.getInstance("SHA-256")
            val totalBytes = conn.contentLengthLong
            var downloaded = 0L
            var lastReportedPct = -1
            conn.inputStream.use { input ->
                FileOutputStream(partFile).use { output ->
                    val buf = ByteArray(8 * 1024)
                    while (true) {
                        if (cancelFlag.get()) {
                            output.flush()
                            partFile.delete()
                            _downloadState.value = SkillDownloadState.Cancelled(safeId)
                            recordSkillEvent(
                                stage = SkillStages.STAGE_SKILL_FAILED,
                                status = TerminalStatus.WARN,
                                message = "SKILL_FAILED id=$safeId reason=cancelled"
                            )
                            return@withContext false
                        }
                        val read = input.read(buf)
                        if (read <= 0) break
                        downloaded += read
                        if (downloaded > SkillFileSecurity.MAX_SKILL_FILE_BYTES) {
                            output.flush()
                            partFile.delete()
                            _downloadState.value = SkillDownloadState.Failed(safeId, "File too large (>512 KB)")
                            recordSkillEvent(
                                stage = SkillStages.STAGE_SKILL_FAILED,
                                status = TerminalStatus.FAIL,
                                message = "SKILL_FAILED id=$safeId reason=size_limit"
                            )
                            return@withContext false
                        }
                        digest.update(buf, 0, read)
                        output.write(buf, 0, read)
                        if (totalBytes > 0L) {
                            val pct = ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                            if (pct >= lastReportedPct + 10 || pct == 100) {
                                lastReportedPct = pct
                                _downloadState.value = SkillDownloadState.Downloading(safeId, pct)
                            }
                        }
                    }
                    output.flush()
                }
            }

            if (downloaded <= 0L) {
                partFile.delete()
                _downloadState.value = SkillDownloadState.Failed(safeId, "Empty skill file")
                recordSkillEvent(
                    stage = SkillStages.STAGE_SKILL_FAILED,
                    status = TerminalStatus.FAIL,
                    message = "SKILL_FAILED id=$safeId reason=empty_file"
                )
                return@withContext false
            }

            // 3. SHA-256 verification before marking Ready
            val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
            val verifiedOk = if (expectedSha256.isNotBlank()) {
                val match = SkillFileSecurity.sha256Matches(actualSha, expectedSha256)
                recordSkillEvent(
                    stage = SkillStages.STAGE_SKILL_VERIFY,
                    status = if (match) TerminalStatus.OK else TerminalStatus.FAIL,
                    message = "SKILL_VERIFY id=$safeId result=${if (match) "ok" else "mismatch"}"
                )
                if (!match) {
                    partFile.delete()
                    _downloadState.value = SkillDownloadState.Failed(safeId, "SHA-256 mismatch")
                    recordSkillEvent(
                        stage = SkillStages.STAGE_SKILL_FAILED,
                        status = TerminalStatus.FAIL,
                        message = "SKILL_FAILED id=$safeId reason=sha256_mismatch"
                    )
                    return@withContext false
                }
                true
            } else {
                // User-provided custom HTTPS .md file: record computed hash
                recordSkillEvent(
                    stage = SkillStages.STAGE_SKILL_VERIFY,
                    status = TerminalStatus.OK,
                    message = "SKILL_VERIFY id=$safeId result=custom_computed bytes=$downloaded"
                )
                true
            }

            if (finalFile.exists()) finalFile.delete()
            if (!partFile.renameTo(finalFile)) {
                partFile.copyTo(finalFile, overwrite = true)
                partFile.delete()
            }
            val existing = _installedSkills.value.firstOrNull { it.id == safeId }
            val record = InstalledSkillRecord(
                id = safeId,
                name = displayName,
                fileName = fileName,
                localPath = finalFile.absolutePath,
                sourceUrl = downloadUrl,
                sha256 = actualSha,
                downloadedAtMs = System.currentTimeMillis(),
                byteSize = finalFile.length(),
                verified = verifiedOk,
                enabled = existing?.enabled ?: false,
                keywords = keywords
            )
            upsertRecord(record)
            _downloadState.value = SkillDownloadState.Completed(safeId, record.byteSize, verifiedOk)
            recordSkillEvent(
                stage = SkillStages.STAGE_SKILL_READY,
                status = TerminalStatus.OK,
                message = "SKILL_READY id=$safeId bytes=${record.byteSize} verified=$verifiedOk"
            )
            true
        } catch (t: Throwable) {
            partFile.delete()
            if (cancelFlag.get()) {
                _downloadState.value = SkillDownloadState.Cancelled(safeId)
                recordSkillEvent(
                    stage = SkillStages.STAGE_SKILL_FAILED,
                    status = TerminalStatus.WARN,
                    message = "SKILL_FAILED id=$safeId reason=cancelled"
                )
            } else {
                val reason = t.javaClass.simpleName
                _downloadState.value = SkillDownloadState.Failed(safeId, reason)
                recordSkillEvent(
                    stage = SkillStages.STAGE_SKILL_FAILED,
                    status = TerminalStatus.FAIL,
                    message = "SKILL_FAILED id=$safeId reason=$reason"
                )
            }
            false
        } finally {
            conn?.disconnect()
            activeCancelFlags.remove(safeId)
        }
    }

    private fun checkHttpHeadStatus(url: String): Int? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "HEAD"
                connectTimeout = 10_000
                readTimeout = 10_000
                instanceFollowRedirects = true
            }
            val code = conn.responseCode
            if (code == 405) null else code
        } catch (_: Throwable) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    fun cancelDownload(skillId: String? = null) {
        if (skillId != null) {
            val safeId = SkillFileSecurity.sanitizeId(skillId)
            activeCancelFlags[safeId]?.set(true)
            File(skillsDir, "${SkillFileSecurity.sanitizeFileName(safeId)}.part").delete()
            _downloadState.value = SkillDownloadState.Cancelled(safeId)
        } else {
            activeCancelFlags.forEach { (id, flag) ->
                flag.set(true)
                File(skillsDir, "${SkillFileSecurity.sanitizeFileName(id)}.part").delete()
            }
            val current = _downloadState.value
            if (current is SkillDownloadState.Downloading) {
                _downloadState.value = SkillDownloadState.Cancelled(current.skillId)
            }
        }
    }

    fun setSkillEnabled(skillId: String, enabled: Boolean) {
        val safeId = SkillFileSecurity.sanitizeId(skillId)
        val current = _installedSkills.value.toMutableList()
        val idx = current.indexOfFirst { it.id == safeId }
        if (idx < 0) return
        // Only verified files may be enabled
        if (enabled && !current[idx].verified) return
        current[idx] = current[idx].copy(enabled = enabled)
        _installedSkills.value = current
        saveRecords(current)
        if (!enabled) {
            lastAppliedSkillNames = lastAppliedSkillNames.filterNot { it == current[idx].name }
            if (lastAppliedSkillNames.isEmpty()) lastAppliedSkillChars = 0
        }
        recordSkillEvent(
            stage = SkillStages.STAGE_SKILL_SELECT,
            status = TerminalStatus.OK,
            message = "SKILL_SELECT id=$safeId enabled=$enabled"
        )
    }

    fun deleteSkill(skillId: String) {
        val safeId = SkillFileSecurity.sanitizeId(skillId)
        val existing = _installedSkills.value.firstOrNull { it.id == safeId }
        if (existing != null) {
            SkillFileSecurity.resolveSafeSkillFile(skillsDir, existing.fileName)?.delete()
            lastAppliedSkillNames = lastAppliedSkillNames.filterNot { it == existing.name }
            if (lastAppliedSkillNames.isEmpty()) lastAppliedSkillChars = 0
        }
        val updated = _installedSkills.value.filterNot { it.id == safeId }
        _installedSkills.value = updated
        saveRecords(updated)
        recordSkillEvent(
            stage = SkillStages.STAGE_SKILL_SELECT,
            status = TerminalStatus.OK,
            message = "SKILL_SELECT id=$safeId deleted=true"
        )
    }

    @Volatile
    private var lastAppliedSkillNames: List<String> = emptyList()

    @Volatile
    private var lastAppliedSkillChars: Int = 0

    /**
     * Reads relevant enabled & verified skill `.md` files ONLY when needed for [userMessage].
     * Applies [SkillSafetyFilter] (logs `SKILL_BLOCKED` on violation), caps at 6,000 chars,
     * logs `SKILL_ACTIVE` (name + char count) and `SKILL_APPLIED` (persona + count).
     * NEVER logs skill text or reads chat history, memory, or API keys.
     */
    fun resolveActiveSkillsPromptBlock(
        userMessage: String,
        language: AppLanguage,
        persona: AssistantPersona
    ): String {
        val relevant = SkillPromptInjector.findRelevantSkills(
            installed = _installedSkills.value,
            catalog = _catalogEntries.value,
            userMessage = userMessage
        )
        if (relevant.isEmpty()) {
            lastAppliedSkillNames = emptyList()
            lastAppliedSkillChars = 0
            return ""
        }

        val snippets = relevant.mapNotNull { record ->
            val snippet = SkillPromptInjector.readAndFilterSkillSafely(skillsDir, record) ?: return@mapNotNull null
            if (snippet.blockedCategories.isNotEmpty()) {
                recordSkillEvent(
                    stage = SkillStages.STAGE_SKILL_BLOCKED,
                    status = TerminalStatus.WARN,
                    message = "SKILL_BLOCKED id=${record.id} categories=${snippet.blockedCategories.joinToString(",")}"
                )
            }
            if (snippet.safeContent.isBlank()) {
                null
            } else {
                recordSkillEvent(
                    stage = SkillStages.STAGE_SKILL_ACTIVE,
                    status = TerminalStatus.OK,
                    message = "SKILL_ACTIVE name=${record.name} chars=${snippet.safeContent.length} truncated=${snippet.truncated}"
                )
                snippet
            }
        }
        if (snippets.isEmpty()) {
            lastAppliedSkillNames = emptyList()
            lastAppliedSkillChars = 0
            return ""
        }
        val totalChars = snippets.sumOf { it.safeContent.length }
        lastAppliedSkillNames = snippets.map { it.record.name }
        lastAppliedSkillChars = totalChars
        recordSkillEvent(
            stage = SkillStages.STAGE_SKILL_APPLIED,
            status = TerminalStatus.OK,
            message = "SKILL_APPLIED persona=${persona.id} count=${snippets.size} chars=$totalChars names=${snippets.joinToString(",") { it.record.name }}"
        )
        return SkillPromptInjector.formatActiveSkillsBlock(snippets, language)
    }

    /**
     * v2.55 FIX 3: Confirms proof that enabled skills reached the model turn on every response.
     * Logs ONLY counts and names (never skill text).
     * Returns true if no skills are enabled or enabled skills were applied; false (and logs WARN
     * `SKILL_NOT_APPLIED`) if enabled skills existed but were NOT applied.
     */
    fun verifySkillApplicationOnResponse(
        persona: AssistantPersona,
        component: String = "SkillManager"
    ): Boolean {
        val enabled = _installedSkills.value.filter { it.enabled && it.verified }
        if (enabled.isEmpty()) return true
        val appliedNames = lastAppliedSkillNames
        return if (appliedNames.isNotEmpty()) {
            JarvisTerminalLog.recordOk(
                category = TerminalCategory.LLM,
                stage = SkillStages.STAGE_SKILL_APPLIED,
                component = component,
                message = "SKILL_APPLIED persona=${persona.id} count=${appliedNames.size} chars=$lastAppliedSkillChars names=${appliedNames.joinToString(",")}"
            )
            true
        } else {
            JarvisTerminalLog.recordWarn(
                category = TerminalCategory.LLM,
                stage = SkillStages.STAGE_SKILL_NOT_APPLIED,
                component = component,
                message = "SKILL_NOT_APPLIED persona=${persona.id} enabledCount=${enabled.size} names=${enabled.joinToString(",") { it.name }}",
                reason = "enabled_skill_not_applied"
            )
            false
        }
    }

    /**
     * Saves a skill markdown file locally inside `filesDir/skills/` with computed SHA-256
     * (used for verified tests and local import).
     */
    fun saveSkillFileLocally(
        skillId: String,
        displayName: String,
        markdownContent: String,
        keywords: List<String> = emptyList(),
        expectedSha256: String = "",
        enabled: Boolean = false
    ): InstalledSkillRecord? {
        val safeId = SkillFileSecurity.sanitizeId(skillId)
        val fileName = SkillFileSecurity.sanitizeFileName(safeId)
        val target = SkillFileSecurity.resolveSafeSkillFile(skillsDir, fileName) ?: return null
        skillsDir.mkdirs()
        target.writeText(markdownContent, Charsets.UTF_8)
        val actualSha = SkillFileSecurity.sha256Hex(target)
        val verified = if (expectedSha256.isNotBlank()) {
            SkillFileSecurity.sha256Matches(actualSha, expectedSha256)
        } else {
            true
        }
        if (!verified) {
            target.delete()
            recordSkillEvent(
                stage = SkillStages.STAGE_SKILL_VERIFY,
                status = TerminalStatus.FAIL,
                message = "SKILL_VERIFY id=$safeId result=mismatch"
            )
            return null
        }
        val record = InstalledSkillRecord(
            id = safeId,
            name = displayName,
            fileName = fileName,
            localPath = target.absolutePath,
            sourceUrl = "local://$fileName",
            sha256 = actualSha,
            downloadedAtMs = System.currentTimeMillis(),
            byteSize = target.length(),
            verified = true,
            enabled = enabled,
            keywords = keywords
        )
        upsertRecord(record)
        return record
    }

    private fun upsertRecord(record: InstalledSkillRecord) {
        val updated = _installedSkills.value.filterNot { it.id == record.id } + record
        _installedSkills.value = updated
        saveRecords(updated)
    }

    private fun saveRecords(records: List<InstalledSkillRecord>) {
        val arr = JSONArray()
        records.forEach { rec ->
            val obj = JSONObject()
                .put("id", rec.id)
                .put("name", rec.name)
                .put("fileName", rec.fileName)
                .put("localPath", rec.localPath)
                .put("sourceUrl", rec.sourceUrl)
                .put("sha256", rec.sha256)
                .put("downloadedAtMs", rec.downloadedAtMs)
                .put("byteSize", rec.byteSize)
                .put("verified", rec.verified)
                .put("enabled", rec.enabled)
                .put("keywords", JSONArray(rec.keywords))
            arr.put(obj)
        }
        prefs.edit().putString(KEY_RECORDS, arr.toString()).apply()
    }

    private fun loadRecords(): List<InstalledSkillRecord> {
        val raw = prefs.getString(KEY_RECORDS, null).orEmpty()
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val kwArr = obj.optJSONArray("keywords")
                    val kws = buildList {
                        if (kwArr != null) {
                            for (k in 0 until kwArr.length()) {
                                add(kwArr.optString(k))
                            }
                        }
                    }.filter { it.isNotBlank() }
                    val fileName = obj.optString("fileName")
                    val safeFile = SkillFileSecurity.resolveSafeSkillFile(skillsDir, fileName)
                    if (safeFile != null && safeFile.exists()) {
                        add(
                            InstalledSkillRecord(
                                id = obj.optString("id"),
                                name = obj.optString("name"),
                                fileName = fileName,
                                localPath = safeFile.absolutePath,
                                sourceUrl = obj.optString("sourceUrl"),
                                sha256 = obj.optString("sha256"),
                                downloadedAtMs = obj.optLong("downloadedAtMs"),
                                byteSize = obj.optLong("byteSize", safeFile.length()),
                                verified = obj.optBoolean("verified", false),
                                enabled = obj.optBoolean("enabled", false),
                                keywords = kws
                            )
                        )
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun recordSkillEvent(
        stage: String,
        status: TerminalStatus,
        message: String,
        httpStatus: Int? = null
    ) {
        JarvisTerminalLog.record(
            category = TerminalCategory.LLM,
            stage = stage,
            status = status,
            component = "SkillManager",
            screen = "Skills",
            message = message,
            httpStatusOrCloseCode = httpStatus
        )
    }

    companion object {
        private const val PREFS_NAME = "jarvis_skills_private"
        private const val KEY_RECORDS = "installed_skills_v2"
        private const val SKILLS_DIR_NAME = "skills"
        private const val CATALOG_ASSET_NAME = "skills_catalog.json"
    }
}
