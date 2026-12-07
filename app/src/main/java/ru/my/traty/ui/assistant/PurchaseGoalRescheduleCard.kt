package ru.my.traty.ui.assistant

import androidx.compose.runtime.Composable
import ru.my.traty.assistant.PurchaseGoalRescheduleProposal

/** Предложение переноса срока покупки в общем формате подтверждения. */
@Composable
internal fun PurchaseGoalReschedules(
    m: ChatMessage,
    onApply: (List<PurchaseGoalRescheduleProposal>) -> Unit,
    onOpenPurchases: () -> Unit,
) {
    val proposals = m.purchaseGoalReschedules
    val rows = proposals.map { p ->
        ChangeRow(
            title = p.title,
            summary = p.summary,
            expectedResult = p.expectedResult,
            amountKopecks = p.newDailyKopecks,
        )
    }
    ChangeChecklist(
        key = m.id,
        rows = rows,
        applied = m.purchaseRescheduleApplied,
        texts = ChangeTexts(
            apply = "Перенести срок",
            done = "Срок перенесён",
            open = "Открыть покупки",
        ),
        onApply = { picked -> onApply(picked.map { proposals[it] }) },
        onOpen = onOpenPurchases,
    )
}
