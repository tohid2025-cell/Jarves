package com.example.data.network

import android.content.Context
import com.example.data.local.ChatMessageEntity
import com.example.model.AiProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

class AiProviderClient(context: Context? = null) {

    private val client: OkHttpClient = EthernetAwareHttpFactory.createBuilder(
        context = context,
        connectTimeoutSeconds = 20,
        readTimeoutSeconds = 60,
        writeTimeoutSeconds = 30
    ).build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun sendMessage(
        provider: AiProvider,
        apiKey: String,
        model: String,
        customBaseUrl: String,
        systemPrompt: String,
        recentHistory: List<ChatMessageEntity>,
        userMessage: String,
        imageBase64: String? = null,
        imageMimeType: String = "image/jpeg"
    ): Result<String> = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            return@withContext Result.failure(
                IllegalStateException("Missing API key for ${provider.displayName}.")
            )
        }
        try {
            when (provider) {
                AiProvider.GEMINI -> callGemini(
                    apiKey = apiKey.trim(),
                    model = model.trim().ifEmpty { provider.defaultModel },
                    systemPrompt = systemPrompt,
                    recentHistory = recentHistory,
                    userMessage = userMessage,
                    imageBase64 = imageBase64,
                    imageMimeType = imageMimeType
                )
                AiProvider.CLAUDE -> callClaude(
                    apiKey = apiKey.trim(),
                    model = model.trim().ifEmpty { provider.defaultModel },
                    systemPrompt = systemPrompt,
                    recentHistory = recentHistory,
                    userMessage = userMessage
                )
                AiProvider.OPENAI -> callOpenAiCompatible(
                    baseUrl = "https://api.openai.com/v1",
                    apiKey = apiKey.trim(),
                    model = model.trim().ifEmpty { provider.defaultModel },
                    systemPrompt = systemPrompt,
                    recentHistory = recentHistory,
                    userMessage = userMessage
                )
                AiProvider.CUSTOM -> callOpenAiCompatible(
                    baseUrl = customBaseUrl.trim(),
                    apiKey = apiKey.trim(),
                    model = model.trim().ifEmpty { provider.defaultModel },
                    systemPrompt = systemPrompt,
                    recentHistory = recentHistory,
                    userMessage = userMessage
                )
            }
        } catch (e: Exception) {
            Result.failure(Exception(e.message ?: "Network request failed"))
        }
    }

    private fun callGemini(
        apiKey: String,
        model: String,
        systemPrompt: String,
        recentHistory: List<ChatMessageEntity>,
        userMessage: String,
        imageBase64: String? = null,
        imageMimeType: String = "image/jpeg"
    ): Result<String> {
        val cleanModel = model.removePrefix("models/")
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$cleanModel:generateContent"

        val turns = buildMergedAlternatingTurns(recentHistory, userMessage)
        val contentsArray = JSONArray()
        for ((index, turn) in turns.withIndex()) {
            val (role, text) = turn
            val geminiRole = if (role == "assistant") "model" else "user"
            val parts = JSONArray().put(JSONObject().put("text", text))
            if (index == turns.lastIndex && role == "user" && !imageBase64.isNullOrBlank()) {
                parts.put(
                    JSONObject().put(
                        "inlineData",
                        JSONObject()
                            .put("mimeType", imageMimeType)
                            .put("data", imageBase64)
                    )
                )
            }
            val obj = JSONObject()
                .put("role", geminiRole)
                .put("parts", parts)
            contentsArray.put(obj)
        }

        val genConfig = JSONObject().put("temperature", 0.7)
        if (cleanModel.contains("2.5-flash", ignoreCase = true) &&
            !cleanModel.contains("native-audio", ignoreCase = true)
        ) {
            genConfig.put("thinkingConfig", JSONObject().put("thinkingBudget", 0))
        }

        val bodyJson = JSONObject()
            .put(
                "systemInstruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt)))
            )
            .put("contents", contentsArray)
            .put("generationConfig", genConfig)

        val request = Request.Builder()
            .url(url)
            .addHeader("x-goog-api-key", apiKey)
            .addHeader("Content-Type", "application/json")
            .post(bodyJson.toString().toRequestBody(jsonMediaType))
            .build()

        client.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                return Result.failure(Exception(parseApiError(response.code, raw, "Gemini")))
            }
            val json = JSONObject(raw)
            val candidates = json.optJSONArray("candidates")
            val firstCandidate = candidates?.optJSONObject(0)
            val content = firstCandidate?.optJSONObject("content")
            val parts = content?.optJSONArray("parts")
            val textBuilder = StringBuilder()
            if (parts != null) {
                for (i in 0 until parts.length()) {
                    val partText = parts.optJSONObject(i)?.optString("text").orEmpty()
                    if (partText.isNotEmpty()) {
                        if (textBuilder.isNotEmpty()) textBuilder.append("\n")
                        textBuilder.append(partText)
                    }
                }
            }
            val reply = textBuilder.toString().trim()
            return if (reply.isNotEmpty()) {
                Result.success(reply)
            } else {
                Result.failure(Exception("Gemini returned an empty response."))
            }
        }
    }

    private fun callClaude(
        apiKey: String,
        model: String,
        systemPrompt: String,
        recentHistory: List<ChatMessageEntity>,
        userMessage: String
    ): Result<String> {
        val url = "https://api.anthropic.com/v1/messages"
        val turns = buildMergedAlternatingTurns(recentHistory, userMessage)
        val messagesArray = JSONArray()
        for ((role, text) in turns) {
            messagesArray.put(
                JSONObject()
                    .put("role", role)
                    .put("content", text)
            )
        }

        val bodyJson = JSONObject()
            .put("model", model)
            .put("max_tokens", 1024)
            .put("system", systemPrompt)
            .put("messages", messagesArray)

        val request = Request.Builder()
            .url(url)
            .addHeader("x-api-key", apiKey)
            .addHeader("anthropic-version", "2023-06-01")
            .addHeader("Content-Type", "application/json")
            .post(bodyJson.toString().toRequestBody(jsonMediaType))
            .build()

        client.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                return Result.failure(Exception(parseApiError(response.code, raw, "Claude")))
            }
            val json = JSONObject(raw)
            val contentArray = json.optJSONArray("content")
            val replyBuilder = StringBuilder()
            if (contentArray != null) {
                for (i in 0 until contentArray.length()) {
                    val item = contentArray.optJSONObject(i)
                    if (item?.optString("type") == "text") {
                        val text = item.optString("text")
                        if (text.isNotEmpty()) {
                            if (replyBuilder.isNotEmpty()) replyBuilder.append("\n")
                            replyBuilder.append(text)
                        }
                    }
                }
            }
            val reply = replyBuilder.toString().trim()
            return if (reply.isNotEmpty()) {
                Result.success(reply)
            } else {
                Result.failure(Exception("Claude returned an empty response."))
            }
        }
    }

    private fun callOpenAiCompatible(
        baseUrl: String,
        apiKey: String,
        model: String,
        systemPrompt: String,
        recentHistory: List<ChatMessageEntity>,
        userMessage: String
    ): Result<String> {
        val normalizedBase = baseUrl.trim().trimEnd('/')
        val endpointUrl = if (normalizedBase.endsWith("/chat/completions")) {
            normalizedBase
        } else {
            "$normalizedBase/chat/completions"
        }

        val messagesArray = JSONArray()
        messagesArray.put(
            JSONObject()
                .put("role", "system")
                .put("content", systemPrompt)
        )
        for (msg in recentHistory.takeLast(18)) {
            if (msg.content.isNotBlank()) {
                val role = if (msg.role == "assistant") "assistant" else "user"
                messagesArray.put(
                    JSONObject()
                        .put("role", role)
                        .put("content", msg.content)
                )
            }
        }
        messagesArray.put(
            JSONObject()
                .put("role", "user")
                .put("content", userMessage)
        )

        val bodyJson = JSONObject()
            .put("model", model)
            .put("messages", messagesArray)

        val request = Request.Builder()
            .url(endpointUrl)
            .addHeader("Authorization", "Bearer $apiKey")
            .addHeader("Content-Type", "application/json")
            .post(bodyJson.toString().toRequestBody(jsonMediaType))
            .build()

        client.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                return Result.failure(Exception(parseApiError(response.code, raw, "Provider")))
            }
            val json = JSONObject(raw)
            val choices = json.optJSONArray("choices")
            val message = choices?.optJSONObject(0)?.optJSONObject("message")
            val reply = message?.optString("content")?.trim().orEmpty()
            return if (reply.isNotEmpty()) {
                Result.success(reply)
            } else {
                Result.failure(Exception("Provider returned an empty response."))
            }
        }
    }

    private fun buildMergedAlternatingTurns(
        recentHistory: List<ChatMessageEntity>,
        currentUserMessage: String
    ): List<Pair<String, String>> {
        val combined = mutableListOf<Pair<String, String>>()
        for (msg in recentHistory.takeLast(18)) {
            if (msg.content.isBlank()) continue
            val role = if (msg.role == "assistant") "assistant" else "user"
            if (combined.isNotEmpty() && combined.last().first == role) {
                val prev = combined.removeAt(combined.lastIndex)
                combined.add(role to "${prev.second}\n${msg.content}")
            } else {
                combined.add(role to msg.content)
            }
        }
        // Ensure first turn is user for strict APIs like Claude
        while (combined.isNotEmpty() && combined.first().first != "user") {
            combined.removeAt(0)
        }
        if (combined.isNotEmpty() && combined.last().first == "user") {
            val prev = combined.removeAt(combined.lastIndex)
            combined.add("user" to "${prev.second}\n$currentUserMessage")
        } else {
            combined.add("user" to currentUserMessage)
        }
        return combined
    }

    private fun parseApiError(code: Int, rawBody: String, providerLabel: String): String {
        val parsedMsg = try {
            val json = JSONObject(rawBody)
            json.optJSONObject("error")?.optString("message")
                ?: json.optString("message").takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
        return when (code) {
            401, 403 -> "$providerLabel authentication failed ($code). Check your API key in Settings."
            404 -> "$providerLabel endpoint or model not found (404). Check model name or URL."
            429 -> "$providerLabel rate limit or quota exceeded (429)."
            else -> parsedMsg?.take(180) ?: "$providerLabel error ($code)"
        }
    }
}
