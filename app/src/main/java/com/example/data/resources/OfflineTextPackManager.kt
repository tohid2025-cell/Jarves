package com.example.data.resources

import android.content.Context
import android.net.Uri
import com.example.data.network.EthernetAwareHttpFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Plain-text-only offline resource pack item.
 * No images or audio are ever stored inside resource packs.
 */
data class OfflinePackItem(
    val title: String,
    val date: String,
    val sourceUrl: String,
    val sourceName: String = "",
    val license: String,
    val language: String,
    val shortText: String,
    val kind: String = "fact" // "fact" or "news"
)

data class OfflineTextPack(
    val fileName: String,
    val packName: String,
    val packDate: String,
    val license: String,
    val language: String,
    val items: List<OfflinePackItem>
)

sealed class WikiPackBuildState {
    data object Idle : WikiPackBuildState()
    data class Running(val current: Int, val total: Int, val pageTitle: String) : WikiPackBuildState()
    data class Done(val fileName: String, val pageCount: Int) : WikiPackBuildState()
    data object Cancelled : WikiPackBuildState()
    data class Failed(val reason: String) : WikiPackBuildState()
}

data class PackRecallHit(
    val item: OfflinePackItem,
    val packFileName: String,
    val packDate: String,
    val score: Float
)

/**
 * Manages plain-text offline resource packs stored privately in filesDir/offline_packs/.
 * Packs are never kept in the git repo and survive Clear Cache.
 */
class OfflineTextPackManager(private val context: Context) {

    private val client = EthernetAwareHttpFactory.createBuilder(
        context = context,
        connectTimeoutSeconds = 15,
        readTimeoutSeconds = 30
    ).build()

    private val packsDir: File
        get() = File(context.filesDir, "offline_packs").apply { mkdirs() }

    private val _packs = MutableStateFlow<List<OfflineTextPack>>(emptyList())
    val packs: StateFlow<List<OfflineTextPack>> = _packs.asStateFlow()

    private val _wikiBuildState = MutableStateFlow<WikiPackBuildState>(WikiPackBuildState.Idle)
    val wikiBuildState: StateFlow<WikiPackBuildState> = _wikiBuildState.asStateFlow()

    init {
        refreshPacks()
    }

    fun refreshPacks() {
        val loaded = packsDir.listFiles()
            ?.filter { it.isFile && it.name.endsWith(".json", ignoreCase = true) }
            ?.sortedByDescending { it.lastModified() }
            ?.mapNotNull { file ->
                try {
                    parsePackJson(file.name, file.readText(Charsets.UTF_8))
                } catch (_: Exception) {
                    null
                }
            }
            .orEmpty()
        _packs.value = loaded
    }

    fun resetWikiBuildState() {
        _wikiBuildState.value = WikiPackBuildState.Idle
    }

    fun deletePack(fileName: String): Boolean {
        val target = safePackFile(fileName) ?: return false
        val deleted = if (target.exists()) target.delete() else false
        refreshPacks()
        return deleted
    }

