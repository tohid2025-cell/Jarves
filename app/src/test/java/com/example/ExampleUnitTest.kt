package com.example

import com.example.data.local.ChatCacheCommands
import com.example.data.local.ChatMessageEntity
import com.example.data.local.JarvisDao
import com.example.data.local.JarvisRepository
import com.example.data.local.MemoryNoteEntity
import com.example.model.AiProvider
import com.example.model.AppLanguage
import com.example.voice.verification.SpeakerFeatureExtractor
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    private class FakeJarvisDao : JarvisDao {
        override fun observeAllNotes(): Flow<List<MemoryNoteEntity>> = flowOf(emptyList())
        override suspend fun getAllNotesSnapshot(): List<MemoryNoteEntity> = emptyList()
        override suspend fun insertNote(note: MemoryNoteEntity): Long = 1L
        override suspend fun updateNote(note: MemoryNoteEntity) {}
        override suspend fun deleteNoteById(id: Long) {}
        override fun observeAllMessages(): Flow<List<ChatMessageEntity>> = flowOf(emptyList())
        override suspend fun getRecentMessages(limit: Int): List<ChatMessageEntity> = emptyList()
        override suspend fun insertMessage(message: ChatMessageEntity): Long = 1L
        override suspend fun clearAllMessages() {}
    }

    @Test
    fun memoryExtractionSupportsEnglishAndBengali() {
        val repo = JarvisRepository(FakeJarvisDao())

        assertEquals(
            "my flight is at 8 PM",
            repo.extractMemoryNoteIfPresent("Remember that my flight is at 8 PM")
        )
        assertEquals(
            "আমার মিটিং কাল সকাল ১০টায়",
            repo.extractMemoryNoteIfPresent("মনে রাখো আমার মিটিং কাল সকাল ১০টায়")
        )
        assertEquals(
            "আমার পিন ৯৯৮৮",
            repo.extractMemoryNoteIfPresent("মনে করে রাখো আমার পিন ৯৯৮৮")
        )
        assertEquals(
            "আমার বাসা মিরপুরে",
            repo.extractMemoryNoteIfPresent("আমার বাসা মিরপুরে, এটা মনে করে রাখো")
        )
        assertNull(repo.extractMemoryNoteIfPresent("What is on my schedule?"))
    }

    @Test
    fun systemPromptIncludesSavedNotesAndCrossProviderContext() {
        val repo = JarvisRepository(FakeJarvisDao())
        val prompt = repo.buildSystemPrompt(
            language = AppLanguage.BENGALI,
            notes = listOf(MemoryNoteEntity(id = 1, content = "Favorite tea is masala chai")),
            recentCrossProviderContext = listOf(
                ChatMessageEntity(
                    role = "user",
                    content = "Hello Gemini",
                    providerId = AiProvider.GEMINI.id,
                    modelName = "gemini-2.5-flash",
                    languageCode = "bn"
                )
            )
        )

        assertTrue(prompt.contains("Favorite tea is masala chai"))
        assertTrue(prompt.contains("বাংলা"))
        assertTrue(prompt.contains("Hello Gemini"))
        assertTrue(prompt.contains("জারভিস"))
        assertTrue(!prompt.contains("Jarvis (gemini)"))
    }

    @Test
    fun officialApiKeyUrlsPointToProviderConsoles() {
        assertEquals("https://aistudio.google.com/app/apikey", AiProvider.GEMINI.officialApiKeyUrl())
        assertEquals("https://console.anthropic.com/settings/keys", AiProvider.CLAUDE.officialApiKeyUrl())
        assertEquals("https://platform.openai.com/api-keys", AiProvider.OPENAI.officialApiKeyUrl())
        assertEquals(
            "https://openrouter.ai/keys",
            AiProvider.CUSTOM.officialApiKeyUrl("https://openrouter.ai/api/v1")
        )
    }

    @Test
    fun githubRepoAndVersionParsingWorks() {
        assertEquals(
            "tohid2025-cell/Jarves",
            com.example.data.network.AppUpdateChecker.parseGithubOwnerRepo("https://github.com/tohid2025-cell/Jarves")
        )
        assertEquals(
            "tohid/jarvis",
            com.example.data.network.AppUpdateChecker.parseGithubOwnerRepo("tohid/jarvis.git")
        )
        assertNull(
            com.example.data.network.AppUpdateChecker.parseGithubOwnerRepo("tohid2025-cell")
        )
        val parsed = com.example.data.network.AppUpdateChecker.parseRemoteVersion(
            """
            defaultConfig {
              versionCode = 17
              versionName = "2.6"
            }
            """.trimIndent()
        )
        assertEquals(17, parsed.first)
        assertEquals("2.6", parsed.second)
    }

    @Test
    fun voiceSelectionResolvesKnownAndFallbackVoices() {
        val voice = com.example.model.JarvisVoice.fromApiName("Aoede")
        assertEquals(com.example.model.JarvisVoice.AOEDE, voice)
        assertTrue(voice.isFemale)
        assertEquals(
            com.example.model.JarvisVoice.PUCK,
            com.example.model.JarvisVoice.fromApiName("unknown")
        )
    }

    @Test
    fun top50CatalogContains50ModelsWithWebsitesAndUrls() {
        val catalog = com.example.model.TopModelsCatalog.top50
        assertEquals(50, catalog.size)
        assertEquals((1..50).toList(), catalog.map { it.rank })
        assertTrue(catalog.all { it.websiteName.isNotBlank() && it.apiKeyUrl.startsWith("https://") })
        assertEquals("groq", com.example.model.TopModelsCatalog.platformSlotForUrl("https://api.groq.com/openai/v1"))
        assertEquals("deepseek", com.example.model.TopModelsCatalog.platformSlotForUrl("https://api.deepseek.com/v1"))
    }

    @Test
    fun liveVoiceControllerRoutingUsesLiveOnlyWhenOnlineAndSwitchedOn() {
        assertTrue(
            com.example.voice.LiveVoiceController.shouldUseLiveVoice(
                liveSwitchEnabled = true,
                isInternetAvailable = true,
                hasGeminiKey = true
            )
        )
        assertTrue(
            !com.example.voice.LiveVoiceController.shouldUseLiveVoice(
                liveSwitchEnabled = true,
                isInternetAvailable = false,
                hasGeminiKey = true
            )
        )
        assertTrue(
            !com.example.voice.LiveVoiceController.shouldUseLiveVoice(
                liveSwitchEnabled = false,
                isInternetAvailable = true,
                hasGeminiKey = true
            )
        )
        assertEquals(
            com.example.voice.LiveVoiceController.DEFAULT_LIVE_MODEL,
            com.example.voice.LiveVoiceController.resolveLiveModel("gemini-2.5-flash")
        )
        assertEquals(
            "gemini-2.5-flash-native-audio-preview-12-2025",
            com.example.voice.LiveVoiceController.resolveLiveModel("models/gemini-2.5-flash-native-audio-preview-12-2025")
        )
    }

    @Test
    fun clearCacheCommandDetectionMatchesEnglishAndBengali() {
        assertTrue(ChatCacheCommands.isClearCacheCommand("clear cache"))
        assertTrue(ChatCacheCommands.isClearCacheCommand("Clean Cache."))
        assertTrue(ChatCacheCommands.isClearCacheCommand("Jarvis clear cache"))
        assertTrue(ChatCacheCommands.isClearCacheCommand("ক্যাশ ক্লিন করো"))
        assertTrue(ChatCacheCommands.isClearCacheCommand("জারভিস ক্যাশ ক্লিয়ার করো।"))
        assertTrue(!ChatCacheCommands.isClearCacheCommand("Remember that my flight is at 8 PM"))
        assertTrue(!ChatCacheCommands.isClearCacheCommand("Tell me what cache means"))
    }

    @Test
    fun speakerFeatureExtractorComputesLogMelAndCosineSimilarity() {
        val sampleCount = SpeakerFeatureExtractor.SAMPLE_RATE_HZ // 1 second
        val sineWave = FloatArray(sampleCount) { i ->
            (0.25 * kotlin.math.sin(2.0 * kotlin.math.PI * 220.0 * i / SpeakerFeatureExtractor.SAMPLE_RATE_HZ)).toFloat()
        }
        val fbank = SpeakerFeatureExtractor.computeLogMelFbank80(sineWave)
        assertTrue(fbank.size > 90)
        assertEquals(SpeakerFeatureExtractor.NUM_MEL_BINS, fbank[0].size)

        val e1 = floatArrayOf(1f, 2f, 3f, 0f)
        val e2 = floatArrayOf(1f, 2f, 3f, 0f)
        val eOrth = floatArrayOf(0f, 0f, 0f, 5f)
        assertEquals(1.0f, SpeakerFeatureExtractor.cosineSimilarity(e1, e2), 1e-4f)
        assertEquals(0.0f, SpeakerFeatureExtractor.cosineSimilarity(e1, eOrth), 1e-4f)

        val avg = SpeakerFeatureExtractor.averageEmbeddings(listOf(e1, e2))
        assertEquals(1.0f, SpeakerFeatureExtractor.cosineSimilarity(avg, e1), 1e-4f)
    }
}
