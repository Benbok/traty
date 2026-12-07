package ru.my.traty.assistant

import ru.my.traty.data.purchases.PurchaseGoalStatus
import ru.my.traty.data.purchases.dailyPurchaseAmount
import ru.my.traty.ui.formatRub
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.time.temporal.ChronoUnit

/** Предложение переноса срока накопления на покупку с предрасчётом дневного взноса. */
data class PurchaseGoalRescheduleProposal(
    val goalId: Long,
    val title: String,
    val targetKopecks: Long,
    val savedKopecks: Long,
    val oldDueEpochDay: Long,
    val newDueEpochDay: Long,
    val currentDailyKopecks: Long,
    val newDailyKopecks: Long,
    val summary: String,
    val expectedResult: String,
)

/** Разбор будущих и явных дат для переноса срока покупки. */
internal object AssistantFutureDates {
    private val MONTH_STEMS = listOf("январ", "феврал", "март", "апрел", "ма", "июн", "июл", "август", "сентябр", "октябр", "ноябр", "декабр")
    private val numericDate = DateTimeFormatter.ofPattern("dd.MM.uuuu").withResolverStyle(ResolverStyle.STRICT)
    private val isoRe = Regex("""(?<![\p{L}\d])(\d{4}-\d{2}-\d{2})(?![\p{L}\d])""")
    private val dotRe = Regex("""(?<![\p{L}\d])(\d{2}\.\d{2}\.\d{4})(?![\p{L}\d])""")
    private val dayMonthRe = Regex("""(?<![\p{L}\d])(\d{1,2})\s+${QuestionDates.MONTH}(?:\s+(\d{4})(?:\s*г\S*)?)?(?![\p{L}])""")
    private val relativeRe = Regex("""(?<![\p{L}])через\s+(\d{1,3}|пару|одну|один|две|два|три|четыре|пять|шесть|)\s*(дн\S*|день|недел\S*|месяц\S*|год\S*)(?![\p{L}])""")
    private val endMonthRe = Regex("""(?<![\p{L}])(?:в|на|к|до)\s+конц(?:е|у|а)\s+месяца|конец\s+месяца(?![\p{L}])""")
    private val pastWordRe = Regex("""(?<![\p{L}])(позавчера|вчера)(?![\p{L}])""")
    private val futureWordRe = Regex("""(?<![\p{L}])(послезавтра|завтра|сегодня)(?![\p{L}])""")

    data class Match(val date: LocalDate, val range: IntRange)

    fun find(question: String, today: LocalDate): Match? {
        val text = fold(question)
        isoRe.find(text)?.let { m ->
            runCatching { LocalDate.parse(m.groupValues[1]) }.getOrNull()?.let { return Match(it, m.range) }
        }
        dotRe.find(text)?.let { m ->
            runCatching { LocalDate.parse(m.groupValues[1], numericDate) }.getOrNull()?.let { return Match(it, m.range) }
        }
        dayMonthRe.find(text)?.let { m ->
            val day = m.groupValues[1].toIntOrNull()
            val month = monthOf(m.groupValues[2])
            val explicitYear = m.groupValues[3].toIntOrNull()
            if (day != null && month in 1..12) {
                val year = when {
                    explicitYear != null -> explicitYear
                    month < today.monthValue -> today.year + 1
                    else -> today.year
                }
                runCatching { LocalDate.of(year, month, day) }.getOrNull()?.let { return Match(it, m.range) }
            }
        }
        relativeRe.find(text)?.let { m ->
            val n = count(m.groupValues[1])
            val unit = m.groupValues[2]
            if (n != null) {
                val d = when {
                    unit.startsWith("д") -> today.plusDays(n.toLong())
                    unit.startsWith("н") -> today.plusWeeks(n.toLong())
                    unit.startsWith("м") -> today.plusMonths(n.toLong())
                    else -> today.plusYears(n.toLong())
                }
                return Match(d, m.range)
            }
        }
        endMonthRe.find(text)?.let { m ->
            return Match(YearMonth.from(today).atEndOfMonth(), m.range)
        }
        pastWordRe.find(text)?.let { m ->
            val d = if (m.groupValues[1] == "позавчера") today.minusDays(2) else today.minusDays(1)
            return Match(d, m.range)
        }
        futureWordRe.find(text)?.let { m ->
            val d = when (m.groupValues[1]) {
                "послезавтра" -> today.plusDays(2)
                "завтра" -> today.plusDays(1)
                else -> today
            }
            return Match(d, m.range)
        }
        return null
    }

