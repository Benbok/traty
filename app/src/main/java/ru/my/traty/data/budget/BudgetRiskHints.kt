package ru.my.traty.data.budget

import ru.my.traty.data.insights.HintDeduplication
import ru.my.traty.data.insights.HintKey
import ru.my.traty.data.period.BillingPeriod
import ru.my.traty.data.weekly.TaskSpend
import ru.my.traty.data.weekly.WeeklyTask
import ru.my.traty.data.weekly.WeeklyTaskType
import ru.my.traty.data.weekly.Weeks
import ru.my.traty.ui.formatRub
import java.time.LocalDate

/**
 * Определяет, создала ли операция траты впервые риск выйти за установленный лимит
 * (месячный план категории/подкатегории, общий лимит или активную недельную задачу).
 * Повторы отсеиваются по правилу, объекту и периоду через [HintDeduplication].
 */
object BudgetRiskHints {
    const val RULE_RISK = "limit_risk"
    const val RULE_OVER = "limit_over"

    private const val TIER_OK = 0
    private const val TIER_RISK = 1
    private const val TIER_OVER = 2

    data class Triggered(
        val key: HintKey,
        val text: String,
        val tier: Int,
        val specificity: Int,
        val extraKeysToMark: List<HintKey> = emptyList(),
    )

    data class Detection(
        val hintText: String?,
        val keysToMark: List<HintKey>,
    )

    fun detect(
        beforePeriodSpends: List<PlanSpend>,
        afterPeriodSpends: List<PlanSpend>,
        budgets: List<Budget>,
        totals: List<MonthBudget>,
        period: BillingPeriod,
        today: LocalDate,
        nameOf: (PlanKey) -> String?,
        beforeWeekSpends: List<TaskSpend> = emptyList(),
        afterWeekSpends: List<TaskSpend> = emptyList(),
        weeklyTasks: List<WeeklyTask> = emptyList(),
        weeklyCategoryName: (Long) -> String? = { null },
        seen: Set<String> = emptySet(),
    ): Detection {
        val month = PlanMonth.of(period)
        val periodId = month.toString()
        val beforeTargets = BudgetAlerts.targets(budgets, totals, month, beforePeriodSpends, nameOf)
            .associateBy { it.id }
        val afterTargets = BudgetAlerts.targets(budgets, totals, month, afterPeriodSpends, nameOf)

        val candidates = ArrayList<Triggered>()
        for (after in afterTargets) {
            if (after.planned <= 0) continue
            val beforeSpent = beforeTargets[after.id]?.spent ?: 0L
            if (after.spent <= beforeSpent) continue

            val beforePace = PlanProgresses.pace(after.planned, beforeSpent, period, today)
            val afterPace = PlanProgresses.pace(after.planned, after.spent, period, today)
            val beforeTier = budgetTier(beforeSpent, after.planned, beforePace.status)
            val afterTier = budgetTier(after.spent, after.planned, afterPace.status)
            if (afterTier <= beforeTier || afterTier == TIER_OK) continue

            val rule = if (afterTier == TIER_OVER) RULE_OVER else RULE_RISK
            val key = HintKey(rule, after.id, periodId)
            val alsoMark = if (afterTier == TIER_OVER) listOf(HintKey(RULE_RISK, after.id, periodId)) else emptyList()
            val specificity = when {
                after.id == BudgetAlerts.TOTAL_ID -> 1
                's' in after.id -> 3
                else -> 2
            }
            candidates += Triggered(
                key = key,
                text = budgetMessage(after, afterPace),
                tier = afterTier,
                specificity = specificity,
                extraKeysToMark = alsoMark,
            )
        }

        val currentWeek = Weeks.monday(today)
        val currentWeekEpoch = currentWeek.toEpochDay()
        val weekEnd = currentWeek.plusDays(6)
        for (task in weeklyTasks) {
            if (!task.active || task.weekStart != currentWeekEpoch) continue
            if (WeeklyTaskType.of(task.type) != WeeklyTaskType.CATEGORY_LIMIT || task.target <= 0) continue
            val catId = task.categoryId ?: continue
            val beforeSpent = beforeWeekSpends
                .filter { it.categoryId == catId && !it.date.isBefore(currentWeek) && !it.date.isAfter(weekEnd) }
                .sumOf { it.amountKopecks }
            val afterSpent = afterWeekSpends
                .filter { it.categoryId == catId && !it.date.isBefore(currentWeek) && !it.date.isAfter(weekEnd) }
                .sumOf { it.amountKopecks }
            if (afterSpent <= beforeSpent) continue

            val beforeTier = weeklyTier(beforeSpent, task.target)
            val afterTier = weeklyTier(afterSpent, task.target)
            if (afterTier <= beforeTier || afterTier == TIER_OK) continue

            val rule = if (afterTier == TIER_OVER) RULE_OVER else RULE_RISK
            val objectId = "w${task.id}"
            val weekPeriodId = currentWeekEpoch.toString()
            val key = HintKey(rule, objectId, weekPeriodId)
            val alsoMark = if (afterTier == TIER_OVER) listOf(HintKey(RULE_RISK, objectId, weekPeriodId)) else emptyList()
            val catName = weeklyCategoryName(catId) ?: task.title
            candidates += Triggered(
                key = key,
                text = weeklyMessage(catName, afterSpent, task.target),
                tier = afterTier,
                specificity = 2,
                extraKeysToMark = alsoMark,
            )
        }

        val fresh = HintDeduplication.filterUnseen(candidates, seen) { it.key }
        if (fresh.isEmpty()) return Detection(null, emptyList())

        val top = fresh.maxWith(compareBy<Triggered> { it.tier }.thenBy { it.specificity })
        val keysToMark = fresh.flatMap { listOf(it.key) + it.extraKeysToMark }.distinct()
        return Detection(top.text, keysToMark)
    }

