package ru.my.traty.capture

import ru.my.traty.ai.EntryType
import ru.my.traty.ai.OfflineIncomeParser
import ru.my.traty.ai.ParsedEntry
import ru.my.traty.ai.PurchasePayment
import ru.my.traty.ai.PurchaseTerms
import ru.my.traty.ai.PurchaseTermsParser
import ru.my.traty.ai.SpokenDateParser
import ru.my.traty.data.Expense
import ru.my.traty.data.debt.Debt
import java.time.LocalDate

/** Результат подготовки черновика без сохранения и без постановки в очередь. */
data class PreparedEntry(val draft: EntryDraft, val notice: String?)

internal sealed interface DraftPreparation {
    data class Ready(
        val draft: EntryDraft,
        val notice: String?,
        val needsConfirm: Boolean,
        val matchedRuleIds: List<Long>,
    ) : DraftPreparation

    data class Queued(val pendingId: Long) : DraftPreparation
}

internal object QuickEntryDrafting {
    fun describe(entries: List<ParsedEntry>): String = entries.joinToString(" | ") { e ->
        val goods = e.items.orEmpty().joinToString(", ") { "${it.name}=${it.price ?: "?"}" }
        "${e.amount} ₽ ${e.category}›${e.subcategory ?: ""} место=${e.place ?: "-"} заметка=«${e.note ?: ""}»" +
            (if (goods.isNotEmpty()) " товары=[$goods]" else "")
    }

    /** ИИ не заметил «в рассрочку» или «аванс за…» в фразе с одной тратой — условия берутся правилом. */
    fun withPurchaseTerms(entries: List<ParsedEntry>, text: String): List<ParsedEntry> {
        val single = entries.singleOrNull() ?: return entries
        if (single.entryType != EntryType.EXPENSE || single.part != null) return entries
        return listOf(single.copy(part = PurchaseTermsParser.find(text)))
    }

    /** Если команда явно просила записать доход, а простой разбор не узнал ключевое слово дохода. */
    fun ensureIncomeWhenForced(
        parsed: List<ParsedEntry>,
        text: String,
        spokenDay: LocalDate,
        forcedType: EntryType?,
    ): List<ParsedEntry> {
        if (forcedType != EntryType.INCOME) return parsed
        if (parsed.any { it.entryType == EntryType.INCOME } || PurchasePayment.isPurchasePayment(text)) return parsed
        val day = SpokenDateParser.find(text, spokenDay)?.date?.toString()
        val incomes = OfflineIncomeParser.parse(text).map {
            ParsedEntry(type = "income", amount = it.amount, source = it.source, note = it.note, date = it.date ?: day)
        }
        return incomes.ifEmpty { parsed }
    }

    /** Вопрос про покупку частями для сохранённой траты ([expense] с id == 0 — сегодня ничего не платили). */
    fun purchaseOffer(row: EntryRow, expense: Expense, day: LocalDate, open: List<Debt>): PurchaseOffer? {
        val paid = expense.id != 0L
        val decision = PurchaseOffers.decide(row.purchase, expense.note, expense.place, open, hasPayment = paid)
        if (decision == PurchaseDecision.None) return null
        return PurchaseOffer(
            expenseId = expense.id.takeIf { paid },
            amountKopecks = if (paid) expense.amountKopecks else 0,
            title = (decision as? PurchaseDecision.Attach)?.debt?.title
                ?: PurchaseOffers.titleOf(expense.note, row.subcategory, expense.place),
            place = expense.place,
            categoryId = expense.categoryId,
            subcategoryId = expense.subcategoryId,
            day = day,
            terms = row.purchase ?: PurchaseTerms(kind = PurchaseTerms.TOPUP),
            match = (decision as? PurchaseDecision.Attach)?.debt,
        )
    }
}
