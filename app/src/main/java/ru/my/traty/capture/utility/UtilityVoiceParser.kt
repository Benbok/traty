package ru.my.traty.capture.utility

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import ru.my.traty.ai.LlmClient
import ru.my.traty.ai.SpokenAmountParser
import ru.my.traty.data.apartments.UtilityServiceDraft
import ru.my.traty.data.apartments.UtilityTemplate
import ru.my.traty.data.normalizeName
import ru.my.traty.data.sameName
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale

data class UtilityVoiceResult(
    val items: List<UtilityServiceDraft>,
    val usedAi: Boolean,
    val notice: String? = null,
)

object UtilityVoiceParser {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    suspend fun parse(
        text: String,
        templates: List<UtilityTemplate>,
        llm: LlmClient?,
    ): UtilityVoiceResult {
        val clean = text.trim()
        require(clean.isNotEmpty()) { "Фраза пустая. Назовите услугу и сумму, например: «Электроснабжение 1800»" }
        if (llm == null) {
            return UtilityVoiceResult(OfflineUtilityParser.parse(clean, templates), usedAi = false)
        }
        return try {
            val raw = llm.complete(UtilityPrompt.serviceSystem(templates), clean, jsonMode = true)
            val parsed = parseAiResponse(raw, templates)
            if (parsed.isNotEmpty()) {
                UtilityVoiceResult(parsed, usedAi = true)
            } else {
                UtilityVoiceResult(
                    OfflineUtilityParser.parse(clean, templates),
                    usedAi = false,
                    notice = "ИИ не смог разобрать фразу — разобрано локально",
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            UtilityVoiceResult(
                OfflineUtilityParser.parse(clean, templates),
                usedAi = false,
                notice = "ИИ недоступен — разобрано локально",
            )
        }
    }

    suspend fun formatNote(text: String, llm: LlmClient?): String {
        val clean = text.trim()
        require(clean.isNotEmpty()) { "Скажите заметку, например: поставщика или лицевой счёт" }
        if (llm == null) return OfflineUtilityParser.formatNote(clean)
        return try {
            val raw = llm.complete(UtilityPrompt.noteSystem(), clean, jsonMode = true)
            val note = json.parseToJsonElement(extractJsonObject(raw)).jsonObject.str("note")
            note ?: OfflineUtilityParser.formatNote(clean)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            OfflineUtilityParser.formatNote(clean)
        }
    }

    internal fun parseAiResponse(raw: String, templates: List<UtilityTemplate>): List<UtilityServiceDraft> {
        val root = json.parseToJsonElement(extractJsonObject(raw)).jsonObject
        val items = root["items"]?.jsonArray ?: return emptyList()
        return items.mapNotNull { elem ->
            val obj = elem.jsonObject
            val amount = obj["amount"]?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null
            if (amount < 0.0 || !amount.isFinite()) return@mapNotNull null
            val kopecks = runCatching {
                BigDecimal.valueOf(amount).movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact()
            }.getOrNull() ?: return@mapNotNull null
            val matched = obj.str("matchedTemplate")
            val resolvedTemplate = matched?.let { m -> templates.firstOrNull { sameName(it.name, m) }?.name }
            val rawName = obj.str("name") ?: resolvedTemplate ?: return@mapNotNull null
            val note = obj.str("note")
            UtilityServiceDraft(
                name = resolvedTemplate ?: rawName,
                amountKopecks = kopecks,
                note = note,
                matchedTemplate = resolvedTemplate,
            )
        }
    }

    private fun JsonObject.str(key: String): String? {
        val prim = this[key] as? JsonPrimitive ?: return null
        if (prim is JsonNull || !prim.isString) return null
        val clean = prim.contentOrNull?.trim() ?: return null
        return clean.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
    }

    private fun extractJsonObject(raw: String): String {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        return if (start >= 0 && end > start) raw.substring(start, end + 1) else raw
    }
}

internal object OfflineUtilityParser {
    private val currencyRe = Regex("""(?<![\p{L}])(руб(лей|ля|ль)?|р\.?)(?![\p{L}])|₽""", RegexOption.IGNORE_CASE)
    private val fillerRe = Regex("""^(запиши|добавь|внеси|начисление|платёж|платеж|оплата)\s+""", RegexOption.IGNORE_CASE)
    private val noteMarkerRe = Regex(
        """(?<![\p{L}])(лицев\p{L}*\s+сч[её]т\p{L}*|л\s*/\s*с|поставщик\p{L}*|реализатор\p{L}*|компания|договор\p{L}*|заметк\p{L}*|комментар\p{L}*)(?![\p{L}])""",
        RegexOption.IGNORE_CASE,
    )
    private val multiSplitRe = Regex("""\s*(?:[,;](?!\d)|\s+и\s+)\s*""", RegexOption.IGNORE_CASE)
    private val ruLocale = Locale.forLanguageTag("ru")
    private val synonyms: List<Pair<List<String>, String>> = listOf(
        listOf("свет", "электр") to "электроснабжение",
        listOf("вода", "водоснабж", "хвс", "гвс", "водоотвед") to "водоснабжение",
        listOf("газ") to "газоснабжение",
        listOf("тепл", "отоплен") to "отопление",
        listOf("мусор", "тко", "вывоз") to "вывоз мусора",
        listOf("капремонт", "капитальн") to "капитальный ремонт",
        listOf("содержан", "квартплат", "управляющ", "жкх") to "содержание жилья",
        listOf("интернет", "вайфай", "wi-fi") to "интернет",
        listOf("домофон") to "домофон",
    )

    fun parse(text: String, templates: List<UtilityTemplate>): List<UtilityServiceDraft> {
        val clauses = multiSplitRe.split(text.trim()).filter { it.isNotBlank() }
        if (clauses.size >= 2 && isServiceClause(clauses.first())) {
            val grouped = mutableListOf(clauses.first())
            var serviceCount = 1
            for (clause in clauses.drop(1)) {
                if (isServiceClause(clause)) {
                    grouped += clause
                    serviceCount++
                } else {
                    grouped[grouped.lastIndex] = "${grouped.last()}, $clause"
                }
            }
            if (serviceCount >= 2) {
                return grouped.map { parseSingle(it, templates) }
            }
        }
        return listOf(parseSingle(text, templates))
    }

    private fun isServiceClause(clause: String): Boolean {
        val cleaned = clause.trim().replace(fillerRe, "").trim()
        val amount = SpokenAmountParser.find(cleaned) ?: return false
        val marker = noteMarkerRe.find(cleaned)
        return marker == null || marker.range.first > amount.range.first
    }

    private fun parseSingle(text: String, templates: List<UtilityTemplate>): UtilityServiceDraft {
        val cleaned = text.trim().replace(fillerRe, "").trim()
        val amount = SpokenAmountParser.find(cleaned)
            ?: throw IllegalArgumentException("Не удалось найти сумму. Скажите, например: «Электроснабжение 1800 рублей»")
        val kopecks = runCatching {
            BigDecimal.valueOf(amount.value).movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact()
        }.getOrNull() ?: throw IllegalArgumentException("Слишком большая сумма")

        val before = cleaned.substring(0, amount.range.first).trim(' ', ',', ';', ':', '-', '—', '–')
        val after = cleaned.substring(amount.range.last + 1)
            .replace(currencyRe, " ")
            .replace(Regex("""\s+"""), " ")
            .trim(' ', ',', ';', ':', '-', '—', '–')

        val markerInBefore = noteMarkerRe.find(before)
        val (rawNamePart, extraBeforeNote) = if (markerInBefore != null) {
            before.substring(0, markerInBefore.range.first).trim(' ', ',', ';', ':', '-', '—', '–') to
                before.substring(markerInBefore.range.first).trim()
        } else {
            before to ""
        }

        val rawName = rawNamePart.ifBlank {
            after.takeIf { it.isNotBlank() }?.let {
                val m = noteMarkerRe.find(it)
                if (m != null) it.substring(0, m.range.first).trim() else it.split(',', ';').first().trim()
            }.orEmpty()
        }
        require(rawName.isNotBlank()) { "Не удалось определить название услуги. Скажите, например: «Электроснабжение 1800»" }

        val rawNoteParts = listOfNotNull(
            extraBeforeNote.takeIf { it.isNotBlank() },
            if (rawNamePart.isNotBlank()) after.takeIf { it.isNotBlank() } else {
                val remainder = after.removePrefix(rawName).trim(' ', ',', ';', ':', '-', '—', '–')
                remainder.takeIf { it.isNotBlank() }
            },
        )
        val formattedNote = rawNoteParts.joinToString(" · ")
            .takeIf { it.isNotBlank() }
            ?.let(::formatNote)
            ?.takeIf { it.isNotBlank() }

        val matched = matchTemplate(rawName, templates)
        val finalName = matched?.name ?: capitalizeRu(rawName)
        return UtilityServiceDraft(
            name = finalName,
            amountKopecks = kopecks,
            note = formattedNote,
            matchedTemplate = matched?.name,
        )
    }

    fun formatNote(raw: String): String {
        val cleaned = raw.trim()
            .replace(Regex("""(?<![\p{L}])(заметка|комментарий)\s*:?\s*""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""(?<![\p{L}])лицев\p{L}*\s+сч[её]т(?![\p{L}])""", RegexOption.IGNORE_CASE), "л/с")
            .replace(Regex("""(?<![\p{L}])(?:поставщик|реализатор)\s*:?\s*""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s*,\s*"""), " · ")
            .replace(Regex("""\s+"""), " ")
            .trim(' ', ',', ';', ':', '-', '—', '–', '·')
        return if (cleaned.isEmpty()) "" else capitalizeRu(cleaned)
    }

    private fun matchTemplate(rawName: String, templates: List<UtilityTemplate>): UtilityTemplate? {
        if (templates.isEmpty()) return null
        templates.firstOrNull { sameName(it.name, rawName) }?.let { return it }
        val normalized = normalizeName(rawName).lowercase(ruLocale)
        templates.firstOrNull {
            val tNorm = normalizeName(it.name).lowercase(ruLocale)
            tNorm.contains(normalized) || normalized.contains(tNorm)
        }?.let { return it }
        val canonical = synonyms.firstOrNull { (keys, _) -> keys.any { normalized.contains(it) } }?.second
        return canonical?.let { c ->
            val prefix = c.take(5).lowercase(ruLocale)
            templates.firstOrNull { normalizeName(it.name).lowercase(ruLocale).contains(prefix) }
        }
    }

    private fun capitalizeRu(s: String): String {
        val first = s.firstOrNull() ?: return s
        return first.titlecase(ruLocale) + s.drop(1)
    }
}
