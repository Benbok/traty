package ru.my.traty.assistant

enum class EntryTypeHint { EXPENSE, INCOME }

data class ExtractedEntryPhrase(val phrase: String, val forcedType: EntryTypeHint? = null)

/** Распознавание команд создания траты или дохода («запиши трату кофе 250», «добавь доход зарплата 50000»). */
internal object EntryCommands {
    private val leadingVerbRe = Regex("""^\s*(?:пожалуйста\s*,?\s*)?(?:запиш\S*|добав\S*|внес\S*|учт\S*|созда\S*|занес\S*)(?![\p{L}])""")
    private val verbWithTypeRe = Regex("""(?<![\p{L}])(?:запиш\S*|добав\S*|внес\S*|учт\S*|созда\S*|занес\S*)\s+(?:мне\s+)?(?:нов\S*\s+)?(?:в\s+)?(?:трат\S*|расход\S*|покупк\S*|доход\S*|поступлен\S*|пополнен\S*|заработок\S*)""")
    private val otherRe = Regex("""(?<![\p{L}])(лимит\S*|план\S*|бюджет\S*|подписк\S*|задач\S*|задани\S*|цел[ьиею]\S*|рассрочк\S*|кредит\S*|долг\S*|счетчик\S*|показан\S*|категори\S*|правил\S*|к\s+лимиту|в\s+план)""")
    private val questionRe = Regex("""^\s*(?:сколько|как|почему|зачем|когда|можно\s+ли|где|что|какой|какие)\b""")
    private val amountRe = Regex("""\d[\d\s\u00A0]*(?:[.,]\d+)?|тыс\S*|сто|двести|триста|четыреста|пят\S*|шест\S*|сем\S*|восем\S*|девят\S*|десят\S*""")
    private val incomeCueRe = Regex("""(?<![\p{L}])(доход\S*|поступлен\S*|пополнен\S*|зачислен\S*|заработ\S*)(?![\p{L}])""")
    private val expenseCueRe = Regex("""(?<![\p{L}])(трат\S*|расход\S*|покупк\S*)(?![\p{L}])""")
    private val prefixStripRe = Regex(
        """^\s*(?:пожалуйста\s*,?\s*)?(?:запиш\S*|добав\S*|внес\S*|учт\S*|созда\S*|занес\S*)(?:\s+мне)?(?:\s+пожалуйста)?(?:\s+нов\S*)?(?:\s+(?:в|как))?(?:\s+(?:трат\S*|расход\S*|покупк\S*|операци\S*))?\s*[:,—-]?\s*""",
        RegexOption.IGNORE_CASE,
    )

    fun detect(text: String, q: AssistantQuery): AssistantQuery? {
        if (otherRe.containsMatchIn(text)) return null
        if (q.intent == Intents.ADD_ENTRY) return q
        if (questionRe.containsMatchIn(text)) return null
        if (!matchesCreateCommand(text)) return null
        return q.copy(intent = Intents.ADD_ENTRY)
    }

    fun guess(text: String): AssistantQuery? {
        if (otherRe.containsMatchIn(text)) return null
        if (questionRe.containsMatchIn(text)) return null
        if (!matchesCreateCommand(text)) return null
        return AssistantQuery(intent = Intents.ADD_ENTRY)
    }

    private fun matchesCreateCommand(text: String): Boolean {
        if (verbWithTypeRe.containsMatchIn(text)) return true
        return leadingVerbRe.containsMatchIn(text) && amountRe.containsMatchIn(text)
    }

    fun extractPhrase(question: String): ExtractedEntryPhrase {
        val folded = fold(question)
        val forcedType = when {
            incomeCueRe.containsMatchIn(folded) && !expenseCueRe.containsMatchIn(folded) -> EntryTypeHint.INCOME
            expenseCueRe.containsMatchIn(folded) && !incomeCueRe.containsMatchIn(folded) -> EntryTypeHint.EXPENSE
            else -> null
        }
        val stripped = question.replace(prefixStripRe, "").trim()
        return ExtractedEntryPhrase(phrase = stripped.ifBlank { question.trim() }, forcedType = forcedType)
    }
}
