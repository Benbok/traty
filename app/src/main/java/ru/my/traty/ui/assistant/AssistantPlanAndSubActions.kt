package ru.my.traty.ui.assistant

import ru.my.traty.AppContainer
import ru.my.traty.assistant.AssistantContext
import ru.my.traty.assistant.AssistantQuery
import ru.my.traty.assistant.AssistantSubscriptions
import ru.my.traty.assistant.PlanProposal
import ru.my.traty.assistant.SubAction
import ru.my.traty.assistant.SubscriptionChange
import ru.my.traty.data.CategoryWithSubs
import ru.my.traty.data.RecurringState
import ru.my.traty.data.budget.BudgetPlans
import ru.my.traty.data.budget.BudgetRepository
import ru.my.traty.data.budget.PlanKey
import ru.my.traty.data.recurring.RecurringRepository
import ru.my.traty.data.recurring.nextDate
import ru.my.traty.data.selectable
import ru.my.traty.ui.formatRub
import java.time.LocalDate
import java.time.ZoneId

internal sealed interface PlanApplyOutcome {
    data class Applied(val count: Int) : PlanApplyOutcome
    data class Refreshed(val proposals: List<PlanProposal>, val headline: String?, val message: String) : PlanApplyOutcome
    data class Unavailable(val message: String) : PlanApplyOutcome
}

internal sealed interface SubscriptionApplyOutcome {
    data class Applied(val count: Int) : SubscriptionApplyOutcome
    data class Refreshed(val changes: List<SubscriptionChange>, val headline: String?, val message: String) : SubscriptionApplyOutcome
    data class Unavailable(val message: String) : SubscriptionApplyOutcome
}

internal suspend fun confirmPlans(
    c: AppContainer,
    month: Int,
    selected: List<PlanProposal>,
): PlanApplyOutcome {
    val allBudgets = c.db.budgets().getAll()
    val categories = c.db.categories().getActiveWithSubs().selectable()
    val byId = categories.associateBy { it.category.id }
    val effective = BudgetPlans.effective(allBudgets, month).associateBy { PlanKey(it.categoryId, it.subcategoryId) }

    val refreshed = ArrayList<PlanProposal>()
    var stale = false
    for (p in selected) {
        val cat = byId[p.categoryId]
            ?: return PlanApplyOutcome.Unavailable("Категория «${p.title}» больше не активна.")
        val existingSubId = p.subcategoryId ?: p.newSubcategory?.let { subName ->
            cat.subs.firstOrNull { it.name.equals(subName, ignoreCase = true) }?.id
        }
        val existing = if (p.newSubcategory != null && existingSubId == null) null else effective[PlanKey(p.categoryId, existingSubId)]

        if (p.remove) {
            if (existing == null) {
                if (selected.size == 1) return PlanApplyOutcome.Unavailable("План «${p.title}» уже убран на этот период.")
                stale = true
                continue
            }
            if (existing.amountKopecks != p.currentKopecks) {
                stale = true
                refreshed += p.copy(currentKopecks = existing.amountKopecks)
            } else {
                refreshed += p
            }
        } else {
            if (existing?.amountKopecks == p.amountKopecks && p.newSubcategory == null) {
                if (selected.size == 1) return PlanApplyOutcome.Unavailable("План «${p.title}» уже установлен на ${formatRub(p.amountKopecks)}.")
                stale = true
                continue
            }
            val freshSubCreated = p.newSubcategory != null && existingSubId != null
            if (existing?.amountKopecks != p.currentKopecks || freshSubCreated) {
                stale = true
                refreshed += p.copy(
                    subcategoryId = existingSubId ?: p.subcategoryId,
                    newSubcategory = if (freshSubCreated) null else p.newSubcategory,
                    currentKopecks = existing?.amountKopecks,
                )
            } else {
                refreshed += p
            }
        }
    }

    if (refreshed.isEmpty()) {
        return PlanApplyOutcome.Unavailable("Выбранные строки плана уже приведены в нужное состояние.")
    }
    if (stale) {
        val headline = if (refreshed.firstOrNull()?.remove == true) null else formatRub(refreshed.sumOf { it.amountKopecks })
        return PlanApplyOutcome.Refreshed(
            proposals = refreshed,
            headline = headline,
            message = "План трат изменился, пока был открыт диалог. Проверьте обновлённый вариант и подтвердите его.",
        )
    }

    val budgets = BudgetRepository(c.db)
    selected.forEach { p ->
        if (p.remove) {
            budgets.removeFrom(PlanKey(p.categoryId, p.subcategoryId), month)
        } else {
            val subId = p.newSubcategory?.let { name -> resolveOrCreateSubcategory(c, categories, p.categoryId, name) } ?: p.subcategoryId
            budgets.set(PlanKey(p.categoryId, subId), month, p.amountKopecks, repeats = true)
        }
    }
    return PlanApplyOutcome.Applied(selected.size)
}

