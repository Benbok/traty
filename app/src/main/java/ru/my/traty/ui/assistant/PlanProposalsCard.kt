package ru.my.traty.ui.assistant

import androidx.compose.runtime.Composable
import ru.my.traty.assistant.PlanProposal
import ru.my.traty.ui.formatRub

/** Предложенные строки плана: объект, параметры и ожидаемый результат в едином формате подтверждения. */
@Composable
internal fun PlanProposals(m: ChatMessage, onApply: (List<PlanProposal>) -> Unit, onOpenBudget: () -> Unit) {
    val proposals = m.planProposals
    val removing = proposals.firstOrNull()?.remove == true
    val rows = proposals.map { p ->
        val params = if (p.remove) {
            "Убрать с текущего периода · сейчас ${formatRub(p.currentKopecks ?: 0)}"
        } else {
            listOf(p.basis, p.currentKopecks?.let { "сейчас ${formatRub(it)}" } ?: "плана нет")
                .filter { it.isNotEmpty() }
                .joinToString(" · ")
        }
        val expected = when {
            p.remove -> "План перестанет действовать с этого месяца, прошлые периоды сохранятся."
            p.newSubcategory != null -> "Создаст подкатегорию «${p.newSubcategory}» и задаст повторяющийся лимит ${formatRub(p.amountKopecks)}."
            else -> "Установит повторяющийся лимит ${formatRub(p.amountKopecks)} в плане трат."
        }
        ChangeRow(
            title = "${p.emoji} ${p.title}".trim(),
            summary = params,
            expectedResult = expected,
            amountKopecks = if (p.remove) p.currentKopecks ?: 0L else p.amountKopecks,
            strikeAmount = p.remove,
        )
    }
    ChangeChecklist(
        key = m.id,
        rows = rows,
        applied = m.planApplied,
        texts = ChangeTexts(
            apply = if (removing) "Убрать из плана" else "Добавить в план",
            done = if (removing) "Убрано из плана трат" else "Добавлено в план трат",
            open = "Открыть план",
        ),
        onApply = { picked -> onApply(picked.map { proposals[it] }) },
        onOpen = onOpenBudget,
    )
}