    suspend fun importFromUri(uri: Uri, fallbackName: String = "imported-pack.json"): Result<OfflineTextPack> =
        withContext(Dispatchers.IO) {
            try {
                val raw = context.contentResolver.openInputStream(uri)?.use { input ->
                    val bytes = input.readBytes()
                    if (bytes.size > MAX_PACK_BYTES) {
                        return@withContext Result.failure(IllegalArgumentException("Pack file exceeds 8 MB text limit"))
                    }
                    String(bytes, Charsets.UTF_8)
                } ?: return@withContext Result.failure(IllegalStateException("Could not open selected file"))

                val safeName = sanitizePackFileName(fallbackName)
                val pack = parsePackJson(safeName, raw)
                    ?: return@withContext Result.failure(IllegalArgumentException("Invalid JSON pack format"))

                savePackInternal(pack)
                Result.success(pack)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun downloadPackFromUrl(rawUrl: String): Result<OfflineTextPack> = withContext(Dispatchers.IO) {
        val trimmed = rawUrl.trim()
        if (!isValidHttpUrl(trimmed)) {
            return@withContext Result.failure(IllegalArgumentException("Invalid http/https URL"))
        }
        try {
            val request = Request.Builder()
                .url(trimmed)
                .addHeader("User-Agent", "Jarvis-Android-App")
                .build()
            val bodyText = client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("HTTP ${resp.code}"))
                }
                val bytes = resp.body?.bytes() ?: return@withContext Result.failure(IllegalStateException("Empty response"))
                if (bytes.size > MAX_PACK_BYTES) {
                    return@withContext Result.failure(IllegalArgumentException("Pack exceeds 8 MB text limit"))
                }
                String(bytes, Charsets.UTF_8)
            }
            val rawName = trimmed.substringBefore("?").substringBefore("#").substringAfterLast('/')
            val safeName = sanitizePackFileName(rawName.ifBlank { "downloaded-pack.json" })
            val pack = parsePackJson(safeName, bodyText)
                ?: return@withContext Result.failure(IllegalArgumentException("Invalid JSON pack format"))
            savePackInternal(pack)
            Result.success(pack)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun addApprovedNewsItem(
        title: String,
        date: String,
        sourceName: String,
        link: String,
        approvedSummary: String,
        language: String
    ): Result<OfflineTextPack> = withContext(Dispatchers.IO) {
        val cleanTitle = title.trim()
        val cleanSummary = approvedSummary.trim().take(800)
        if (cleanTitle.isEmpty() || cleanSummary.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Title and approved summary are required"))
        }
        val cleanDate = date.trim().ifBlank { todayIso() }
        val cleanLink = link.trim()
        if (cleanLink.isNotEmpty() && !isValidHttpUrl(cleanLink)) {
            return@withContext Result.failure(IllegalArgumentException("Article link must start with http:// or https://"))
        }

        val fileName = "approved-news.json"
        val existing = _packs.value.firstOrNull { it.fileName == fileName }
        val newItem = OfflinePackItem(
            title = cleanTitle,
            date = cleanDate,
            sourceUrl = cleanLink,
            sourceName = sourceName.trim().ifBlank { "User Approved News" },
            license = "User-approved short summary",
            language = if (language == "en") "en" else "bn",
            shortText = cleanSummary,
            kind = "news"
        )
        val updatedPack = OfflineTextPack(
            fileName = fileName,
            packName = "Approved News Summaries",
            packDate = todayIso(),
            license = "User-approved short summary",
            language = newItem.language,
            items = listOf(newItem) + (existing?.items.orEmpty())
        )
        savePackInternal(updatedPack)
        Result.success(updatedPack)
    }

    suspend fun buildPackFromWikipedia(
        packFileBaseName: String,
        pageTitles: List<String>,
        wikiLang: String
    ): Result<OfflineTextPack> = withContext(Dispatchers.IO) {
        val cleanTitles = pageTitles.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (cleanTitles.isEmpty()) {
            _wikiBuildState.value = WikiPackBuildState.Failed("No pages selected")
            return@withContext Result.failure(IllegalArgumentException("No pages selected"))
        }
        if (!EthernetAwareHttpFactory.isInternetAvailable(context)) {
            _wikiBuildState.value = WikiPackBuildState.Failed("No internet connection")
            return@withContext Result.failure(IllegalStateException("No internet connection"))
        }

        val lang = if (wikiLang.equals("en", ignoreCase = true)) "en" else "bn"
        val fileName = sanitizePackFileName(packFileBaseName.ifBlank { "wiki-${todayIso()}" })
        val items = mutableListOf<OfflinePackItem>()

        try {
            cleanTitles.forEachIndexed { idx, title ->
                currentCoroutineContext().ensureActive()
                _wikiBuildState.value = WikiPackBuildState.Running(idx + 1, cleanTitles.size, title)

                val encoded = URLEncoder.encode(title.replace(" ", "_"), "UTF-8")
                val apiUrl = "https://$lang.wikipedia.org/api/rest_v1/page/summary/$encoded"
                val request = Request.Builder()
                    .url(apiUrl)
                    .addHeader("User-Agent", "Jarvis-Android-App/2.22 (personal offline text pack)")
                    .build()

                val pageObj = client.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val txt = resp.body?.string() ?: return@use null
                    JSONObject(txt)
                }

                if (pageObj != null) {
                    val extract = pageObj.optString("extract").trim().take(2400)
                    val resolvedTitle = pageObj.optString("title").ifBlank { title }
                    val contentUrls = pageObj.optJSONObject("content_urls")
                        ?.optJSONObject("desktop")
                        ?.optString("page")
                        .orEmpty()
                    val sourceUrl = contentUrls.ifBlank { "https://$lang.wikipedia.org/wiki/$encoded" }
                    if (extract.isNotEmpty()) {
                        items.add(
                            OfflinePackItem(
                                title = resolvedTitle,
                                date = todayIso(),
                                sourceUrl = sourceUrl,
                                sourceName = "Wikipedia ($lang)",
                                license = "CC BY-SA 4.0",
                                language = lang,
                                shortText = extract,
                                kind = "fact"
                            )
                        )
                    }
                }
            }

            if (items.isEmpty()) {
                _wikiBuildState.value = WikiPackBuildState.Failed("No text extracts could be downloaded")
                return@withContext Result.failure(IllegalStateException("No matching Wikipedia summaries found"))
            }

            val pack = OfflineTextPack(
                fileName = fileName,
                packName = packFileBaseName.trim().ifBlank { fileName.removeSuffix(".json") },
                packDate = todayIso(),
                license = "CC BY-SA 4.0",
                language = lang,
                items = items
            )
            savePackInternal(pack)
            _wikiBuildState.value = WikiPackBuildState.Done(fileName, items.size)
            Result.success(pack)
        } catch (ce: CancellationException) {
            _wikiBuildState.value = WikiPackBuildState.Cancelled
            throw ce
        } catch (e: Exception) {
            val reason = e.message ?: e.javaClass.simpleName
            _wikiBuildState.value = WikiPackBuildState.Failed(reason)
            Result.failure(e)
        }
    }

