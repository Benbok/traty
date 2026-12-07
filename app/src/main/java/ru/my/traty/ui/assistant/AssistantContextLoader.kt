package ru.my.traty.ui.assistant

import kotlinx.coroutines.flow.first
import ru.my.traty.AppContainer
import ru.my.traty.assistant.AssistantContext
import ru.my.traty.assistant.Balance
import ru.my.traty.assistant.DebtWithPaid
import ru.my.traty.data.CategoryWithSubs
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

internal suspend fun loadAssistantContext(
    c: AppContainer,
    categories: List<CategoryWithSubs>,
    today: LocalDate,
    startDay: Int,
    zone: ZoneId,
): AssistantContext {
    val expectation = c.reconciliations.expectation()
    val balance = expectation?.let {
        Balance(it.expectedKopecks, Instant.ofEpochMilli(it.sinceMillis).atZone(zone).toLocalDate())
    }
    val budgets = c.db.budgets().getAll()
    val debts = c.debts.activeWithPayments(zone).map { (d, paid) -> DebtWithPaid(d, paid) }
    val transfers = c.financialReports.cancelledTransfers().first()
    val expenses = c.db.expenses().getAllWithCategory()
    val expenseItems = c.expenseItems.getForAll(expenses.map { it.expense.id })
    val weeklyTasks = c.weeklyTasks.getAll()
    val purchaseGoals = c.purchaseGoals.listActive()
    return AssistantContext(
        expenses = expenses,
        incomes = c.db.incomes().getAll(),
        recurring = c.db.recurring().getAll(),
        today = today,
        startDay = startDay,
        zone = zone,
        budgets = budgets,
        categories = categories,
        balance = balance,
        debts = debts,
        expenseItems = expenseItems,
        cancelledExpenseIds = transfers.expenseIds,
        cancelledIncomeIds = transfers.incomeIds,
        weeklyTasks = weeklyTasks,
        purchaseGoals = purchaseGoals,
    )
}
