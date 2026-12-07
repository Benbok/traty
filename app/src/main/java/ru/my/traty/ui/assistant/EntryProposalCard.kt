package ru.my.traty.ui.assistant

import androidx.compose.runtime.Composable
import ru.my.traty.ai.EntryType
import ru.my.traty.capture.EntryRow
import ru.my.traty.ui.formatDate
import java.time.LocalDate

/** Предложенные записи трат или доходов через QuickEntry в едином формате подтверждения. */
@Composable
internal fun EntryProposals(
    m: ChatMessage,
    onApply: (List<EntryRow>) -> Unit,
    onOpenHome: () -> Unit,
) {
    val proposal = m.entryProposal ?: return
    val rows = proposal.rows.map { row ->
        val isIncome = row.type == EntryType.INCOME
        val title = if (isIncome) {
            "Доход · ${row.source}"
        } else {
            val sub = row.subcategory.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
            "Трата · ${row.category}$sub"
        }
        val formattedDate = runCatching { LocalDate.parse(row.dateText.trim()) }.getOrNull()?.let(::formatDate)
            ?: row.dateText
        val params = listOfNotNull(
            row.place.takeIf { it.isNotBlank() },
            row.note.takeIf { it.isNotBlank() },
            formattedDate.takeIf { it.isNotBlank() },
            row.duplicate?.let { "Похоже на запись: ${it.label}" },
        ).joinToString(" · ")
        val expected = if (isIncome) {
            "Добавится в «Доходы» через обычную форму учёта."
        } else {
            val newCat = row.suggestedCategory?.let { " и создаст категорию «${it.name}»" }.orEmpty()
            "Сохранится в «Траты»$newCat с проверкой правил и лимитов."
        }
        ChangeRow(
            title = title,
            summary = params,
            expectedResult = expected,
            amountKopecks = row.kopecks(),
        )
    }
    ChangeChecklist(
        key = m.id,
        rows = rows,
        applied = m.entriesApplied,
        applying = m.entriesApplying,
        texts = ChangeTexts(
            apply = "Записать",
            done = "Записано",
            open = "На главную",
            afterNote = m.entryAppliedNote,
        ),
        onApply = { picked -> onApply(picked.map { proposal.rows[it] }) },
        onOpen = onOpenHome,
    )
}
