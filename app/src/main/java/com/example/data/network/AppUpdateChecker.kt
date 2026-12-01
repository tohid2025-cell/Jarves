package com.example.data.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

sealed class UpdateCheckResult {
    data object Idle : UpdateCheckResult()
    data object Checking : UpdateCheckResult()
    data class UpdateAvailable(
        val latestVersionName: String,
        val latestVersionCode: Int?,
        val downloadUrl: String,
        val sourceLabel: String
    ) : UpdateCheckResult()

    data class UpToDate(
        val currentVersionName: String,
        val repoUrl: String
    ) : UpdateCheckResult()

    data class Error(val message: String) : UpdateCheckResult()
}

class AppUpdateChecker {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    suspend fun checkForUpdate(
        repoInput: String = DEFAULT_REPO,
        currentVersionCode: Int,
        currentVersionName: String,
        githubToken: String = ""
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        val ownerRepo = parseGithubOwnerRepo(repoInput)
            ?: return@withContext UpdateCheckResult.Error(
                "Enter a valid GitHub repo (e.g. $DEFAULT_REPO)."
            )

        val token = githubToken.trim()

        try {
            // 1. Check GitHub Releases first if the user created a Release with an APK asset
            val releaseResult = checkLatestRelease(ownerRepo, currentVersionName, token)
            if (releaseResult != null) {
                return@withContext releaseResult
            }

            // 2. Inspect repo metadata & app/build.gradle.kts via GitHub Contents API (works for public & private w/ token)
            val repoInfo = fetchRepoInfo(ownerRepo, token)
            if (repoInfo == null) {
                return@withContext UpdateCheckResult.Error(
                    "Repo '$ownerRepo' is Private or unreachable. Make it Public in GitHub Settings, or paste a GitHub Token below."
                )
            }

            val isPrivate = repoInfo.optBoolean("private", false)
            val defaultBranch = repoInfo.optString("default_branch").takeIf { it.isNotBlank() } ?: "main"
            val gradleText = fetchRawFileViaApi(ownerRepo, "app/build.gradle.kts", defaultBranch, token)
                ?: return@withContext UpdateCheckResult.Error(
                    "Could not read app/build.gradle.kts from '$ownerRepo'."
                )

            val remoteVersion = parseRemoteVersion(gradleText)
            val remoteCode = remoteVersion.first
            val remoteName = remoteVersion.second ?: "latest"

            // Public repos use direct raw.githubusercontent.com so Chrome starts downloading Jarvis.apk immediately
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
            UpdateCheckResult.Error(e.message ?: "Update check failed.")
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
                return UpdateCheckResult.UpdateAvailable(
                    latestVersionName = tagName,
                    latestVersionCode = null,
                    downloadUrl = apkUrl ?: htmlUrl,
                    sourceLabel = "GitHub Release"
                )
            }
            return null
        }
    }

    private fun fetchRepoInfo(ownerRepo: String, token: String): JSONObject? {
        val builder = Request.Builder()
            .url("https://api.github.com/repos/$ownerRepo")
            .addHeader("Accept", "application/vnd.github+json")
            .addHeader("User-Agent", "Jarvis-Android-App")
        if (token.isNotEmpty()) {
            builder.addHeader("Authorization", "Bearer $token")
        }

        return try {
            client.newCall(builder.build()).execute().use { response ->
                if (!response.isSuccessful) return null
                val body = response.body?.string().orEmpty()
                if (body.isBlank()) null else JSONObject(body)
            }
        } catch (_: Exception) {
            null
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
