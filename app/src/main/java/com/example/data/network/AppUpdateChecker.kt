package com.example.data.network

import android.content.Context
import com.example.diagnostics.JarvisTerminalLog
import com.example.diagnostics.TerminalCategory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject

/**
 * v2.56 FIX 5 & 7: Terminal stage constants for the in-app GitHub updater flow.
 */
object UpdateLogStages {
    const val STAGE_UPDATE_CHECK = "UPDATE_CHECK"
    const val STAGE_UPDATE_AVAILABLE = "UPDATE_AVAILABLE"
    const val STAGE_UPDATE_DOWNLOAD_START = "UPDATE_DOWNLOAD_START"
    const val STAGE_UPDATE_PROGRESS = "UPDATE_PROGRESS"
    const val STAGE_UPDATE_READY = "UPDATE_READY"
    const val STAGE_UPDATE_INSTALL_PROMPT = "UPDATE_INSTALL_PROMPT"
}

sealed class UpdateCheckResult {
    data object Idle : UpdateCheckResult()
    data object Checking : UpdateCheckResult()
    data class UpdateAvailable(
        val latestVersionName: String,
        val latestVersionCode: Int?,
        val downloadUrl: String,
        val sourceLabel: String,
        val changelogEn: String = "",
        val changelogBn: String = ""
    ) : UpdateCheckResult()

    data class UpToDate(
        val currentVersionName: String,
        val repoUrl: String
    ) : UpdateCheckResult()

    data class Error(val message: String) : UpdateCheckResult()
}

data class RemoteVersionManifest(
    val versionCode: Int,
    val versionName: String,
    val apkPath: String,
    val apkUrl: String?,
    val changelogEn: String,
    val changelogBn: String
)

class AppUpdateChecker(context: Context? = null) {

    private val client = EthernetAwareHttpFactory.createBuilder(
        context = context,
        connectTimeoutSeconds = 15,
        readTimeoutSeconds = 20
    ).build()

