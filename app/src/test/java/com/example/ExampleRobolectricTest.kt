package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Jarvis", appName)
    }

    @Test
    fun `offline text pack strips media fields and external api config omits keys`() {
        val json = """
            {
              "pack_name": "rajbari-2012",
              "pack_date": "2026-01-10",
              "license": "CC BY-SA 4.0",
              "language": "bn",
              "items": [
                {
                  "title": "রাজবাড়ী",
                  "date": "2012-05-01",
                  "source_url": "https://bn.wikipedia.org/wiki/Rajbari",
                  "source_name": "Wikipedia",
                  "license": "CC BY-SA 4.0",
                  "short_text": "রাজবাড়ী বাংলাদেশের একটি জেলা।",
                  "image_base64": "IGNORED_MEDIA"
                }
              ]
            }
        """.trimIndent()
        val pack = com.example.data.resources.OfflineTextPackManager.parsePackJson("../evil/rajbari-2012.json", json)
        assertNotNull(pack)
        assertEquals("rajbari-2012.json", pack!!.fileName)
        assertEquals(1, pack.items.size)
        assertFalse(com.example.data.resources.OfflineTextPackManager.encodePackJson(pack).contains("IGNORED_MEDIA"))

        val apiList = listOf(
            com.example.data.local.ExternalApiConfig("ext_1", "Weather API", "weather", "https://api.example.com", false)
        )
        val encoded = com.example.data.local.ExternalApiConfig.encodeList(apiList)
        assertFalse(encoded.contains("apiKey", ignoreCase = true))
        val decoded = com.example.data.local.ExternalApiConfig.decodeList(encoded)
        assertEquals(1, decoded.size)
        assertFalse(decoded[0].enabled)
    }

    @Test
    fun `barge in and enrollment strings resolve in English and Bangla`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        com.example.i18n.AppStrings.init(context)
        assertEquals(
            "Interrupt when I speak",
            com.example.i18n.AppStrings.get(com.example.model.AppLanguage.ENGLISH, R.string.str_barge_in_title)
        )
        assertEquals(
            "কথার সময় আমার কথায় থামুক",
            com.example.i18n.AppStrings.get(com.example.model.AppLanguage.BENGALI, R.string.str_barge_in_title)
        )
        assertEquals(
            "Stop",
            com.example.i18n.AppStrings.get(com.example.model.AppLanguage.ENGLISH, R.string.str_stop_speech_button)
        )
        assertEquals(
            "থামো",
            com.example.i18n.AppStrings.get(com.example.model.AppLanguage.BENGALI, R.string.str_stop_speech_button)
        )
    }

    @Test
    fun `floating orb strings resolve in English and Bangla`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        com.example.i18n.AppStrings.init(context)
        val enTitle = com.example.i18n.AppStrings.get(
            com.example.model.AppLanguage.ENGLISH,
            R.string.str_floating_orb_section
        )
        val bnTitle = com.example.i18n.AppStrings.get(
            com.example.model.AppLanguage.BENGALI,
            R.string.str_floating_orb_section
        )
        assertNotNull(enTitle)
        assertNotNull(bnTitle)
        assertFalse(enTitle.isBlank())
        assertFalse(bnTitle.isBlank())
        val enSize = com.example.i18n.AppStrings.get(
            com.example.model.AppLanguage.ENGLISH,
            R.string.str_floating_orb_size_value,
            60
        )
        val bnSize = com.example.i18n.AppStrings.get(
            com.example.model.AppLanguage.BENGALI,
            R.string.str_floating_orb_size_value,
            60
        )
        assertFalse(enSize.isBlank())
        assertFalse(bnSize.isBlank())
    }
}
