package ru.my.traty.ui.assistant

import ru.my.traty.AppContainer
import ru.my.traty.ai.EntryType
import ru.my.traty.assistant.EntryCommands
import ru.my.traty.assistant.EntryTypeHint
import ru.my.traty.capture.EntryOrigin
import ru.my.traty.capture.EntryRow
import ru.my.traty.capture.createdText
import ru.my.traty.ui.formatRub

internal data class AssistantEntryPrep(
    val text: String,
    val headline: String? = null,
    val caption: String? = null,
    val proposal: EntryProposal? = null,
)

internal sealed interface EntryApplyOutcome {
    data class Applied(
        val count: Int,
        val expenseIds: List<Long>,
        val note: String?,
    ) : EntryApplyOutcome

    data class Refreshed(val proposal: EntryProposal, val message: String) : EntryApplyOutcome
}

internal fun ChatMessage.withEntryOutcome(outcome: EntryApplyOutcome): ChatMessage = when (outcome) {
    is EntryApplyOutcome.Applied -> copy(
        entriesApplied = outcome.count,
        entryAppliedNote = outcome.note,
        expenseIds = outcome.expenseIds,
    )
    is EntryApplyOutcome.Refreshed -> copy(text = outcome.message, entryProposal = outcome.proposal)
}

internal suspend fun prepareAssistantEntry(c: AppContainer, question: String): AssistantEntryPrep {
    val extracted = EntryCommands.extractPhrase(question)
    val forcedType = when (extracted.forcedType) {
        EntryTypeHint.EXPENSE -> EntryType.EXPENSE
        EntryTypeHint.INCOME -> EntryType.INCOME
        null -> null
    }
    val prepared = c.quickEntry.prepareForConfirm(
        text = extracted.phrase,
        origin = EntryOrigin.TEXT,
        forcedType = forcedType,
    )
    val valid = prepared.draft.rows.filter { it.kopecks() != null }
    if (valid.isEmpty()) {
        return AssistantEntryPrep(
            text = "Не понял сумму операции. Напишите, например: «Запиши трату кофе 250» или «Добавь доход зарплата 80000».",
        )
    }

    val total = valid.sumOf { it.kopecks() ?: 0L }
    val allIncome = valid.all { it.type == EntryType.INCOME }
    val allExpense = valid.all { it.type == EntryType.EXPENSE }
    val caption = when {
        valid.size > 1 -> "операций к записи: ${valid.size}"
        allIncome -> "черновик дохода"
        allExpense -> "черновик траты"
        else -> "операция к записи"
    }
    val summaryLine = valid.joinToString("; ") { row ->
        val amount = formatRub(row.kopecks() ?: 0L)
        if (row.type == EntryType.INCOME) "доход «${row.source}» на $amount"
        else "трата «${row.category}» на $amount"
    }
    val text = buildString {
        prepared.notice?.takeIf { it.isNotBlank() }?.let { appendLine(it) }
        append("Подготовил запись через обычную форму учёта: $summaryLine. Нажмите «Записать» ниже для подтверждения.")
    }
    val cleanDraft = prepared.draft.copy(rows = valid)
    return AssistantEntryPrep(
        text = text,
        headline = formatRub(total),
        caption = caption,
        proposal = EntryProposal(draft = cleanDraft, rows = valid, notice = prepared.notice),
    )
}

internal suspend fun confirmAssistantEntries(
    c: AppContainer,
    proposal: EntryProposal,
    selectedRows: List<EntryRow>,
): EntryApplyOutcome {
    val candidateDraft = proposal.draft.copy(rows = selectedRows)
    val refreshed = c.quickEntry.refreshDuplicates(candidateDraft)
    val newDuplicateFound = selectedRows.indices.any { idx ->
        selectedRows[idx].duplicate == null && refreshed.rows.getOrNull(idx)?.duplicate != null
    }
    if (newDuplicateFound) {
        return EntryApplyOutcome.Refreshed(
            proposal = proposal.copy(draft = refreshed, rows = refreshed.rows),
            message = "Перед сохранением нашлась похожая недавняя запись. Проверьте и подтвердите, если это новая операция.",
        )
    }

    val result = c.quickEntry.save(refreshed)
    val note = listOfNotNull(result.createdText(), result.limitHint)
        .filter { it.isNotBlank() }
        .joinToString(". ")
        .ifBlank { null }
    return EntryApplyOutcome.Applied(
        count = result.saved.count,
        expenseIds = result.saved.expenseIds,
        note = note,
    )
}
