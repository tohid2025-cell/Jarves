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

    @Test
    fun kaldiScaleFbankRetainsVariationForQuietSpeech() {
        val sampleCount = SpeakerFeatureExtractor.SAMPLE_RATE_HZ // 1 second
        val quietSine = FloatArray(sampleCount) { i ->
            (0.015 * kotlin.math.sin(2.0 * kotlin.math.PI * 260.0 * i / SpeakerFeatureExtractor.SAMPLE_RATE_HZ)).toFloat()
        }
        val trimmed = SpeakerFeatureExtractor.trimSilence(quietSine)
        assertTrue(trimmed.size >= SpeakerFeatureExtractor.SAMPLE_RATE_HZ / 2)

        val fbank = SpeakerFeatureExtractor.computeLogMelFbank80(trimmed)
        assertTrue(fbank.isNotEmpty())
        val firstFrame = fbank[fbank.size / 2]
        val minVal = firstFrame.min()
        val maxVal = firstFrame.max()
        assertTrue("Expected dynamic range > 1.0, was $minVal..$maxVal", (maxVal - minVal) > 1.0f)
    }

    @Test
    fun wavEncodingProducesValid44ByteHeader() {
        val pcm = ByteArray(320) { (it % 127).toByte() }
        val wav = com.example.voice.VoiceController.encodePcm16ToWav(pcm, 16000)
        assertEquals(364, wav.size)
        assertEquals('R'.code.toByte(), wav[0])
        assertEquals('I'.code.toByte(), wav[1])
        assertEquals('F'.code.toByte(), wav[2])
        assertEquals('F'.code.toByte(), wav[3])
        assertEquals('W'.code.toByte(), wav[8])
        assertEquals('A'.code.toByte(), wav[9])
        assertEquals('V'.code.toByte(), wav[10])
        assertEquals('E'.code.toByte(), wav[11])
    }

    @Test
    fun resourceManagerValidatesExtensionsAndSpeakerDefaults() {
        assertTrue(com.example.data.resources.AppResourceManager.isSafeDataFileName("speaker_embedding.onnx"))
        assertTrue(com.example.data.resources.AppResourceManager.isSafeDataFileName("bilingual_pack.json"))
        assertTrue(com.example.data.resources.AppResourceManager.isSafeDataFileName("voice_model.tflite"))
        assertTrue(!com.example.data.resources.AppResourceManager.isSafeDataFileName("dynamic.dex"))
        assertTrue(!com.example.data.resources.AppResourceManager.isSafeDataFileName("payload.apk"))
        assertTrue(!com.example.data.resources.AppResourceManager.isSafeDataFileName("native.so"))
        assertTrue(!com.example.data.resources.AppResourceManager.isSafeDataFileName("code.jar"))
        assertTrue(!com.example.data.resources.AppResourceManager.isSafeDataFileName("../escape.json"))
        assertEquals(
            0.54f,
            com.example.voice.verification.SpeakerVerificationSnapshot.DEFAULT_SIMILARITY_THRESHOLD,
            1e-4f
        )
    }

    @Test
    fun wakeAndSleepPhraseMatcherSupportsEnglishAndBengali() {
        assertTrue(com.example.voice.WakePhraseMatcher.isWakePhrase("Hey Jarvis"))
        assertTrue(com.example.voice.WakePhraseMatcher.isWakePhrase("হেই জারভিস"))
        assertTrue(com.example.voice.WakePhraseMatcher.isWakePhrase("হাই জারভেস"))
        assertTrue(com.example.voice.WakePhraseMatcher.isWakePhrase("Jarvis"))
        assertTrue(!com.example.voice.WakePhraseMatcher.isWakePhrase("বাই জারভিস"))
        assertTrue(!com.example.voice.WakePhraseMatcher.isWakePhrase("What is the weather?"))

        assertTrue(com.example.voice.WakePhraseMatcher.isSleepPhrase("Bye Jarvis"))
        assertTrue(com.example.voice.WakePhraseMatcher.isSleepPhrase("goodbye jarvis!"))
        assertTrue(com.example.voice.WakePhraseMatcher.isSleepPhrase("বাই জারভিস"))
        assertTrue(com.example.voice.WakePhraseMatcher.isSleepPhrase("বিদায় জারভেস।"))
        assertTrue(!com.example.voice.WakePhraseMatcher.isSleepPhrase("hello how are you"))
    }

    @Test
    fun bengaliFuzzyCommandDictionaryRecognizesPronunciationVariants() {
        val dict = com.example.voice.BengaliCommandDictionary
        // Wake variations (spelling / phonetic)
        assertTrue(dict.isWakePhrase("হে জরভিস"))
        assertTrue(dict.isWakePhrase("হেই জার্ভিস"))
        assertTrue(dict.isWakePhrase("হ্যালো জারভিস"))
        assertTrue(dict.isWakePhrase("এই জার্বিস"))
        assertTrue(dict.isWakePhrase("hey jarves"))
        assertTrue(dict.isWakePhrase("hey service"))

        // Sleep variations ("বাই জারভিস" ASR distortions)
        assertTrue(dict.isSleepPhrase("বাই জার্ভিস"))
        assertTrue(dict.isSleepPhrase("বায় জারভিস"))
        assertTrue(dict.isSleepPhrase("বাই জরভিস"))
        assertTrue(dict.isSleepPhrase("ভাই জারভিস"))
        assertTrue(dict.isSleepPhrase("buy jarvis"))
        assertTrue(dict.isSleepPhrase("জারভিস থামো"))
        assertTrue(!dict.isWakePhrase("বায় জার্ভিস"))

        // Clear cache fuzzy Bengali ASR variations
        assertTrue(dict.isClearCacheCommand("কেশ ক্লিন করো"))
        assertTrue(dict.isClearCacheCommand("ক্যাশ কিলিন করো"))
        assertTrue(!dict.isClearCacheCommand("আমার নাম রনি"))
        assertTrue(!dict.isWakePhrase("আজ আবহাওয়া কেমন"))
        assertTrue(!dict.isSleepPhrase("আজকে কাজ আছে"))

        assertEquals("বাই জারভিস", dict.normalizeTranscriptForAssistant("বায় জরভিস"))
    }

    @Test
    fun resumableDownloaderHelpersCheckShaStorageAndEta() {
        val temp = kotlin.io.path.createTempFile("jarvis_sha_test", ".bin").toFile()
        try {
            temp.writeBytes("jarvis-test-payload".toByteArray())
            val digest = com.example.data.resources.ResumableFileDownloader.computeSha256Hex(temp)
            assertEquals(64, digest.length)
            assertEquals(digest, com.example.data.resources.ResumableFileDownloader.computeSha256Hex(temp))

            assertTrue(
                com.example.data.resources.ResumableFileDownloader.hasEnoughStorage(
                    availableBytes = 100L * 1024L * 1024L,
                    expectedTotalBytes = 25L * 1024L * 1024L,
                    alreadyDownloadedPartBytes = 0L
                )
            )
            assertTrue(
                !com.example.data.resources.ResumableFileDownloader.hasEnoughStorage(
                    availableBytes = 20L * 1024L * 1024L,
                    expectedTotalBytes = 25L * 1024L * 1024L,
                    alreadyDownloadedPartBytes = 0L
                )
            )

            val eta = com.example.data.resources.ResumableFileDownloader.computeEtaSeconds(
                sessionBytesCopied = 2L * 1024L * 1024L,
                elapsedMs = 2000L,
                remainingBytes = 10L * 1024L * 1024L
            )
            assertEquals(10L, eta)
        } finally {
            temp.delete()
        }
    }

    @Test
    fun enrollmentTimingConstantsMatchSpec() {
        assertEquals(10_000L, com.example.voice.verification.EnrollmentRecorder.MAX_SPEECH_DURATION_MS)
        assertEquals(1_500L, com.example.voice.verification.EnrollmentRecorder.AUTO_STOP_SILENCE_MS)
        assertEquals(3_000L, com.example.voice.verification.EnrollmentRecorder.MIN_CLEAR_SPEECH_MS)
    }

    @Test
    fun modelsManifestFileHasValidChecksumsAndEntries() {
        val manifestFile = listOf(
            java.io.File("../resources/models_manifest.json"),
            java.io.File("resources/models_manifest.json")
        ).firstOrNull { it.isFile }
        assertTrue("models_manifest.json must exist in repo resources/", manifestFile != null)
        val raw = manifestFile!!.readText(Charsets.UTF_8)
        assertTrue(raw.contains("\"speaker_ecapa_tdnn\""))
        assertTrue(raw.contains("\"purpose_bn\""))
        assertTrue(raw.contains("\"size_mb\""))
        assertTrue(raw.contains("\"download_url\""))
        assertTrue(raw.contains("\"sha256\""))
        assertTrue(raw.contains("d71b85d9b48058ef68004f04f1b78acebefb9dfcf542e19b976a12a5ad1f10b0"))
    }

    @Test
    fun serviceAndJarvisVariantsWorkWithoutFalsePositives() {
        val dict = com.example.voice.BengaliCommandDictionary

        val expectedWakePhrases = listOf(
            "হেই সার্ভিস",
            "হে সার্ভিস",
            "হ্যালো সার্ভিস",
            "হেই জারভিজ",
            "হেই যারভিস",
            "হেই জার্ভিজ",
            "হেই চারভিস",
            "হেই জারবিস",
            "হেই জার্বিস",
            "hey service",
            "hey jarvis"
        )
        expectedWakePhrases.forEach { phrase ->
            assertTrue("Expected wake match for '$phrase'", dict.isWakePhrase(phrase))
            assertTrue("Should not match sleep for '$phrase'", !dict.isSleepPhrase(phrase))
        }

        val expectedSleepPhrases = listOf(
            "বাই সার্ভিস",
            "বায় সার্ভিস",
            "বায় সার্ভিস",
            "বাই জারভিজ",
            "বাই যারভিস",
            "বাই জারবিস",
            "bye service",
            "bye jarvis"
        )
        expectedSleepPhrases.forEach { phrase ->
            assertTrue("Expected sleep match for '$phrase'", dict.isSleepPhrase(phrase))
            assertTrue("Should not match wake for '$phrase'", !dict.isWakePhrase(phrase))
        }

        // Guard: plain "service" without wake/sleep prefix must NOT trigger
        assertTrue(!dict.isWakePhrase("কাস্টমার সার্ভিস নম্বর দাও"))
        assertTrue(!dict.isWakePhrase("customer service"))
        assertTrue(!dict.isSleepPhrase("কাস্টমার সার্ভিস বন্ধ"))
    }

    @Test
    fun voiceLockToggleCommandsAndJsonPackAreValid() {
        val dict = com.example.voice.BengaliCommandDictionary

        assertTrue(dict.isEnableOnlyMyVoiceCommand("শুধু আমার কথায় উত্তর দাও"))
        assertTrue(dict.isEnableOnlyMyVoiceCommand("শুধু আমার ভয়েসে উত্তর দাও"))
        assertTrue(dict.isEnableOnlyMyVoiceCommand("only respond to my voice"))
        assertTrue(!dict.isDisableOnlyMyVoiceCommand("শুধু আমার কথায় উত্তর দাও"))

        assertTrue(dict.isDisableOnlyMyVoiceCommand("সবার কথায় উত্তর দাও"))
        assertTrue(dict.isDisableOnlyMyVoiceCommand("respond to everyone"))
        assertTrue(dict.isDisableOnlyMyVoiceCommand("allow all voices"))
        assertTrue(!dict.isEnableOnlyMyVoiceCommand("সবার কথায় উত্তর দাও"))

        val jsonFile = listOf(
            java.io.File("../resources/bengali_commands.json"),
            java.io.File("resources/bengali_commands.json")
        ).firstOrNull { it.isFile }
        assertTrue("bengali_commands.json must exist in repo resources/", jsonFile != null)
        assertTrue(dict.updateFromJson(jsonFile!!.readText(Charsets.UTF_8)))
        assertTrue(dict.isWakePhrase("হেই সার্ভিস"))
        assertTrue(dict.isSleepPhrase("বাই জারভিজ"))
        assertTrue(dict.isEnableOnlyMyVoiceCommand("শুধু আমার কথায় উত্তর দাও"))
        assertTrue(dict.isDisableOnlyMyVoiceCommand("সবার কথায় উত্তর দাও"))
    }
}