internal suspend fun confirmSubscriptions(
    c: AppContainer,
    selected: List<SubscriptionChange>,
    today: LocalDate,
    startDay: Int,
    zone: ZoneId,
): SubscriptionApplyOutcome {
    val refreshed = ArrayList<SubscriptionChange>()
    var stale = false
    val ctx = AssistantContext(emptyList(), emptyList(), emptyList(), today, startDay, zone)

    for (ch in selected) {
        val item = c.db.recurring().getById(ch.id)
        if (item == null || item.state == RecurringState.DISMISSED) {
            return SubscriptionApplyOutcome.Unavailable("Подписка «${ch.title}» больше не найдена.")
        }
        if (ch.action == SubAction.PAUSE && item.state == RecurringState.PAUSED) {
            return SubscriptionApplyOutcome.Unavailable("Подписка «${ch.title}» уже поставлена на паузу.")
        }
        if (ch.action == SubAction.RESUME && item.state == RecurringState.ACTIVE) {
            return SubscriptionApplyOutcome.Unavailable("Подписка «${ch.title}» уже активна.")
        }
        val dateChanged = ch.oldNextDay != null && item.nextDate() != ch.oldNextDay
        if (item.amountKopecks != ch.amountKopecks || dateChanged) {
            stale = true
            val query = AssistantQuery(
                amount = ch.newAmountKopecks?.let { it / 100.0 },
                from = ch.newNextDay?.toString(),
            )
            val freshData = AssistantSubscriptions.buildProposal(item, query, ctx, ch.action)
            freshData.subscriptionChanges.firstOrNull()?.let { refreshed += it }
        } else {
            refreshed += ch
        }
    }

    if (stale && refreshed.isNotEmpty()) {
        val first = refreshed.first()
        val headline = when (first.action) {
            SubAction.EDIT -> first.newAmountKopecks?.let(::formatRub)
            else -> null
        }
        return SubscriptionApplyOutcome.Refreshed(
            changes = refreshed,
            headline = headline,
            message = "Параметры подписки изменились, обновил данные. Подтвердите актуальный вариант ниже.",
        )
    }

    val subscriptions = RecurringRepository(c.db)
    var done = 0
    selected.forEach { ch ->
        val item = c.db.recurring().getById(ch.id) ?: return@forEach
        when (ch.action) {
            SubAction.CANCEL -> subscriptions.remove(item)
            SubAction.PAUSE -> subscriptions.setPaused(item, true)
            SubAction.RESUME -> subscriptions.setPaused(item, false)
            SubAction.EDIT -> subscriptions.save(
                item.copy(
                    amountKopecks = ch.newAmountKopecks ?: item.amountKopecks,
                    nextEpochDay = ch.newNextDay?.toEpochDay() ?: item.nextEpochDay,
                ),
            )
        }
        done++
    }
    return SubscriptionApplyOutcome.Applied(done)
}

private suspend fun resolveOrCreateSubcategory(
    c: AppContainer,
    categories: List<CategoryWithSubs>,
    categoryId: Long,
    name: String,
): Long {
    categories.firstOrNull { it.category.id == categoryId }
        ?.subs?.firstOrNull { it.name.equals(name, ignoreCase = true) }?.let { return it.id }
    return c.categories.addSubcategory(categoryId, name)
}