    suspend fun checkForUpdate(
        repoInput: String = DEFAULT_REPO,
        currentVersionCode: Int,
        currentVersionName: String,
        githubToken: String = ""
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        val ownerRepo = parseGithubOwnerRepo(repoInput)
            ?: return@withContext UpdateCheckResult.Error(
                "Invalid repository configuration ($repoInput)."
            )

        val token = githubToken.trim()
        JarvisTerminalLog.recordOk(
            category = TerminalCategory.UPDATE,
            stage = UpdateLogStages.STAGE_UPDATE_CHECK,
            component = "AppUpdateChecker",
            message = "UPDATE_CHECK repo=$ownerRepo current=v$currentVersionName($currentVersionCode)"
        )

        try {
            // 1. Direct raw CDN check of the user's own GitHub repo config/version.json (never Releases page)
            for (branch in listOf("main", "master")) {
                val manifestJson = fetchDirectRawFile(ownerRepo, branch, VERSION_JSON_PATH)
                val manifest = manifestJson?.let { parseVersionJson(it) }
                if (manifest != null) {
                    val apkDownloadUrl = manifest.apkUrl?.takeIf { it.isNotBlank() }
                        ?: "https://raw.githubusercontent.com/$ownerRepo/$branch/${manifest.apkPath.trimStart('/')}"
                    return@withContext if (manifest.versionCode > currentVersionCode) {
                        JarvisTerminalLog.recordOk(
                            category = TerminalCategory.UPDATE,
                            stage = UpdateLogStages.STAGE_UPDATE_AVAILABLE,
                            component = "AppUpdateChecker",
                            message = "UPDATE_AVAILABLE latest=v${manifest.versionName}(${manifest.versionCode}) branch=$branch"
                        )
                        UpdateCheckResult.UpdateAvailable(
                            latestVersionName = manifest.versionName,
                            latestVersionCode = manifest.versionCode,
                            downloadUrl = apkDownloadUrl,
                            sourceLabel = "GitHub ($branch)",
                            changelogEn = manifest.changelogEn,
                            changelogBn = manifest.changelogBn
                        )
                    } else {
                        UpdateCheckResult.UpToDate(
                            currentVersionName = currentVersionName,
                            repoUrl = "https://github.com/$ownerRepo"
                        )
                    }
                }

                val directGradle = fetchDirectRawFile(ownerRepo, branch, "app/build.gradle.kts")
                if (directGradle != null) {
                    val remoteVersion = parseRemoteVersion(directGradle)
                    val remoteCode = remoteVersion.first
                    val remoteName = remoteVersion.second ?: "latest"
                    val apkDownloadUrl = "https://raw.githubusercontent.com/$ownerRepo/$branch/apk/Jarvis.apk"

                    return@withContext if (remoteCode != null && remoteCode > currentVersionCode) {
                        JarvisTerminalLog.recordOk(
                            category = TerminalCategory.UPDATE,
                            stage = UpdateLogStages.STAGE_UPDATE_AVAILABLE,
                            component = "AppUpdateChecker",
                            message = "UPDATE_AVAILABLE latest=v$remoteName($remoteCode) branch=$branch"
                        )
                        UpdateCheckResult.UpdateAvailable(
                            latestVersionName = remoteName,
                            latestVersionCode = remoteCode,
                            downloadUrl = apkDownloadUrl,
                            sourceLabel = "GitHub ($branch)"
                        )
                    } else {
                        UpdateCheckResult.UpToDate(
                            currentVersionName = currentVersionName,
                            repoUrl = "https://github.com/$ownerRepo"
                        )
                    }
                }
            }

            // 2. Fallback strictly to GitHub Repo API for the user's own repo config/version.json (NO Releases page!)
            val (repoInfo, repoError) = fetchRepoInfo(ownerRepo, token)
            if (repoInfo == null) {
                return@withContext UpdateCheckResult.Error(
                    repoError ?: "Could not reach GitHub. Check your internet connection."
                )
            }

            val isPrivate = repoInfo.optBoolean("private", false)
            val defaultBranch = repoInfo.optString("default_branch").takeIf { it.isNotBlank() } ?: "main"

            val apiManifest = fetchRawFileViaApi(ownerRepo, VERSION_JSON_PATH, defaultBranch, token)
                ?.let { parseVersionJson(it) }
            if (apiManifest != null) {
                val apkDownloadUrl = apiManifest.apkUrl?.takeIf { it.isNotBlank() }
                    ?: if (!isPrivate) {
                        "https://raw.githubusercontent.com/$ownerRepo/$defaultBranch/${apiManifest.apkPath.trimStart('/')}"
                    } else {
                        "https://github.com/$ownerRepo/blob/$defaultBranch/${apiManifest.apkPath.trimStart('/')}?raw=true"
                    }
                return@withContext if (apiManifest.versionCode > currentVersionCode) {
                    JarvisTerminalLog.recordOk(
                        category = TerminalCategory.UPDATE,
                        stage = UpdateLogStages.STAGE_UPDATE_AVAILABLE,
                        component = "AppUpdateChecker",
                        message = "UPDATE_AVAILABLE latest=v${apiManifest.versionName}(${apiManifest.versionCode}) branch=$defaultBranch"
                    )
                    UpdateCheckResult.UpdateAvailable(
                        latestVersionName = apiManifest.versionName,
                        latestVersionCode = apiManifest.versionCode,
                        downloadUrl = apkDownloadUrl,
                        sourceLabel = "GitHub ($defaultBranch)",
                        changelogEn = apiManifest.changelogEn,
                        changelogBn = apiManifest.changelogBn
                    )
                } else {
                    UpdateCheckResult.UpToDate(
                        currentVersionName = currentVersionName,
                        repoUrl = "https://github.com/$ownerRepo"
                    )
                }
            }

            val gradleText = fetchRawFileViaApi(ownerRepo, "app/build.gradle.kts", defaultBranch, token)
                ?: return@withContext UpdateCheckResult.Error(
                    "Could not read update info from '$ownerRepo'."
                )

            val remoteVersion = parseRemoteVersion(gradleText)
            val remoteCode = remoteVersion.first
            val remoteName = remoteVersion.second ?: "latest"

            val apkDownloadUrl = if (!isPrivate) {
                "https://raw.githubusercontent.com/$ownerRepo/$defaultBranch/apk/Jarvis.apk"
            } else {
                "https://github.com/$ownerRepo/blob/$defaultBranch/apk/Jarvis.apk?raw=true"
            }

            if (remoteCode != null && remoteCode > currentVersionCode) {
                UpdateCheckResult.UpdateAvailable(
                    latestVersionName = remoteName,
                    latestVersionCode = remoteCode,
                    downloadUrl = apkDownloadUrl,
                    sourceLabel = "GitHub ($defaultBranch)"
                )
            } else {
                UpdateCheckResult.UpToDate(
                    currentVersionName = currentVersionName,
                    repoUrl = "https://github.com/$ownerRepo"
                )
            }
        } catch (e: Exception) {
            UpdateCheckResult.Error(
                "No internet connection or network error (${e.javaClass.simpleName})."
            )
        }
    }

