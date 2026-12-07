package ru.my.traty.capture.utility

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.my.traty.ai.LlmClient
import ru.my.traty.data.apartments.UtilityTemplate
import java.io.IOException

class UtilityVoiceParserTest {
    private val templates = listOf(
        UtilityTemplate(id = 1L, apartmentId = 1L, name = "Электроснабжение", note = "Мосэнергосбыт · л/с 123"),
        UtilityTemplate(id = 2L, apartmentId = 1L, name = "Водоснабжение"),
    )

    @Test
    fun offlineParsesSimpleServiceAndAmount() = runTest {
        val result = UtilityVoiceParser.parse("Электроснабжение 1800р", emptyList(), llm = null)
        assertFalse(result.usedAi)
        assertEquals(1, result.items.size)
        assertEquals("Электроснабжение", result.items.single().name)
        assertEquals(180_000L, result.items.single().amountKopecks)
    }

    @Test
    fun offlineMatchesSynonymToSavedTemplateAndExtractsNote() = runTest {
        val result = UtilityVoiceParser.parse(
            "Свет 1950 рублей, поставщик Мосэнергосбыт, лицевой счёт 7788",
            templates,
            llm = null,
        )
        val item = result.items.single()
        assertEquals("Электроснабжение", item.name)
        assertEquals("Электроснабжение", item.matchedTemplate)
        assertEquals(195_000L, item.amountKopecks)
        assertTrue(item.note.orEmpty().contains("л/с 7788"))
    }

    @Test
    fun offlineParsesMultipleServicesInOnePhrase() = runTest {
        val result = UtilityVoiceParser.parse("Электроснабжение 1800 и вода 950", templates, llm = null)
        assertEquals(2, result.items.size)
        assertEquals("Электроснабжение", result.items[0].name)
        assertEquals(180_000L, result.items[0].amountKopecks)
        assertEquals("Водоснабжение", result.items[1].name)
        assertEquals(95_000L, result.items[1].amountKopecks)
    }

    @Test
    fun aiParsesStructuredServiceAndFormattedNote() = runTest {
        val fakeLlm = object : LlmClient {
            override val name = "Fake"
            override suspend fun complete(system: String, user: String, jsonMode: Boolean): String =
                """{"items":[{"name":"Электроснабжение","amount":1800.5,"note":"Мосэнергосбыт · л/с 45218-99","matchedTemplate":"Электроснабжение"}]}"""
        }
        val result = UtilityVoiceParser.parse("свет тысяча восемьсот с полтиной", templates, fakeLlm)
        assertTrue(result.usedAi)
        val item = result.items.single()
        assertEquals("Электроснабжение", item.name)
        assertEquals(180_050L, item.amountKopecks)
        assertEquals("Мосэнергосбыт · л/с 45218-99", item.note)
    }

    @Test
    fun aiNullNoteAndMatchedTemplateBecomeNullNotLiteralNullText() = runTest {
        val fakeLlm = object : LlmClient {
            override val name = "Fake"
            override suspend fun complete(system: String, user: String, jsonMode: Boolean): String =
                """{"items":[{"name":"Электроснабжение","amount":1800,"note":null,"matchedTemplate":null},{"name":"Водоснабжение","amount":500,"note":"null","matchedTemplate":""}]}"""
        }
        val result = UtilityVoiceParser.parse("электроснабжение 1800 и водоснабжение 500", templates, fakeLlm)
        assertTrue(result.usedAi)
        assertEquals(2, result.items.size)
        assertEquals(null, result.items[0].note)
        assertEquals(null, result.items[0].matchedTemplate)
        assertEquals(null, result.items[1].note)
        assertEquals(null, result.items[1].matchedTemplate)
    }

    @Test
    fun aiNetworkFailureFallsBackToOfflineWithNotice() = runTest {
        val failingLlm = object : LlmClient {
            override val name = "Failing"
            override suspend fun complete(system: String, user: String, jsonMode: Boolean): String {
                throw IOException("timeout")
            }
        }
        val result = UtilityVoiceParser.parse("Электроснабжение 1800", templates, failingLlm)
        assertFalse(result.usedAi)
        assertNotNull(result.notice)
        assertEquals(180_000L, result.items.single().amountKopecks)
    }

    @Test
    fun offlineKeepsAccountNumberAsNoteInSingleService() = runTest {
        val result = UtilityVoiceParser.parse(
            "Электроснабжение 1800,50, Мосэнергосбыт лицевой счёт 12345",
            emptyList(),
            llm = null,
        )
        assertEquals(1, result.items.size)
        val item = result.items.single()
        assertEquals("Электроснабжение", item.name)
        assertEquals(180_050L, item.amountKopecks)
        assertTrue(item.note.orEmpty().contains("л/с 12345"))
    }

    @Test
    fun formatNoteUsesAiAndFallsBackCleanly() = runTest {
        val fakeLlm = object : LlmClient {
            override val name = "Fake"
            override suspend fun complete(system: String, user: String, jsonMode: Boolean): String =
                """{"note":"Мосэнергосбыт · л/с 45218-99"}"""
        }
        assertEquals(
            "Мосэнергосбыт · л/с 45218-99",
            UtilityVoiceParser.formatNote("мосэнергосбыт лицевой счет 45218 99", fakeLlm),
        )
        assertEquals(
            "Мосэнергосбыт · л/с 123",
            UtilityVoiceParser.formatNote("заметка: поставщик Мосэнергосбыт, лицевой счёт 123", null),
        )
    }
}
