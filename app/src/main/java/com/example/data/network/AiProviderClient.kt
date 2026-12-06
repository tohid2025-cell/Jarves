package com.example.data.network

import android.content.Context
import android.util.Base64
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
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

class AiProviderClient(context: Context? = null) {

    private val client: OkHttpClient = EthernetAwareHttpFactory.createBuilder(
        context = context,
        connectTimeoutSeconds = 15,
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
        imageMimeType: String = "image/jpeg",
        audioBase64: String? = null,
        audioMimeType: String = "audio/wav",
        onPartialText: ((String) -> Unit)? = null,
        onSentenceReady: ((sentence: String, isFirstSentence: Boolean) -> Unit)? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            return@withContext Result.failure(
                IllegalStateException("Missing API key for ${provider.displayName}.")
            )
        }
        try {
            when (provider) {
                AiProvider.GEMINI -> callGeminiStreaming(
                    apiKey = apiKey.trim(),
                    model = model.trim().ifEmpty { provider.defaultModel },
                    systemPrompt = systemPrompt,
                    recentHistory = recentHistory,
                    userMessage = userMessage,
                    imageBase64 = imageBase64,
                    imageMimeType = imageMimeType,
                    audioBase64 = audioBase64,
                    audioMimeType = audioMimeType,
                    onPartialText = onPartialText,
                    onSentenceReady = onSentenceReady
                )
                AiProvider.CLAUDE -> callClaudeStreaming(
                    apiKey = apiKey.trim(),
                    model = model.trim().ifEmpty { provider.defaultModel },
                    systemPrompt = systemPrompt,
                    recentHistory = recentHistory,
                    userMessage = userMessage,
                    imageBase64 = imageBase64,
                    imageMimeType = imageMimeType,
                    onPartialText = onPartialText,
                    onSentenceReady = onSentenceReady
                )
                AiProvider.OPENAI -> callOpenAiCompatibleStreaming(
                    baseUrl = "https://api.openai.com/v1",
                    apiKey = apiKey.trim(),
                    model = model.trim().ifEmpty { provider.defaultModel },
                    systemPrompt = systemPrompt,
                    recentHistory = recentHistory,
                    userMessage = userMessage,
                    imageBase64 = imageBase64,
                    imageMimeType = imageMimeType,
                    onPartialText = onPartialText,
                    onSentenceReady = onSentenceReady
                )
                AiProvider.CUSTOM -> callOpenAiCompatibleStreaming(
                    baseUrl = customBaseUrl.trim(),
                    apiKey = apiKey.trim(),
                    model = model.trim().ifEmpty { provider.defaultModel },
                    systemPrompt = systemPrompt,
                    recentHistory = recentHistory,
                    userMessage = userMessage,
                    imageBase64 = imageBase64,
                    imageMimeType = imageMimeType,
                    onPartialText = onPartialText,
                    onSentenceReady = onSentenceReady
                )
            }
        } catch (e: Exception) {
            Result.failure(Exception(e.message ?: "Network request failed"))
        }
    }

    /**
     * Lightweight single-shot audio transcription using the same AudioRecord PCM/WAV capture
     * without launching a noisy system SpeechRecognizer beep.
     */
    suspend fun transcribeVoiceCommandAudio(
        apiKey: String,
        wavBytes: ByteArray,
        languageCode: String
    ): Result<String> = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Missing Gemini API key"))
        }
        if (wavBytes.size <= 44) {
            return@withContext Result.failure(IllegalArgumentException("Audio buffer is empty"))
        }
        try {
            val shortClient = client.newBuilder()
                .callTimeout(8, TimeUnit.SECONDS)
                .readTimeout(8, TimeUnit.SECONDS)
                .build()
            val b64 = Base64.encodeToString(wavBytes, Base64.NO_WRAP)
            val langHint = if (languageCode == "bn") {
                "Bengali or English (watch for 'হেই জারভিস', 'বাই জারভিস', 'hey jarvis', 'bye jarvis', 'ক্যাশ ক্লিন করো', 'মনে রাখো')"
            } else {
                "English or Bengali (watch for 'hey jarvis', 'bye jarvis', 'হেই জারভিস', 'বাই জারভিস', 'clear cache')"
            }
            val prompt = "Transcribe the exact spoken words verbatim in $langHint. Output ONLY the plain transcript text and nothing else. If there is only noise or silence, return an empty string."
            val parts = JSONArray()
                .put(JSONObject().put("text", prompt))
                .put(
                    JSONObject().put(
                        "inlineData",
                        JSONObject()
                            .put("mimeType", "audio/wav")
                            .put("data", b64)
                    )
                )
            val bodyJson = JSONObject()
                .put(
                    "contents",
                    JSONArray().put(
                        JSONObject()
                            .put("role", "user")
                            .put("parts", parts)
                    )
                )
                .put(
                    "generationConfig",
                    JSONObject()
                        .put("temperature", 0.0)
                        .put("maxOutputTokens", 48)
                        .put("thinkingConfig", JSONObject().put("thinkingBudget", 0))
                )
            val url = "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent"
            val req = Request.Builder()
                .url(url)
                .addHeader("x-goog-api-key", apiKey.trim())
                .addHeader("Content-Type", "application/json")
                .post(bodyJson.toString().toRequestBody(jsonMediaType))
                .build()
            shortClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val rawErr = resp.body?.string().orEmpty()
                    return@withContext Result.failure(Exception(parseApiError(resp.code, rawErr, "Gemini STT")))
                }
                val raw = resp.body?.string().orEmpty()
                val text = extractGeminiTextFromJson(raw).trim()
                Result.success(text)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun callGeminiStreaming(
        apiKey: String,
        model: String,
        systemPrompt: String,
        recentHistory: List<ChatMessageEntity>,
        userMessage: String,
        imageBase64: String?,
        imageMimeType: String,
        audioBase64: String? = null,
        audioMimeType: String = "audio/wav",
        onPartialText: ((String) -> Unit)?,
        onSentenceReady: ((String, Boolean) -> Unit)?
    ): Result<String> {
        val rawCleanModel = model.removePrefix("models/").trim()
        // Live / native-audio preview IDs only work over Bidi WebSocket; coerce REST calls safely
        val cleanModel = if (rawCleanModel.contains("native-audio", ignoreCase = true) ||
            rawCleanModel.contains("live", ignoreCase = true)
        ) {
            "gemini-2.5-flash"
        } else {
            rawCleanModel
        }
        val url =
            "https://generativelanguage.googleapis.com/v1beta/models/$cleanModel:streamGenerateContent?alt=sse"

        val turns = buildMergedAlternatingTurns(recentHistory, userMessage)
        val contentsArray = JSONArray()
        for ((index, turn) in turns.withIndex()) {
            val (role, text) = turn
            val geminiRole = if (role == "assistant") "model" else "user"
            val parts = JSONArray().put(JSONObject().put("text", text))
            if (index == turns.lastIndex && role == "user") {
                if (!imageBase64.isNullOrBlank()) {
                    parts.put(
                        JSONObject().put(
                            "inlineData",
                            JSONObject()
                                .put("mimeType", imageMimeType)
                                .put("data", imageBase64)
                        )
                    )
                }
                if (!audioBase64.isNullOrBlank()) {
                    parts.put(
                        JSONObject().put(
                            "inlineData",
                            JSONObject()
                                .put("mimeType", audioMimeType)
                                .put("data", audioBase64)
                        )
                    )
                }
            }
            contentsArray.put(
                JSONObject()
                    .put("role", geminiRole)
                    .put("parts", parts)
            )
        }

        val genConfig = JSONObject().put("temperature", 0.7)
        if (cleanModel.contains("2.5-flash", ignoreCase = true)) {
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
            .addHeader("Accept", "text/event-stream")
            .post(bodyJson.toString().toRequestBody(jsonMediaType))
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                val rawErr = response.body?.string().orEmpty()
                return Result.failure(Exception(parseApiError(response.code, rawErr, "Gemini")))
            }

            val contentType = response.header("Content-Type").orEmpty()
            val body = response.body ?: return Result.failure(Exception("Gemini returned empty body."))
            if (!contentType.contains("event-stream", ignoreCase = true)) {
                val raw = body.string()
                val text = extractGeminiTextFromJson(raw)
                if (text.isNotEmpty()) {
                    onPartialText?.invoke(text)
                    onSentenceReady?.invoke(text, true)
                    return Result.success(text)
                }
                return Result.failure(Exception("Gemini returned an empty response."))
            }

            val fullBuilder = StringBuilder()
            val sentenceSplitter = SentenceStreamSplitter(onSentenceReady)
            BufferedReader(InputStreamReader(body.byteStream(), Charsets.UTF_8)).use { reader ->
                while (true) {
                    val line = reader.readLine() ?: break
                    if (!line.startsWith("data:")) continue
                    val data = line.removePrefix("data:").trim()
                    if (data.isEmpty() || data == "[DONE]") continue
                    val chunk = extractGeminiTextFromJson(data)
                    if (chunk.isNotEmpty()) {
                        fullBuilder.append(chunk)
                        onPartialText?.invoke(fullBuilder.toString())
                        sentenceSplitter.append(chunk)
                    }
                }
            }
            sentenceSplitter.flush()
            val reply = fullBuilder.toString().trim()
            return if (reply.isNotEmpty()) {
                Result.success(reply)
            } else {
                Result.failure(Exception("Gemini returned an empty response."))
            }
        }
    }

    private fun extractGeminiTextFromJson(raw: String): String {
        return try {
            val json = JSONObject(raw)
            val candidates = json.optJSONArray("candidates") ?: return ""
            val parts = candidates.optJSONObject(0)
                ?.optJSONObject("content")
                ?.optJSONArray("parts") ?: return ""
            val sb = StringBuilder()
            for (i in 0 until parts.length()) {
                val t = parts.optJSONObject(i)?.optString("text").orEmpty()
                if (t.isNotEmpty()) sb.append(t)
            }
            sb.toString()
        } catch (_: Exception) {
            ""
        }
    }

    private fun callClaudeStreaming(
        apiKey: String,
        model: String,
        systemPrompt: String,
        recentHistory: List<ChatMessageEntity>,
        userMessage: String,
        imageBase64: String?,
        imageMimeType: String,
        onPartialText: ((String) -> Unit)?,
        onSentenceReady: ((String, Boolean) -> Unit)?
    ): Result<String> {
        val url = "https://api.anthropic.com/v1/messages"
        val turns = buildMergedAlternatingTurns(recentHistory, userMessage)
        val messagesArray = JSONArray()
        for ((index, turn) in turns.withIndex()) {
            val (role, text) = turn
            if (index == turns.lastIndex && role == "user" && !imageBase64.isNullOrBlank()) {
                val contentArr = JSONArray()
                    .put(
                        JSONObject()
                            .put("type", "image")
                            .put(
                                "source",
                                JSONObject()
                                    .put("type", "base64")
                                    .put("media_type", imageMimeType)
                                    .put("data", imageBase64)
                            )
                    )
                    .put(JSONObject().put("type", "text").put("text", text))
                messagesArray.put(JSONObject().put("role", role).put("content", contentArr))
            } else {
                messagesArray.put(JSONObject().put("role", role).put("content", text))
            }
        }

        val bodyJson = JSONObject()
            .put("model", model)
            .put("max_tokens", 1024)
            .put("stream", true)
            .put("system", systemPrompt)
            .put("messages", messagesArray)

        val request = Request.Builder()
            .url(url)
            .addHeader("x-api-key", apiKey)
            .addHeader("anthropic-version", "2023-06-01")
            .addHeader("Content-Type", "application/json")
            .addHeader("Accept", "text/event-stream")
            .post(bodyJson.toString().toRequestBody(jsonMediaType))
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                val rawErr = response.body?.string().orEmpty()
                return Result.failure(Exception(parseApiError(response.code, rawErr, "Claude")))
            }

            val contentType = response.header("Content-Type").orEmpty()
            val body = response.body ?: return Result.failure(Exception("Claude returned empty body."))
            if (!contentType.contains("event-stream", ignoreCase = true)) {
                val raw = body.string()
                val text = extractClaudeFullJson(raw)
                if (text.isNotEmpty()) {
                    onPartialText?.invoke(text)
                    onSentenceReady?.invoke(text, true)
                    return Result.success(text)
                }
                return Result.failure(Exception("Claude returned an empty response."))
            }

            val fullBuilder = StringBuilder()
            val sentenceSplitter = SentenceStreamSplitter(onSentenceReady)
            BufferedReader(InputStreamReader(body.byteStream(), Charsets.UTF_8)).use { reader ->
                while (true) {
                    val line = reader.readLine() ?: break
                    if (!line.startsWith("data:")) continue
                    val data = line.removePrefix("data:").trim()
                    if (data.isEmpty() || data == "[DONE]") continue
                    try {
                        val json = JSONObject(data)
                        if (json.optString("type") == "content_block_delta") {
                            val deltaText = json.optJSONObject("delta")?.optString("text").orEmpty()
                            if (deltaText.isNotEmpty()) {
                                fullBuilder.append(deltaText)
                                onPartialText?.invoke(fullBuilder.toString())
                                sentenceSplitter.append(deltaText)
                            }
                        }
                    } catch (_: Exception) {
                    }
                }
            }
            sentenceSplitter.flush()
            val reply = fullBuilder.toString().trim()
            return if (reply.isNotEmpty()) {
                Result.success(reply)
            } else {
                Result.failure(Exception("Claude returned an empty response."))
            }
        }
    }

    private fun extractClaudeFullJson(raw: String): String {
        return try {
            val json = JSONObject(raw)
            val contentArray = json.optJSONArray("content") ?: return ""
            val sb = StringBuilder()
            for (i in 0 until contentArray.length()) {
                val item = contentArray.optJSONObject(i)
                if (item?.optString("type") == "text") {
                    val t = item.optString("text")
                    if (t.isNotEmpty()) {
                        if (sb.isNotEmpty()) sb.append("\n")
                        sb.append(t)
                    }
                }
            }
            sb.toString().trim()
        } catch (_: Exception) {
            ""
        }
    }

    private fun callOpenAiCompatibleStreaming(
        baseUrl: String,
        apiKey: String,
        model: String,
        systemPrompt: String,
        recentHistory: List<ChatMessageEntity>,
        userMessage: String,
        imageBase64: String?,
        imageMimeType: String,
        onPartialText: ((String) -> Unit)?,
        onSentenceReady: ((String, Boolean) -> Unit)?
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

        if (!imageBase64.isNullOrBlank()) {
            val parts = JSONArray()
                .put(JSONObject().put("type", "text").put("text", userMessage))
                .put(
                    JSONObject()
                        .put("type", "image_url")
                        .put(
                            "image_url",
                            JSONObject().put("url", "data:$imageMimeType;base64,$imageBase64")
                        )
                )
            messagesArray.put(JSONObject().put("role", "user").put("content", parts))
        } else {
            messagesArray.put(
                JSONObject()
                    .put("role", "user")
                    .put("content", userMessage)
            )
        }

        val bodyJson = JSONObject()
            .put("model", model)
            .put("stream", true)
            .put("messages", messagesArray)

        val request = Request.Builder()
            .url(endpointUrl)
            .addHeader("Authorization", "Bearer $apiKey")
            .addHeader("Content-Type", "application/json")
            .addHeader("Accept", "text/event-stream")
            .addHeader("HTTP-Referer", "https://github.com/tohid2025-cell/Jarves")
            .addHeader("X-Title", "Jarvis Android")
            .post(bodyJson.toString().toRequestBody(jsonMediaType))
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                val rawErr = response.body?.string().orEmpty()
                return Result.failure(Exception(parseApiError(response.code, rawErr, "Provider")))
            }

            val contentType = response.header("Content-Type").orEmpty()
            val body = response.body ?: return Result.failure(Exception("Provider returned empty body."))
            if (!contentType.contains("event-stream", ignoreCase = true)) {
                val raw = body.string()
                val text = extractOpenAiFullJson(raw)
                if (text.isNotEmpty()) {
                    onPartialText?.invoke(text)
                    onSentenceReady?.invoke(text, true)
                    return Result.success(text)
                }
                return Result.failure(Exception("Provider returned an empty response."))
            }

            val fullBuilder = StringBuilder()
            val sentenceSplitter = SentenceStreamSplitter(onSentenceReady)
            BufferedReader(InputStreamReader(body.byteStream(), Charsets.UTF_8)).use { reader ->
                while (true) {
                    val line = reader.readLine() ?: break
                    if (!line.startsWith("data:")) continue
                    val data = line.removePrefix("data:").trim()
                    if (data.isEmpty() || data == "[DONE]") continue
                    try {
                        val json = JSONObject(data)
                        val choices = json.optJSONArray("choices")
                        val delta = choices?.optJSONObject(0)?.optJSONObject("delta")
                        val content = delta?.optString("content").orEmpty()
                        if (content.isNotEmpty()) {
                            fullBuilder.append(content)
                            onPartialText?.invoke(fullBuilder.toString())
                            sentenceSplitter.append(content)
                        }
                    } catch (_: Exception) {
                    }
                }
            }
            sentenceSplitter.flush()
            val reply = fullBuilder.toString().trim()
            return if (reply.isNotEmpty()) {
                Result.success(reply)
            } else {
                Result.failure(Exception("Provider returned an empty response."))
            }
        }
    }

    private fun extractOpenAiFullJson(raw: String): String {
        return try {
            val json = JSONObject(raw)
            val choices = json.optJSONArray("choices")
            val message = choices?.optJSONObject(0)?.optJSONObject("message")
            message?.optString("content")?.trim().orEmpty()
        } catch (_: Exception) {
            ""
        }
    }

    private class SentenceStreamSplitter(
        private val onSentenceReady: ((String, Boolean) -> Unit)?
    ) {
        private val buffer = StringBuilder()
        private var emittedAny = false

        fun append(delta: String) {
            if (onSentenceReady == null || delta.isEmpty()) return
            buffer.append(delta)
            drainCompleteSentences()
        }

        private fun drainCompleteSentences() {
            while (true) {
                val text = buffer.toString()
                val splitIdx = findSplitIndex(text)
                if (splitIdx < 0) break
                val sentence = text.substring(0, splitIdx + 1).trim()
                buffer.delete(0, splitIdx + 1)
                if (sentence.isNotEmpty()) {
                    val isFirst = !emittedAny
                    emittedAny = true
                    onSentenceReady?.invoke(sentence, isFirst)
                }
            }
        }

        private fun findSplitIndex(text: String): Int {
            for (i in text.indices) {
                val c = text[i]
                if ((c == '।' || c == '?' || c == '!' || c == '\n') && i >= 6) {
                    return i
                }
                if (c == '.' && i >= 12) {
                    val next = text.getOrNull(i + 1)
                    if (next == null || next.isWhitespace()) {
                        return i
                    }
                }
            }
            if (!emittedAny && text.length >= 90) {
                val spaceIdx = text.lastIndexOf(' ')
                if (spaceIdx >= 40) return spaceIdx
            }
            return -1
        }

        fun flush() {
            if (onSentenceReady == null) return
            val remaining = buffer.toString().trim()
            buffer.clear()
            if (remaining.isNotEmpty()) {
                val isFirst = !emittedAny
                emittedAny = true
                onSentenceReady.invoke(remaining, isFirst)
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