    fun searchPacks(query: String, newsOnly: Boolean = false): List<PackRecallHit> {
        val tokens = tokenize(query)
        if (tokens.isEmpty()) return emptyList()
        val hits = mutableListOf<PackRecallHit>()
        _packs.value.forEach { pack ->
            pack.items.forEach { item ->
                if (newsOnly && !item.kind.equals("news", ignoreCase = true)) {
                    // Still allow matches in people/news packs if title matches
                    val titleLower = item.title.lowercase(Locale.ROOT)
                    if (tokens.none { titleLower.contains(it) }) return@forEach
                }
                val haystack = "${item.title} ${item.date} ${item.sourceName} ${item.shortText}".lowercase(Locale.ROOT)
                var matched = 0
                var titleBonus = 0f
                tokens.forEach { tok ->
                    if (haystack.contains(tok)) {
                        matched++
                        if (item.title.lowercase(Locale.ROOT).contains(tok)) titleBonus += 0.15f
                        if (item.date.contains(tok)) titleBonus += 0.2f
                    }
                }
                if (matched > 0) {
                    val baseScore = matched.toFloat() / tokens.size.toFloat()
                    val finalScore = (baseScore + titleBonus).coerceAtMost(1f)
                    if (finalScore >= 0.34f) {
                        hits.add(PackRecallHit(item, pack.fileName, pack.packDate, finalScore))
                    }
                }
            }
        }
        return hits.sortedByDescending { it.score }
    }

    private fun savePackInternal(pack: OfflineTextPack) {
        val file = safePackFile(pack.fileName) ?: throw SecurityException("Invalid pack filename")
        val json = encodePackJson(pack)
        file.writeText(json, Charsets.UTF_8)
        refreshPacks()
    }

    private fun safePackFile(rawName: String): File? {
        val sanitized = sanitizePackFileName(rawName)
        val baseDir = packsDir.canonicalFile
        val target = File(baseDir, sanitized).canonicalFile
        return if (target.path.startsWith(baseDir.path + File.separator)) target else null
    }

