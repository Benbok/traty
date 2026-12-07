package ru.my.traty.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import ru.my.traty.data.CategoryWithSubs
import ru.my.traty.data.labels.ExpenseLabelHit
import ru.my.traty.capture.summary
import ru.my.traty.ui.budget.BudgetScreen
import ru.my.traty.ui.debt.DebtDetailScreen
import ru.my.traty.ui.debt.DebtsListScreen
import ru.my.traty.ui.designsystem.theme.TratyTheme
import ru.my.traty.ui.feedback.FeedbackScreen
import ru.my.traty.ui.help.HelpScreen
import ru.my.traty.ui.home.EditExpenseOverlay
import ru.my.traty.ui.home.ExpenseItemsViewModel
import ru.my.traty.ui.purchases.PurchaseGoalScreen
import ru.my.traty.ui.receipt.ReceiptOverlay
import ru.my.traty.ui.reconcile.ReconcileMode
import ru.my.traty.ui.reconcile.ReconcileScreen
import ru.my.traty.ui.recurring.RecurringScreen
import ru.my.traty.ui.settings.AiSettingsScreen
import ru.my.traty.ui.settings.NotificationsSettingsScreen
import ru.my.traty.ui.settings.RulesScreen
import ru.my.traty.ui.weekly.WeeklyTasksScreen

@Composable
internal fun TratySubScreenOverlays(
    vm: MainViewModel,
    itemsVm: ExpenseItemsViewModel,
    categories: List<CategoryWithSubs>,
    labels: Map<Long, List<ExpenseLabelHit>>,
    showCategories: Boolean,
    onCloseCategories: () -> Unit,
    showRecurring: Boolean,
    onCloseRecurring: () -> Unit,
    showBudget: Boolean,
    onCloseBudget: () -> Unit,
    showPurchaseGoals: Boolean,
    onClosePurchaseGoals: () -> Unit,
    showWeekly: Boolean,
    onOpenWeekly: () -> Unit,
    onCloseWeekly: () -> Unit,
    showRules: Boolean,
    onCloseRules: () -> Unit,
    showAiSettings: Boolean,
    onCloseAiSettings: () -> Unit,
    showNotifications: Boolean,
    onCloseNotifications: () -> Unit,
    showFeedback: Boolean,
    onCloseFeedback: () -> Unit,
    showHelp: Boolean,
    helpTopicId: String?,
    onCloseHelp: () -> Unit,
    onOpenOnboardingFromHelp: () -> Unit,
    showDebtsList: Boolean,
    onCloseDebtsList: () -> Unit,
    selectedDebtId: Long?,
    onSelectDebt: (Long?) -> Unit,
    reconcileMode: ReconcileMode?,
    onCloseReconcile: () -> Unit,
) {
    if (showCategories) FullOverlay { CategoriesScreen(onBack = onCloseCategories) }
    if (showRecurring) FullOverlay { RecurringScreen(onBack = onCloseRecurring) }
    if (showBudget) FullOverlay { BudgetScreen(onBack = onCloseBudget, onOpenWeekly = onOpenWeekly) }
    if (showPurchaseGoals) FullOverlay { PurchaseGoalScreen(onBack = onClosePurchaseGoals) }
    if (showWeekly) FullOverlay { WeeklyTasksScreen(onBack = onCloseWeekly) }
    if (showRules) FullOverlay { RulesScreen(vm = vm, onBack = onCloseRules) }
    if (showAiSettings) FullOverlay { AiSettingsScreen(vm = vm, onBack = onCloseAiSettings) }
    if (showNotifications) FullOverlay { NotificationsSettingsScreen(onBack = onCloseNotifications) }
    if (showFeedback) FullOverlay { FeedbackScreen(onBack = onCloseFeedback) }

    vm.editing?.let { item ->
        EditExpenseOverlay(
            item = item,
            vm = vm,
            itemsVm = itemsVm,
            categories = categories,
            labels = labels[item.expense.id].orEmpty(),
            onOpenDebt = { debtId -> onSelectDebt(debtId) },
        )
    }

    if (showHelp) {
        FullOverlay {
            HelpScreen(
                initialTopicId = helpTopicId,
                onBack = onCloseHelp,
                onOpenOnboarding = onOpenOnboardingFromHelp,
            )
        }
    }

    if (showDebtsList) {
        FullOverlay {
            DebtsListScreen(
                onBack = onCloseDebtsList,
                onSelectDebt = { debtId -> onSelectDebt(debtId) },
            )
        }
    }

    selectedDebtId?.let { debtId ->
        FullOverlay {
            DebtDetailScreen(
                debtId = debtId,
                onBack = { onSelectDebt(null) },
                onOpenExpense = { exp -> vm.editing = exp },
            )
        }
    }

    reconcileMode?.let { mode ->
        FullOverlay { ReconcileScreen(mode = mode, onBack = onCloseReconcile) }
    }

    ReceiptOverlay(categories = categories, onSaved = { result ->
        vm.ruleOffer = result.ruleOffer
        vm.message = result.summary()
    })
}

@Composable
private fun FullOverlay(content: @Composable () -> Unit) {
    Surface(Modifier.fillMaxSize(), color = TratyTheme.colors.background) {
        content()
    }
}
