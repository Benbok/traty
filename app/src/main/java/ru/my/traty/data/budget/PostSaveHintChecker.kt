package ru.my.traty.data.budget

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import ru.my.traty.data.AppDatabase
import ru.my.traty.data.CategoryWithSubs
import ru.my.traty.data.ExpenseWithCategory
import ru.my.traty.data.insights.HintStore
import ru.my.traty.data.period.BillingPeriod
import ru.my.traty.data.reporting.FinancialReportRepository
import ru.my.traty.data.selectable
import ru.my.traty.data.weekly.TaskSpend
import ru.my.traty.data.weekly.WeeklyTask
import ru.my.traty.data.weekly.WeeklyTaskRepository
import ru.my.traty.data.weekly.Weeks
import ru.my.traty.data.weekly.toTaskSpends
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Снимает состояние трат до операции, сравнивает с состоянием после сохранения/правки
 * и при первом появлении риска превысить лимит возвращает подсказку с записью в [HintStore].
 */
class PostSaveHintChecker(
    private val db: AppDatabase,
    private val hints: HintStore,
    private val reports: FinancialReportRepository = FinancialReportRepository(db),
    private val weeklyTasksRepo: WeeklyTaskRepository = WeeklyTaskRepository(db),
    private val zone: ZoneId = ZoneId.systemDefault(),
) {
    data class Snapshot(
        val period: BillingPeriod,
        val today: LocalDate,
        val periodSpends: List<PlanSpend>,
        val weekSpends: List<TaskSpend>,
        val budgets: List<Budget>,
        val totals: List<MonthBudget>,
        val weeklyTasks: List<WeeklyTask>,
        val categories: List<CategoryWithSubs>,
    )

    suspend fun snapshot(today: LocalDate, startDay: suspend () -> Int): Snapshot? =
        tryHint { loadSnapshot(today, startDay()) }

    private suspend fun loadSnapshot(today: LocalDate, startDay: Int): Snapshot {
        val period = BillingPeriod.containing(today, startDay)
        val categories = db.categories().getActiveWithSubs().selectable()
        val budgets = db.budgets().getAll()
        val totals = db.monthBudgets().getAll()
        val weeklyTasks = weeklyTasksRepo.getAll()
        val (periodSpends, weekSpends) = loadSpends(period, today)
        return Snapshot(period, today, periodSpends, weekSpends, budgets, totals, weeklyTasks, categories)
    }

    suspend fun checkAfterSave(before: Snapshot?): String? =
        before?.let { tryHint { detectAfterSave(it) } }

    private suspend fun detectAfterSave(before: Snapshot): String? {
        val hasBudget = before.budgets.isNotEmpty() || before.totals.isNotEmpty()
        val currentWeekEpoch = Weeks.monday(before.today).toEpochDay()
        val hasActiveWeekly = before.weeklyTasks.any { it.active && it.weekStart == currentWeekEpoch }
        if (!hasBudget && !hasActiveWeekly) return null

        val (afterPeriodSpends, afterWeekSpends) = loadSpends(before.period, before.today)
        val byId = before.categories.associateBy { it.category.id }
        val detection = BudgetRiskHints.detect(
            beforePeriodSpends = before.periodSpends,
            afterPeriodSpends = afterPeriodSpends,
            budgets = before.budgets,
            totals = before.totals,
            period = before.period,
            today = before.today,
            nameOf = nameOf@{ key ->
                val cat = byId[key.categoryId] ?: return@nameOf null
                val sub = key.subcategoryId?.let { id -> cat.subs.firstOrNull { it.id == id }?.name }
                if (key.subcategoryId != null && sub == null) null
                else listOfNotNull(cat.category.name, sub).joinToString(" · ")
            },
            beforeWeekSpends = before.weekSpends,
            afterWeekSpends = afterWeekSpends,
            weeklyTasks = before.weeklyTasks,
            weeklyCategoryName = { id -> byId[id]?.category?.name },
            seen = hints.seen(),
        )
        if (detection.keysToMark.isNotEmpty()) {
            hints.mark(detection.keysToMark)
        }
        return detection.hintText
    }

    /** Молча помечает уже достигнутые лимиты после импорта истории, не показывая всплывающих подсказок. */
    suspend fun syncBaselineAfterImport(today: LocalDate, startDay: Int) {
        val snap = loadSnapshot(today, startDay)
        val byId = snap.categories.associateBy { it.category.id }
        val keys = BudgetRiskHints.baselineKeys(
            periodSpends = snap.periodSpends,
            budgets = snap.budgets,
            totals = snap.totals,
            period = snap.period,
            today = snap.today,
            nameOf = nameOf@{ key ->
                val cat = byId[key.categoryId] ?: return@nameOf null
                val sub = key.subcategoryId?.let { id -> cat.subs.firstOrNull { it.id == id }?.name }
                if (key.subcategoryId != null && sub == null) null
                else listOfNotNull(cat.category.name, sub).joinToString(" · ")
            },
            weekSpends = snap.weekSpends,
            weeklyTasks = snap.weeklyTasks,
        )
        hints.mark(keys)
    }

    private suspend fun loadSpends(period: BillingPeriod, today: LocalDate): Pair<List<PlanSpend>, List<TaskSpend>> {
        val weekStart = Weeks.monday(today)
        val weekEnd = weekStart.plusDays(6)
        val minMillis = minOf(period.startMillis(zone), weekStart.atStartOfDay(zone).toInstant().toEpochMilli())
        val maxMillis = maxOf(period.endMillisExclusive(zone), weekEnd.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli())
        val rows = db.expenses().getRange(minMillis, maxMillis, limit = SCAN_LIMIT)
        val cancelled = reports.cancelledTransfers().first()
        val periodStartMs = period.startMillis(zone)
        val periodEndMs = period.endMillisExclusive(zone)
        val periodSpends = rows
            .filter { it.expense.timestamp >= periodStartMs && it.expense.timestamp < periodEndMs }
            .map { it.toPlanSpend() }
        val weekSpends = rows.toTaskSpends(zone, cancelled.expenseIds)
        return periodSpends to weekSpends
    }

    private fun ExpenseWithCategory.toPlanSpend() = PlanSpend(
        categoryId = expense.categoryId,
        subcategoryId = expense.subcategoryId,
        amountKopecks = expense.amountKopecks,
        date = Instant.ofEpochMilli(expense.timestamp).atZone(zone).toLocalDate(),
    )

    private inline fun <T> tryHint(calculate: () -> T): T? = try {
        calculate()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        // Подсказка необязательна для сохранения операции.
        null
    }

    private companion object {
        const val SCAN_LIMIT = 5_000
    }
}