    private fun monthOf(stem: String): Int = MONTH_STEMS.indexOfFirst { stem.startsWith(it) } + 1

    private fun count(word: String): Int? = word.toIntOrNull() ?: when {
        word.isEmpty() || word.startsWith("од") -> 1
        word.startsWith("дв") || word.startsWith("пар") -> 2
        word.startsWith("тр") -> 3
        word.startsWith("четыр") -> 4
        word.startsWith("пят") -> 5
        word.startsWith("шест") -> 6
        else -> null
    }
}

/** Распознавание команд переноса срока покупки без ИИ и поверх ответа ИИ. */
internal object PurchaseGoalCommands {
    private val verbRe = Regex("""(?<![\p{L}])(перенес\S*|сдвин\S*|отлож\S*|поменя\S*|измен\S*|продл\S*)(?![\p{L}])""")
    private val objectRe = Regex("""(?<![\p{L}])(?:(?:срок\S*|дат\S*)\s+)?(?:покупк\S*|цел[ьиею]\S*|накоплен\S*)(?![\p{L}])""")
    private val otherRe = Regex("""(?<![\p{L}])(рассрочк\S*|кредит\S*|долг\S*|частями|долями|подписк\S*|платеж\S*|трат\S*|лимит\S*|план\S*|бюджет\S*)""")
    private val stripRe = Regex("""(?<![\p{L}])(перенес\S*|сдвин\S*|отлож\S*|поменя\S*|измен\S*|продл\S*|срок\S*|дат\S*|покупк\S*|цел[ьиею]\S*|накоплен\S*|пожалуйста|мне|на|до|к)(?![\p{L}])""")

    fun detect(text: String, q: AssistantQuery, today: LocalDate): AssistantQuery? {
        if (otherRe.containsMatchIn(text)) return null
        val byVerbAndObject = verbRe.containsMatchIn(text) && objectRe.containsMatchIn(text)
        if (!byVerbAndObject && q.intent != Intents.RESCHEDULE_PURCHASE) return null
        val matchedDate = AssistantFutureDates.find(text, today)
        val from = matchedDate?.date?.toString() ?: q.from
        val place = q.place?.trim()?.takeIf { it.isNotEmpty() } ?: extractTitle(text, matchedDate?.range)
        return q.copy(intent = Intents.RESCHEDULE_PURCHASE, place = place, from = from)
    }

    fun guess(text: String, today: LocalDate): AssistantQuery? {
        if (otherRe.containsMatchIn(text)) return null
        if (!verbRe.containsMatchIn(text) || !objectRe.containsMatchIn(text)) return null
        val matchedDate = AssistantFutureDates.find(text, today)
        return AssistantQuery(
            intent = Intents.RESCHEDULE_PURCHASE,
            place = extractTitle(text, matchedDate?.range),
            from = matchedDate?.date?.toString(),
        )
    }

    private fun extractTitle(text: String, dateRange: IntRange?): String? {
        val withoutDate = if (dateRange != null && dateRange.first >= 0 && dateRange.last < text.length) {
            text.removeRange(dateRange)
        } else {
            text
        }
        val words = withoutDate.replace(stripRe, " ")
            .replace(Regex("""[^\p{L}\d\s-]+"""), " ")
            .split(Regex("""\s+"""))
            .filter { it.isNotBlank() }
        return words.joinToString(" ").takeIf { it.isNotBlank() }
    }
}

