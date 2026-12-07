package ru.my.traty.assistant

import ru.my.traty.data.Recurring
import ru.my.traty.data.RecurringState
import ru.my.traty.data.recurring.nextDate
import ru.my.traty.data.recurring.period
import ru.my.traty.data.recurring.yearlyKopecks
import ru.my.traty.ui.formatRub
import java.time.LocalDate
import java.util.Locale
import kotlin.math.roundToLong

internal object AssistantSubscriptions {
    private val RU: Locale = Locale.forLanguageTag("ru")

    fun action(intent: String): SubAction? = when (intent) {
        Intents.CANCEL_SUB -> SubAction.CANCEL
        Intents.PAUSE_SUB -> SubAction.PAUSE
        Intents.RESUME_SUB -> SubAction.RESUME
        Intents.EDIT_SUB -> SubAction.EDIT
        else -> null
    }

    /**
     * Отмена, пауза, возобновление и правка подписки. Подписка ищется по названию (из place или categories).
     * Если подходит больше одной — ничего не предлагаем и просим уточнить: отменять «на всякий случай» нельзя.
     */
    fun propose(q: AssistantQuery, ctx: AssistantContext, action: SubAction): AssistantData {
        val visible = ctx.recurring.filter { it.state != RecurringState.DISMISSED }
        val pool = when (action) {
            SubAction.CANCEL, SubAction.EDIT -> visible
            SubAction.PAUSE -> visible.filter { it.state == RecurringState.ACTIVE }
            SubAction.RESUME -> visible.filter { it.state == RecurringState.PAUSED }
        }
        val name = (q.place ?: q.categories.firstOrNull())?.trim()?.lowercase(RU)?.takeIf { it.isNotEmpty() }
        val list = pool.joinToString(", ") { it.title }
        val verb = when (action) {
            SubAction.CANCEL -> "отменить"
            SubAction.PAUSE -> "поставить на паузу"
            SubAction.RESUME -> "возобновить"
            SubAction.EDIT -> "изменить"
        }
        fun reply(text: String) = AssistantData(header(ctx) + text)
        if (pool.isEmpty()) {
            return reply(
                if (visible.isEmpty()) "Подписок и регулярных платежей в приложении нет."
                else "Подписок, которые можно $verb, нет.",
            )
        }
        if (name == null) return reply("Не понял, какую подписку $verb. Сейчас есть: $list. Попроси назвать подписку.")
        val matches = pool.filter { r -> subMatches(r, name) }
        val exact = matches.filter { it.title.lowercase(RU) == name }
        val chosen = when {
            exact.size == 1 -> exact.first()
            matches.size == 1 -> matches.first()
            matches.isEmpty() -> return reply("Подписки «$name» среди возможных нет. Есть: $list.")
            else -> return reply("Под «$name» подходит несколько подписок: ${matches.joinToString(", ") { it.title }}. Ничего не предлагаю, пока пользователь не уточнит, какую именно.")
        }
        return buildProposal(chosen, q, ctx, action)
    }

    fun buildProposal(chosen: Recurring, q: AssistantQuery, ctx: AssistantContext, action: SubAction): AssistantData {
        val amountText = (if (chosen.amountVaries) "около " else "") + formatRub(chosen.amountKopecks)
        val line = "«${chosen.title}», $amountText, ${chosen.period().label()}, следующее списание ${date(chosen.nextDate())}"
        val change: SubscriptionChange
        val facts = buildString {
            append(header(ctx))
            when (action) {
                SubAction.CANCEL -> {
                    appendLine("Предлагается отменить подписку $line.")
                    appendLine("Что сделает приложение: уберёт платёж из «Подписок», перестанет напоминать о списании и учитывать его в итогах. Экономия за год: ${formatRub(chosen.yearlyKopecks)}.")
                    appendLine("Важно: приложение не отключает подписку в самом сервисе. Отписаться там нужно самому, иначе деньги продолжат списываться.")
                    change = SubscriptionChange(
                        id = chosen.id,
                        title = chosen.title,
                        action = action,
                        amountKopecks = chosen.amountKopecks,
                        summary = "убрать из подписок · экономия ${formatRub(chosen.yearlyKopecks)} в год",
                        expectedResult = "Исчезнет из «Подписок», отключит напоминания и сэкономит ${formatRub(chosen.yearlyKopecks)} в год.",
                    )
                }
                SubAction.PAUSE -> {
                    appendLine("Предлагается поставить на паузу подписку $line.")
                    appendLine("На паузе приложение не напоминает о списании и не учитывает платёж в итогах; вернуть можно в любой момент.")
                    appendLine("Сам сервис приложение не останавливает.")
                    change = SubscriptionChange(
                        id = chosen.id,
                        title = chosen.title,
                        action = action,
                        amountKopecks = chosen.amountKopecks,
                        summary = "пауза: $amountText, следующее списание ${date(chosen.nextDate())}",
                        expectedResult = "Приостановит напоминания и учёт в итогах, пока не возобновите.",
                    )
                }
                SubAction.RESUME -> {
                    appendLine("Предлагается снова включить подписку $line.")
                    change = SubscriptionChange(
                        id = chosen.id,
                        title = chosen.title,
                        action = action,
                        amountKopecks = chosen.amountKopecks,
                        summary = "возобновить: $amountText, следующее списание ${date(chosen.nextDate())}",
                        expectedResult = "Вернёт платёж в активный учёт и напоминания.",
                    )
                }
                SubAction.EDIT -> {
                    val newAmount = ((q.amount ?: 0.0) * 100).roundToLong().takeIf { it > 0 }
                    val newDay = runCatching { q.from?.let(LocalDate::parse) }.getOrNull()?.takeIf { !it.isBefore(ctx.today) }
                    if (newAmount == null && newDay == null) {
                        appendLine("Подписка $line найдена, но не понятно, что в ней менять. Приложение умеет менять сумму и дату следующего списания. Попроси уточнить.")
                        return AssistantData(toString())
                    }
                    val parts = listOfNotNull(
                        newAmount?.let { "сумма ${formatRub(chosen.amountKopecks)} → ${formatRub(it)}" },
                        newDay?.let { "следующее списание ${date(chosen.nextDate())} → ${date(it)}" },
                    )
                    appendLine("Предлагается изменить подписку «${chosen.title}»: ${parts.joinToString("; ")}.")
                    change = SubscriptionChange(
                        id = chosen.id,
                        title = chosen.title,
                        action = action,
                        amountKopecks = chosen.amountKopecks,
                        newAmountKopecks = newAmount,
                        newNextDay = newDay,
                        oldNextDay = chosen.nextDate(),
                        summary = parts.joinToString("; "),
                        expectedResult = "Обновит параметры подписки для будущих списаний и итогов.",
                    )
                }
            }
            appendLine("Пока ничего не изменено: пользователь подтверждает кнопкой под ответом.")
        }
        val headline = when (action) {
            SubAction.CANCEL -> formatRub(chosen.yearlyKopecks) to "экономия в год"
            SubAction.EDIT -> change.newAmountKopecks?.let { formatRub(it) to "новая сумма «${chosen.title}»" }
            else -> null
        }
        return AssistantData(facts, headline?.first, headline?.second, subscriptionChanges = listOf(change))
    }

    private fun subMatches(r: Recurring, name: String): Boolean {
        val title = r.title.lowercase(RU)
        val place = r.place?.lowercase(RU).orEmpty()
        return title.contains(name) || (name.length >= 3 && name.contains(title)) ||
            (place.isNotEmpty() && (place.contains(name) || (name.length >= 3 && name.contains(place))))
    }
}
