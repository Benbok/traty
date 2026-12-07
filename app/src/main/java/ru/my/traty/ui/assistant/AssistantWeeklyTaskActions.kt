package ru.my.traty.ui.assistant

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.my.traty.AppContainer
import ru.my.traty.assistant.AssistantWeeklyTasks
import ru.my.traty.assistant.WeeklyTaskProposal
import ru.my.traty.data.selectable
import ru.my.traty.ui.formatRub
import java.time.LocalDate
import java.time.ZoneId

internal sealed interface WeeklyApplyOutcome {
    data class Applied(val count: Int, val createdNew: Boolean) : WeeklyApplyOutcome
    data class Refreshed(val proposals: List<WeeklyTaskProposal>, val headline: String, val message: String) : WeeklyApplyOutcome
    data class Unavailable(val message: String) : WeeklyApplyOutcome
}

internal suspend fun confirmWeeklyTasks(
    c: AppContainer,
    selected: List<WeeklyTaskProposal>,
    zone: ZoneId,
): WeeklyApplyOutcome {
    val s = c.settings.current()
    val today = LocalDate.now(zone)
    val categories = c.db.categories().getActiveWithSubs().selectable()
    val ctx = withContext(Dispatchers.Default) {
        loadAssistantContext(c, categories, today, s.periodStartDay, zone)
    }

    val refreshed = ArrayList<WeeklyTaskProposal>()
    var stale = false
    for (p in selected) {
        val existing = ctx.weeklyTasks.firstOrNull {
            it.active && it.weekStart == p.weekStartEpochDay &&
                it.type == p.type.name && it.categoryId == p.categoryId
        }
        if (existing != null) continue
        if (p.userSpecifiedTarget) continue

        val fresh = AssistantWeeklyTasks.proposalForCategory(p.categoryId, ctx)
            ?: return WeeklyApplyOutcome.Unavailable("История трат изменилась, поэтому задачу для «${p.categoryName}» сейчас нельзя предложить по прошлым неделям.")
        if (fresh.targetKopecks != p.targetKopecks || fresh.usualKopecks != p.usualKopecks) {
            stale = true
        }
        refreshed += fresh
    }

    if (stale) {
        val first = refreshed.first()
        return WeeklyApplyOutcome.Refreshed(
            proposals = refreshed,
            headline = formatRub(first.targetKopecks),
            message = "Записи в истории изменились, обновил параметры задачи. Подтвердите актуальный вариант ниже.",
        )
    }

    var saved = 0
    var createdNew = false
    for (p in selected) {
        val result = c.weeklyTasks.createOrGetAssistantTask(p.toWeeklyTask())
        if (result.created) createdNew = true
        saved++
    }
    return WeeklyApplyOutcome.Applied(saved, createdNew)
}
