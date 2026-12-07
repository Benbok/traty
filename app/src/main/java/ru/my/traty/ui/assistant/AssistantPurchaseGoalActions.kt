package ru.my.traty.ui.assistant

import ru.my.traty.AppContainer
import ru.my.traty.assistant.AssistantPurchaseGoals
import ru.my.traty.assistant.PurchaseGoalRescheduleProposal
import ru.my.traty.ui.formatRub
import java.time.LocalDate
import java.time.ZoneId

internal sealed interface PurchaseRescheduleOutcome {
    data class Applied(val count: Int, val changed: Boolean) : PurchaseRescheduleOutcome
    data class Refreshed(
        val proposals: List<PurchaseGoalRescheduleProposal>,
        val headline: String,
        val message: String,
    ) : PurchaseRescheduleOutcome

    data class Unavailable(val message: String) : PurchaseRescheduleOutcome
}

internal suspend fun confirmPurchaseGoalReschedules(
    c: AppContainer,
    selected: List<PurchaseGoalRescheduleProposal>,
    zone: ZoneId,
): PurchaseRescheduleOutcome {
    val today = LocalDate.now(zone)
    val active = c.purchaseGoals.listActive()

    val refreshed = ArrayList<PurchaseGoalRescheduleProposal>()
    var stale = false
    for (p in selected) {
        val newDue = LocalDate.ofEpochDay(p.newDueEpochDay)
        if (newDue.isBefore(today)) {
            return PurchaseRescheduleOutcome.Unavailable("Выбранная дата покупки «${p.title}» уже в прошлом. Укажите сегодняшнюю или будущую дату.")
        }
        val status = active.firstOrNull { it.goal.id == p.goalId }
            ?: return PurchaseRescheduleOutcome.Unavailable("Покупка «${p.title}» больше не активна.")
        if (status.goal.dueEpochDay == p.newDueEpochDay) {
            continue
        }
        if (status.goal.dueEpochDay != p.oldDueEpochDay ||
            status.savedKopecks != p.savedKopecks ||
            status.goal.targetKopecks != p.targetKopecks
        ) {
            stale = true
            refreshed += AssistantPurchaseGoals.proposalForGoal(status, newDue, today)
        } else {
            refreshed += p
        }
    }

    if (stale) {
        val first = refreshed.first()
        return PurchaseRescheduleOutcome.Refreshed(
            proposals = refreshed,
            headline = "${formatRub(first.newDailyKopecks)}/день",
            message = "Данные по покупке изменились, пересчитал дневной взнос. Подтвердите актуальный вариант ниже.",
        )
    }

    var changed = false
    selected.forEach { p ->
        val status = active.firstOrNull { it.goal.id == p.goalId } ?: return@forEach
        if (status.goal.dueEpochDay != p.newDueEpochDay) {
            c.purchaseGoals.reschedule(p.goalId, LocalDate.ofEpochDay(p.newDueEpochDay))
            changed = true
        }
    }
    if (changed) c.quickEntry.notifyChanged()
    return PurchaseRescheduleOutcome.Applied(selected.size, changed)
}