    companion object {
        private const val MAX_PACK_BYTES = 8 * 1024 * 1024

        val SUGGESTED_WIKI_PAGES_BN = listOf(
            "রাজবাড়ী জেলা",
            "বাংলাদেশ",
            "পাংশা উপজেলা",
            "গোয়ালন্দ উপজেলা",
            "বালিয়াকান্দি উপজেলা",
            "পদ্মা নদী"
        )

        val SUGGESTED_WIKI_PAGES_EN = listOf(
            "Rajbari District",
            "Bangladesh",
            "Pangsha Upazila",
            "Goalanda Upazila",
            "Baliakandi Upazila",
            "Padma River"
        )

        fun isValidHttpUrl(url: String): Boolean {
            val lower = url.trim().lowercase(Locale.ROOT)
            return (lower.startsWith("https://") || lower.startsWith("http://")) &&
                !lower.contains(" ") && lower.length > 10
        }

        fun sanitizePackFileName(raw: String): String {
            val base = raw.substringAfterLast('/').substringAfterLast('\\')
            val withoutExt = base.removeSuffix(".json").removeSuffix(".JSON")
            val cleaned = withoutExt.replace(Regex("[^A-Za-z0-9._-]"), "_").trim('_', '.')
            val finalBase = cleaned.ifBlank { "pack" }.take(64)
            return "$finalBase.json"
        }

        fun todayIso(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

        fun parsePackJson(fileName: String, rawJson: String): OfflineTextPack? {
            return try {
                val root = JSONObject(rawJson)
                val packName = root.optString("pack_name").ifBlank { root.optString("packName") }
                    .ifBlank { fileName.removeSuffix(".json") }
                val packDate = root.optString("pack_date").ifBlank { root.optString("date") }
                    .ifBlank { todayIso() }
                val license = root.optString("license").ifBlank { "CC BY-SA 4.0" }
                val language = root.optString("language").ifBlank { "bn" }
                val arr = root.optJSONArray("items") ?: JSONArray()
                val items = buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val title = obj.optString("title").trim()
                        val shortText = obj.optString("short_text").ifBlank { obj.optString("shortText") }
                            .ifBlank { obj.optString("text") }.trim()
                        // Strictly text-only: ignore any image/audio keys
                        if (title.isEmpty() && shortText.isEmpty()) continue
                        add(
                            OfflinePackItem(
                                title = title.ifBlank { packName },
                                date = obj.optString("date").ifBlank { packDate },
                                sourceUrl = obj.optString("source_url").ifBlank { obj.optString("sourceUrl") }.ifBlank { obj.optString("link") }.trim(),
                                sourceName = obj.optString("source_name").ifBlank { obj.optString("sourceName") }.trim(),
                                license = obj.optString("license").ifBlank { license },
                                language = obj.optString("language").ifBlank { language },
                                shortText = shortText.take(3000),
                                kind = obj.optString("kind").ifBlank { "fact" }
                            )
                        )
                    }
                }
                if (items.isEmpty()) return null
                OfflineTextPack(
                    fileName = sanitizePackFileName(fileName),
                    packName = packName,
                    packDate = packDate,
                    license = license,
                    language = language,
                    items = items
                )
            } catch (_: Exception) {
                null
            }
        }

        fun encodePackJson(pack: OfflineTextPack): String {
            val arr = JSONArray()
            pack.items.forEach { item ->
                arr.put(
                    JSONObject().apply {
                        put("title", item.title)
                        put("date", item.date)
                        put("source_url", item.sourceUrl)
                        put("source_name", item.sourceName)
                        put("license", item.license)
                        put("language", item.language)
                        put("short_text", item.shortText)
                        put("kind", item.kind)
                    }
                )
            }
            return JSONObject().apply {
                put("pack_name", pack.packName)
                put("pack_date", pack.packDate)
                put("license", pack.license)
                put("language", pack.language)
                put("items", arr)
            }.toString(2)
        }

        internal fun tokenize(text: String): List<String> {
            val stop = setOf(
                "কী", "কি", "হয়েছিল", "সালের", "সালে", "কোনো", "কি না", "কিনা", "এই", "এর", "ও", "এবং",
                "what", "happened", "in", "was", "is", "the", "a", "an", "any", "about", "of", "for", "on"
            )
            return text.lowercase(Locale.ROOT)
                .replace(Regex("[?,।!.:;\"'()\\[\\]]"), " ")
                .split(Regex("\\s+"))
                .map { it.trim() }
                .filter { it.length >= 2 && it !in stop }
                .distinct()
        }
    }
}