/** Предложение переноса срока покупки с предрасчётом взноса по текущим данным. */
internal object AssistantPurchaseGoals {
    fun propose(q: AssistantQuery, ctx: AssistantContext): AssistantData {
        val active = ctx.purchaseGoals.filter { it.isActive }
        fun reply(text: String) = AssistantData(header(ctx) + text)
        if (active.isEmpty()) {
            return reply("Активных накоплений на покупки сейчас нет. Цель можно создать в разделе «Накопления на покупки».")
        }
        val queryTitle = (q.place ?: q.categories.firstOrNull())?.trim()?.takeIf { it.isNotEmpty() }
        val chosen = when {
            queryTitle != null -> {
                val wanted = fold(queryTitle)
                val exact = active.filter { fold(it.goal.title) == wanted }
                val matches = exact.ifEmpty {
                    active.filter { status ->
                        val title = fold(status.goal.title)
                        title.contains(wanted) || (wanted.length >= 3 && wanted.contains(title)) || stemsMatch(title, wanted)
                    }
                }
                when {
                    matches.isEmpty() -> return reply("Активной покупки «$queryTitle» не нашлось. Сейчас есть: ${active.joinToString(", ") { "«${it.goal.title}»" }}.")
                    matches.size > 1 -> return reply("Под «$queryTitle» подходит несколько целей: ${matches.joinToString(", ") { "«${it.goal.title}»" }}. Уточните название.")
                    else -> matches.single()
                }
            }
            active.size == 1 -> active.single()
            else -> return reply("Уточните, для какой покупки перенести срок. Сейчас активны: ${active.joinToString(", ") { "«${it.goal.title}»" }}.")
        }

        val newDue = parse(q.from)
            ?: return reply("Укажите новую дату для покупки «${chosen.goal.title}», например: «Перенеси покупку ${chosen.goal.title} на 25 декабря».")
        if (newDue.isBefore(ctx.today)) {
            return reply("Новую дату покупки «${chosen.goal.title}» нельзя выбрать в прошлом — укажите сегодняшнюю или будущую дату.")
        }
        if (newDue == chosen.due) {
            return reply("Для покупки «${chosen.goal.title}» уже установлена дата ${date(newDue)}.")
        }

        val proposal = proposalForGoal(chosen, newDue, ctx.today)
        val remaining = (chosen.goal.targetKopecks - chosen.savedKopecks).coerceAtLeast(0L)
        val newDays = (ChronoUnit.DAYS.between(ctx.today, newDue) + 1).coerceAtLeast(1)
        val facts = buildString {
            append(header(ctx))
            appendLine("Предлагается перенести срок покупки «${proposal.title}»:")
            appendLine("- Срок: ${date(chosen.due)} → ${date(newDue)} (дней до новой даты: $newDays)")
            appendLine("- Осталось накопить: ${formatRub(remaining)} (отложено ${formatRub(chosen.savedKopecks)} из ${formatRub(chosen.goal.targetKopecks)})")
            appendLine("- Ежедневный взнос: ${formatRub(proposal.currentDailyKopecks)}/день → ${formatRub(proposal.newDailyKopecks)}/день")
            appendLine("- Ожидаемый результат: ${proposal.expectedResult}")
            appendLine("Пока ничего не изменено: новый срок применится только после нажатия кнопки подтверждения.")
        }
        return AssistantData(
            facts = facts,
            headline = "${formatRub(proposal.newDailyKopecks)}/день",
            caption = "новый взнос · «${proposal.title}» до ${date(newDue)}",
            purchaseGoalReschedules = listOf(proposal),
        )
    }

    fun proposalForGoal(status: PurchaseGoalStatus, newDue: LocalDate, today: LocalDate): PurchaseGoalRescheduleProposal {
        val goal = status.goal
        val remaining = (goal.targetKopecks - status.savedKopecks).coerceAtLeast(0L)
        val oldDue = status.due
        val currentDaily = dailyPurchaseAmount(remaining, today, oldDue)
        val newDaily = dailyPurchaseAmount(remaining, today, newDue)
        val diff = newDaily - currentDaily
        val changeDesc = when {
            diff < 0 -> "снизится на ${formatRub(-diff)}/день"
            diff > 0 -> "вырастет на ${formatRub(diff)}/день"
            else -> "не изменится"
        }
        val summary = "Срок ${date(oldDue)} → ${date(newDue)} · отложено ${formatRub(status.savedKopecks)} из ${formatRub(goal.targetKopecks)}"
        val expected = "Дневной взнос: ${formatRub(currentDaily)} → ${formatRub(newDaily)} ($changeDesc)."
        return PurchaseGoalRescheduleProposal(
            goalId = goal.id,
            title = goal.title,
            targetKopecks = goal.targetKopecks,
            savedKopecks = status.savedKopecks,
            oldDueEpochDay = goal.dueEpochDay,
            newDueEpochDay = newDue.toEpochDay(),
            currentDailyKopecks = currentDaily,
            newDailyKopecks = newDaily,
            summary = summary,
            expectedResult = expected,
        )
    }

    private fun stemsMatch(title: String, wanted: String): Boolean {
        val words = stems(title)
        return stems(wanted).any { w -> w.length >= 4 && words.any { it.startsWith(w) || w.startsWith(it) } }
    }
}
