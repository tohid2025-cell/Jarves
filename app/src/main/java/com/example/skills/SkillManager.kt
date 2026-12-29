package com.example.skills

import android.content.Context
import com.example.diagnostics.JarvisTerminalLog
import com.example.diagnostics.TerminalCategory
import com.example.diagnostics.TerminalStatus
import com.example.model.AppLanguage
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
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Manages app-private skill files (`filesDir/skills/`), HTTPS downloads with cancel
 * support, enable/select toggles, on-demand reading for relevant user prompts, and
 * Terminal event logging (`SKILL_SELECT`, `SKILL_DOWNLOAD`, `SKILL_ACTIVE`).
 */
class SkillManager(
    context: Context
) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val skillsDir: File = File(appContext.filesDir, SKILLS_DIR_NAME).apply { mkdirs() }

    private val _installedSkills = MutableStateFlow(loadRecords())
    val installedSkills: StateFlow<List<InstalledSkillRecord>> = _installedSkills.asStateFlow()

    private val _downloadState = MutableStateFlow<SkillDownloadState>(SkillDownloadState.Idle)
    val downloadState: StateFlow<SkillDownloadState> = _downloadState.asStateFlow()

    private val activeCancelFlags = ConcurrentHashMap<String, AtomicBoolean>()

    suspend fun downloadCatalogSkill(entry: SkillCatalogEntry): Boolean =
        downloadSkillInternal(
            skillId = entry.id,
            displayName = entry.nameEn,
            downloadUrl = entry.downloadUrl,
            keywords = entry.keywords
        )

    suspend fun downloadCustomSkill(rawUrl: String, customName: String = ""): Boolean {
        val trimmedUrl = rawUrl.trim()
        if (!SkillFileSecurity.isAllowedDownloadUrl(trimmedUrl)) {
            val id = SkillFileSecurity.sanitizeId(customName.ifBlank { "custom_skill" })
            _downloadState.value = SkillDownloadState.Failed(id, "HTTPS URL required")
            recordSkillEvent(
                stage = SkillStages.STAGE_SKILL_DOWNLOAD,
                status = TerminalStatus.FAIL,
                message = "SKILL_DOWNLOAD id=$id status=failed reason=invalid_url"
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
            keywords = listOf(safeId.replace('_', ' '), derivedName.lowercase())
        )
    }

    private suspend fun downloadSkillInternal(
        skillId: String,
        displayName: String,
        downloadUrl: String,
        keywords: List<String>
    ): Boolean = withContext(Dispatchers.IO) {
        val safeId = SkillFileSecurity.sanitizeId(skillId)
        val fileName = SkillFileSecurity.sanitizeFileName(safeId)
        if (!SkillFileSecurity.isAllowedDownloadUrl(downloadUrl)) {
            _downloadState.value = SkillDownloadState.Failed(safeId, "HTTPS URL required")
            recordSkillEvent(
                stage = SkillStages.STAGE_SKILL_DOWNLOAD,
                status = TerminalStatus.FAIL,
                message = "SKILL_DOWNLOAD id=$safeId status=failed reason=invalid_url"
            )
            return@withContext false
        }
        val finalFile = SkillFileSecurity.resolveSafeSkillFile(skillsDir, fileName)
            ?: run {
                _downloadState.value = SkillDownloadState.Failed(safeId, "Invalid file path")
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
            skillsDir.mkdirs()
            conn = (URL(downloadUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 20_000
                instanceFollowRedirects = true
                setRequestProperty("Accept", "text/markdown, text/plain, */*")
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                partFile.delete()
                _downloadState.value = SkillDownloadState.Failed(safeId, "HTTP $code")
                recordSkillEvent(
                    stage = SkillStages.STAGE_SKILL_DOWNLOAD,
                    status = TerminalStatus.FAIL,
                    message = "SKILL_DOWNLOAD id=$safeId status=failed reason=http_$code",
                    httpStatus = code
                )
                return@withContext false
            }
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
                                stage = SkillStages.STAGE_SKILL_DOWNLOAD,
                                status = TerminalStatus.WARN,
                                message = "SKILL_DOWNLOAD id=$safeId status=cancelled"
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
                                stage = SkillStages.STAGE_SKILL_DOWNLOAD,
                                status = TerminalStatus.FAIL,
                                message = "SKILL_DOWNLOAD id=$safeId status=failed reason=size_limit"
                            )
                            return@withContext false
                        }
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
                    stage = SkillStages.STAGE_SKILL_DOWNLOAD,
                    status = TerminalStatus.FAIL,
                    message = "SKILL_DOWNLOAD id=$safeId status=failed reason=empty"
                )
                return@withContext false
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
                downloadedAtMs = System.currentTimeMillis(),
                byteSize = finalFile.length(),
                enabled = existing?.enabled ?: true,
                keywords = keywords
            )
            upsertRecord(record)
            _downloadState.value = SkillDownloadState.Completed(safeId, record.byteSize)
            recordSkillEvent(
                stage = SkillStages.STAGE_SKILL_DOWNLOAD,
                status = TerminalStatus.OK,
                message = "SKILL_DOWNLOAD id=$safeId status=completed bytes=${record.byteSize}"
            )
            true
        } catch (t: Throwable) {
            partFile.delete()
            if (cancelFlag.get()) {
                _downloadState.value = SkillDownloadState.Cancelled(safeId)
                recordSkillEvent(
                    stage = SkillStages.STAGE_SKILL_DOWNLOAD,
                    status = TerminalStatus.WARN,
                    message = "SKILL_DOWNLOAD id=$safeId status=cancelled"
                )
            } else {
                val reason = t.message?.take(80)?.ifBlank { t.javaClass.simpleName } ?: t.javaClass.simpleName
                _downloadState.value = SkillDownloadState.Failed(safeId, reason)
                recordSkillEvent(
                    stage = SkillStages.STAGE_SKILL_DOWNLOAD,
                    status = TerminalStatus.FAIL,
                    message = "SKILL_DOWNLOAD id=$safeId status=failed reason=$reason"
                )
            }
            false
        } finally {
            conn?.disconnect()
            activeCancelFlags.remove(safeId)
        }
    }

    fun cancelDownload(skillId: String? = null) {
        if (skillId != null) {
            val safeId = SkillFileSecurity.sanitizeId(skillId)
            activeCancelFlags[safeId]?.set(true)
            File(skillsDir, "${SkillFileSecurity.sanitizeFileName(safeId)}.part").delete()
            _downloadState.value = SkillDownloadState.Cancelled(safeId)
            recordSkillEvent(
                stage = SkillStages.STAGE_SKILL_DOWNLOAD,
                status = TerminalStatus.WARN,
                message = "SKILL_DOWNLOAD id=$safeId status=cancel_requested"
            )
        } else {
            activeCancelFlags.forEach { (id, flag) ->
                flag.set(true)
                File(skillsDir, "${SkillFileSecurity.sanitizeFileName(id)}.part").delete()
                recordSkillEvent(
                    stage = SkillStages.STAGE_SKILL_DOWNLOAD,
                    status = TerminalStatus.WARN,
                    message = "SKILL_DOWNLOAD id=$id status=cancel_requested"
                )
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
        current[idx] = current[idx].copy(enabled = enabled)
        _installedSkills.value = current
        saveRecords(current)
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

    /**
     * Reads relevant enabled skill `.md` files ONLY when needed for [userMessage],
     * logging `SKILL_ACTIVE` for each injected skill (never logging file contents).
     */
    fun resolveActiveSkillsPromptBlock(userMessage: String, language: AppLanguage): String {
        val relevant = SkillPromptInjector.findRelevantSkills(_installedSkills.value, userMessage)
        if (relevant.isEmpty()) return ""
        val loaded = relevant.mapNotNull { record ->
            val content = SkillPromptInjector.readSkillContentSafely(skillsDir, record)
            if (content.isBlank()) {
                null
            } else {
                recordSkillEvent(
                    stage = SkillStages.STAGE_SKILL_ACTIVE,
                    status = TerminalStatus.OK,
                    message = "SKILL_ACTIVE id=${record.id} file=${record.fileName} chars=${content.length}"
                )
                record to content
            }
        }
        return SkillPromptInjector.formatActiveSkillsBlock(loaded, language)
    }

    /**
     * Saves a skill markdown file locally inside `filesDir/skills/` (used for verified
     * local import or JVM tests).
     */
    fun saveSkillFileLocally(
        skillId: String,
        displayName: String,
        markdownContent: String,
        keywords: List<String> = emptyList(),
        enabled: Boolean = true
    ): InstalledSkillRecord? {
        val safeId = SkillFileSecurity.sanitizeId(skillId)
        val fileName = SkillFileSecurity.sanitizeFileName(safeId)
        val target = SkillFileSecurity.resolveSafeSkillFile(skillsDir, fileName) ?: return null
        skillsDir.mkdirs()
        target.writeText(markdownContent, Charsets.UTF_8)
        val record = InstalledSkillRecord(
            id = safeId,
            name = displayName,
            fileName = fileName,
            localPath = target.absolutePath,
            sourceUrl = "local://$fileName",
            downloadedAtMs = System.currentTimeMillis(),
            byteSize = target.length(),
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
                .put("downloadedAtMs", rec.downloadedAtMs)
                .put("byteSize", rec.byteSize)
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
                                downloadedAtMs = obj.optLong("downloadedAtMs"),
                                byteSize = obj.optLong("byteSize", safeFile.length()),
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
        private const val KEY_RECORDS = "installed_skills_v1"
        private const val SKILLS_DIR_NAME = "skills"
    }
}