    /**
     * Ключи всех лимитов, которые УЖЕ достигли порога риска или превышения на текущий момент —
     * используется при импорте истории, чтобы не засыпать пользователя подсказками и уведомлениями.
     */
    fun baselineKeys(
        periodSpends: List<PlanSpend>,
        budgets: List<Budget>,
        totals: List<MonthBudget>,
        period: BillingPeriod,
        today: LocalDate,
        nameOf: (PlanKey) -> String?,
        weekSpends: List<TaskSpend> = emptyList(),
        weeklyTasks: List<WeeklyTask> = emptyList(),
    ): List<HintKey> {
        val out = ArrayList<HintKey>()
        val month = PlanMonth.of(period)
        val periodId = month.toString()
        for (target in BudgetAlerts.targets(budgets, totals, month, periodSpends, nameOf)) {
            if (target.planned <= 0) continue
            val pace = PlanProgresses.pace(target.planned, target.spent, period, today)
            val tier = budgetTier(target.spent, target.planned, pace.status)
            if (tier >= TIER_RISK) out += HintKey(RULE_RISK, target.id, periodId)
            if (tier >= TIER_OVER) out += HintKey(RULE_OVER, target.id, periodId)
        }
        val currentWeek = Weeks.monday(today)
        val weekEpoch = currentWeek.toEpochDay()
        val weekEnd = currentWeek.plusDays(6)
        for (task in weeklyTasks) {
            if (!task.active || task.weekStart != weekEpoch) continue
            if (WeeklyTaskType.of(task.type) != WeeklyTaskType.CATEGORY_LIMIT || task.target <= 0) continue
            val catId = task.categoryId ?: continue
            val spent = weekSpends
                .filter { it.categoryId == catId && !it.date.isBefore(currentWeek) && !it.date.isAfter(weekEnd) }
                .sumOf { it.amountKopecks }
            val tier = weeklyTier(spent, task.target)
            val objectId = "w${task.id}"
            val weekPeriodId = weekEpoch.toString()
            if (tier >= TIER_RISK) out += HintKey(RULE_RISK, objectId, weekPeriodId)
            if (tier >= TIER_OVER) out += HintKey(RULE_OVER, objectId, weekPeriodId)
        }
        return out.distinct()
    }

    private fun budgetTier(spent: Long, planned: Long, status: PlanStatus): Int = when {
        spent >= planned -> TIER_OVER
        status == PlanStatus.AT_RISK || status == PlanStatus.NEAR -> TIER_RISK
        else -> TIER_OK
    }

    private fun weeklyTier(spent: Long, target: Long): Int = when {
        spent > target -> TIER_OVER
        spent * 100 >= target * BudgetAlerts.NEAR_PERCENT -> TIER_RISK
        else -> TIER_OK
    }

    private fun budgetMessage(t: AlertTarget, pace: PlanProgresses.Pace): String = when {
        t.spent > t.planned ->
            "Лимит «${t.name}» превышен: потрачено ${formatRub(t.spent)} из ${formatRub(t.planned)}."
        t.spent == t.planned ->
            "Лимит «${t.name}» исчерпан: потрачено ${formatRub(t.spent)} из ${formatRub(t.planned)}."
        t.spent * 100 >= t.planned * BudgetAlerts.NEAR_PERCENT -> {
            val pct = (t.spent * 100 / t.planned).toInt()
            "«${t.name}»: потрачено $pct % лимита, осталось ${formatRub(t.planned - t.spent)}."
        }
        else -> {
            val forecast = pace.forecast ?: t.spent
            "По «${t.name}» риск превысить лимит: при таком темпе выйдет около ${formatRub(forecast)} при лимите ${formatRub(t.planned)}."
        }
    }

    private fun weeklyMessage(categoryName: String, spent: Long, target: Long): String = if (spent > target) {
        "Недельная задача «$categoryName»: лимит превышен (${formatRub(spent)} из ${formatRub(target)})."
    } else {
        val pct = (spent * 100 / target).toInt()
        "Недельная задача «$categoryName»: потрачено $pct % (${formatRub(spent)} из ${formatRub(target)})."
    }
}
