package ru.my.traty.ui.assistant

import androidx.compose.runtime.Composable
import ru.my.traty.assistant.WeeklyTaskProposal
import ru.my.traty.ui.formatDateSpan
import ru.my.traty.ui.formatRub
import java.time.LocalDate

/** Предложенная недельная задача: объект, параметры и ожидаемый результат с кнопкой подтверждения. */
@Composable
internal fun WeeklyTaskProposals(
    m: ChatMessage,
    onApply: (List<WeeklyTaskProposal>) -> Unit,
    onOpenWeekly: () -> Unit,
) {
    val rows = m.weeklyTaskProposals.map { p ->
        val start = LocalDate.ofEpochDay(p.weekStartEpochDay)
        val span = formatDateSpan(start, start.plusDays(6))
        ChangeRow(
            title = "${p.categoryEmoji} ${p.categoryName} · $span".trim(),
            summary = "${p.basis}\n${p.expectedResult}",
            amountKopecks = p.targetKopecks,
        )
    }
    val base = m.weeklyTaskProposals.firstOrNull()?.usualKopecks ?: 0L
    val texts = ChangeTexts(
        apply = "Создать задачу",
        done = "Создано задач",
        open = "Открыть задания",
        afterNote = if (base > 0L) "Итог недели сравним с сохранённой базой ${formatRub(base)}." else null,
    )
    ChangeChecklist(
        key = m.id,
        rows = rows,
        applied = m.weeklyTaskApplied,
        texts = texts,
        onApply = { indices -> onApply(indices.map { m.weeklyTaskProposals[it] }) },
        onOpen = onOpenWeekly,
    )
}