    private fun fetchDirectRawFile(
        ownerRepo: String,
        branch: String,
        path: String
    ): String? {
        val request = Request.Builder()
            .url("https://raw.githubusercontent.com/$ownerRepo/$branch/$path")
            .addHeader("Cache-Control", "no-cache")
            .addHeader("User-Agent", "Jarvis-Android-App")
            .build()

        return try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) null else response.body?.string()
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun checkLatestRelease(
        ownerRepo: String,
        currentVersionName: String,
        token: String
    ): UpdateCheckResult? {
        val builder = Request.Builder()
            .url("https://api.github.com/repos/$ownerRepo/releases/latest")
            .addHeader("Accept", "application/vnd.github+json")
            .addHeader("User-Agent", "Jarvis-Android-App")
        if (token.isNotEmpty()) {
            builder.addHeader("Authorization", "Bearer $token")
        }

        return try {
            client.newCall(builder.build()).execute().use { response ->
                if (!response.isSuccessful) return null
                val body = response.body?.string().orEmpty()
                if (body.isBlank()) return null

                val json = JSONObject(body)
                val tagName = json.optString("tag_name").trim().removePrefix("v")
                val htmlUrl = json.optString("html_url").trim()
                val assets = json.optJSONArray("assets")

                var apkUrl: String? = null
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val asset = assets.optJSONObject(i) ?: continue
                        val name = asset.optString("name")
                        if (name.endsWith(".apk", ignoreCase = true)) {
                            apkUrl = asset.optString("browser_download_url")
                            break
                        }
                    }
                }

                if (tagName.isNotBlank() && isNewerVersionName(tagName, currentVersionName)) {
                    UpdateCheckResult.UpdateAvailable(
                        latestVersionName = tagName,
                        latestVersionCode = null,
                        downloadUrl = apkUrl ?: htmlUrl,
                        sourceLabel = "GitHub Release"
                    )
                } else {
                    null
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchRepoInfo(ownerRepo: String, token: String): Pair<JSONObject?, String?> {
        val builder = Request.Builder()
            .url("https://api.github.com/repos/$ownerRepo")
            .addHeader("Accept", "application/vnd.github+json")
            .addHeader("User-Agent", "Jarvis-Android-App")
        if (token.isNotEmpty()) {
            builder.addHeader("Authorization", "Bearer $token")
        }

        return try {
            client.newCall(builder.build()).execute().use { response ->
                if (!response.isSuccessful) {
                    val errorMsg = when (response.code) {
                        403 -> "GitHub API rate limit (HTTP 403). Please try again in a minute."
                        404 -> "Repo '$ownerRepo' is Private or not found (HTTP 404). Make sure it is Public."
                        else -> "GitHub error (HTTP ${response.code}). Check internet and try again."
                    }
                    return null to errorMsg
                }
                val body = response.body?.string().orEmpty()
                if (body.isBlank()) (null to "Empty response from GitHub.") else (JSONObject(body) to null)
            }
        } catch (e: Exception) {
            null to "No internet connection. Turn off Airplane mode or connect Wi-Fi/Data."
        }
    }

    private fun fetchRawFileViaApi(
        ownerRepo: String,
        path: String,
        branch: String,
        token: String
    ): String? {
        val builder = Request.Builder()
            .url("https://api.github.com/repos/$ownerRepo/contents/$path?ref=$branch")
            .addHeader("Accept", "application/vnd.github.raw+json")
            .addHeader("User-Agent", "Jarvis-Android-App")
        if (token.isNotEmpty()) {
            builder.addHeader("Authorization", "Bearer $token")
        }

        return try {
            client.newCall(builder.build()).execute().use { response ->
                if (!response.isSuccessful) null else response.body?.string()
            }
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        const val DEFAULT_REPO = "tohid2025-cell/Jarves"
        const val VERSION_JSON_PATH = "config/version.json"

        fun parseVersionJson(jsonText: String): RemoteVersionManifest? {
            if (jsonText.isBlank()) return null
            val trimmed = jsonText.trim()
            if (!trimmed.startsWith("{")) return null

            val code = extractJsonInt(trimmed, "versionCode") ?: return null
            val name = extractJsonString(trimmed, "versionName")?.takeIf { it.isNotBlank() } ?: "latest"
            val apkPath = extractJsonString(trimmed, "apk_path")?.takeIf { it.isNotBlank() } ?: "apk/Jarvis.apk"
            val apkUrl = extractJsonString(trimmed, "apk_url")?.takeIf { it.isNotBlank() }
            val changelogEn = extractJsonString(trimmed, "changelog_en").orEmpty()
            val changelogBn = extractJsonString(trimmed, "changelog_bn").orEmpty()
            return RemoteVersionManifest(
                versionCode = code,
                versionName = name,
                apkPath = apkPath,
                apkUrl = apkUrl,
                changelogEn = changelogEn,
                changelogBn = changelogBn
            )
        }

        private fun extractJsonInt(json: String, key: String): Int? {
            val regex = Regex(""""${Regex.escape(key)}"\s*:\s*(\d+)""")
            return regex.find(json)?.groupValues?.getOrNull(1)?.toIntOrNull()
        }

        private fun extractJsonString(json: String, key: String): String? {
            val regex = Regex(""""${Regex.escape(key)}"\s*:\s*"((?:\\.|[^"\\])*)"""")
            val raw = regex.find(json)?.groupValues?.getOrNull(1) ?: return null
            return raw
                .replace("\\n", "\n")
                .replace("\\t", "\t")
                .replace("\\\"", "\"")
                .replace("\\\\", "\\")
        }

        fun parseGithubOwnerRepo(input: String): String? {
            val cleaned = input.trim()
                .removeSuffix("/")
                .removeSuffix(".git")
            if (cleaned.isEmpty()) return null

            val path = if ("github.com/" in cleaned.lowercase()) {
                val idx = cleaned.lowercase().indexOf("github.com/")
                cleaned.substring(idx + "github.com/".length)
            } else {
                cleaned
            }

            val segments = path.split('/').filter { it.isNotBlank() }
            if (segments.size < 2) return null
            val owner = segments[0]
            val repo = segments[1]
            if (owner.contains(" ") || repo.contains(" ")) return null
            return "$owner/$repo"
        }

        fun parseRemoteVersion(gradleContent: String): Pair<Int?, String?> {
            val codeRegex = Regex("""versionCode\s*=\s*(\d+)""")
            val nameRegex = Regex("""versionName\s*=\s*"([^"]+)"""")
            val code = codeRegex.find(gradleContent)?.groupValues?.getOrNull(1)?.toIntOrNull()
            val name = nameRegex.find(gradleContent)?.groupValues?.getOrNull(1)
            return code to name
        }

        fun isNewerVersionName(remote: String, current: String): Boolean {
            val remoteParts = remote.split('.').mapNotNull { it.toIntOrNull() }
            val currentParts = current.split('.').mapNotNull { it.toIntOrNull() }
            if (remoteParts.isEmpty() || currentParts.isEmpty()) {
                return remote != current
            }
            val maxLen = maxOf(remoteParts.size, currentParts.size)
            for (i in 0 until maxLen) {
                val r = remoteParts.getOrElse(i) { 0 }
                val c = currentParts.getOrElse(i) { 0 }
                if (r > c) return true
                if (r < c) return false
            }
            return false
        }
    }
}
