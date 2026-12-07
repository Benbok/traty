package ru.my.traty.ui.assistant

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ru.my.traty.assistant.DebtChange
import ru.my.traty.assistant.ExpenseChange
import ru.my.traty.assistant.PlanProposal
import ru.my.traty.assistant.PurchaseGoalRescheduleProposal
import ru.my.traty.assistant.SubscriptionChange
import ru.my.traty.assistant.WeeklyTaskProposal
import ru.my.traty.capture.EntryRow
import ru.my.traty.data.ExpenseWithCategory
import ru.my.traty.speech.SpeechEngines
import ru.my.traty.ui.capture.ChimeRecordCues
import ru.my.traty.ui.capture.RecordController
import ru.my.traty.ui.capture.RecordState
import ru.my.traty.ui.designsystem.components.TratyCard
import ru.my.traty.ui.designsystem.components.TratyHeaderCard
import ru.my.traty.ui.designsystem.components.TratyIconButton
import ru.my.traty.ui.designsystem.components.TratyTextButton
import ru.my.traty.ui.designsystem.theme.TratyTheme
import ru.my.traty.ui.home.ExpenseListSheet

/** Вкладка «ИИ»: вопросы о тратах текстом или голосом, ответы по данным на телефоне. */
@Composable
fun AssistantScreen(
    vm: AssistantViewModel = viewModel(),
    onOpenBudget: () -> Unit = {},
    onOpenRecurring: () -> Unit = {},
    onOpenDebts: () -> Unit = {},
    onOpenWeekly: () -> Unit = {},
    onOpenPurchases: () -> Unit = {},
    onOpenHome: () -> Unit = {},
    onOpenExpense: (ExpenseWithCategory) -> Unit = {},
    draftQuestion: String? = null,
    onDraftOpened: () -> Unit = {},
) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var input by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(draftQuestion) {
        if (draftQuestion != null) {
            input = draftQuestion
            onDraftOpened()
        }
    }

    val recorder = remember { RecordController({ SpeechEngines.create(context, vm.settings.value) }, ChimeRecordCues()) { vm.ask(it) } }
    DisposableEffect(recorder) { onDispose { recorder.cancel() } }
    val recordState by recorder.state.collectAsStateWithLifecycle()
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) recorder.toggle()
    }
    val onMic = {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (recordState is RecordState.Listening || granted) recorder.toggle() else micPermission.launch(Manifest.permission.RECORD_AUDIO)
    }
    val send = {
        vm.ask(input)
        input = ""
    }

    val listState = rememberLazyListState()
    LaunchedEffect(vm.messages.size, vm.busy) {
        val last = vm.messages.size + (if (vm.busy) 1 else 0)
        if (last > 0) listState.animateScrollToItem(last - 1)
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        TratyHeaderCard(
            title = "ИИ-помощник",
            subtitle = "Спросите о тратах, доходах и подписках",
            icon = Icons.Filled.AutoAwesome,
            actions = {
                if (vm.messages.isNotEmpty()) {
                    TratyIconButton(
                        icon = Icons.Filled.DeleteSweep,
                        contentDescription = "Начать заново",
                        onClick = vm::clear,
                        tint = TratyTheme.colors.onSurfaceVariant,
                    )
                }
            },
        )

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(vertical = TratyTheme.spacing.sm),
            verticalArrangement = Arrangement.spacedBy(TratyTheme.spacing.sm),
        ) {
            if (vm.messages.isEmpty()) {
                item(key = "intro") { AssistantIntro(hasAi = vm.hasAi(settings), onPick = vm::ask) }
            }
            items(vm.messages, key = { it.id }) { m ->
                if (m.fromUser) AssistantUserBubble(m.text) else AssistantBubble(
                    m,
                    onShowExpenses = { vm.showExpenses(m.expenseIds) },
                    onShowProductExpenses = vm::showExpenses,
                    onApplyPlan = { vm.applyPlan(m.id, it) },
                    onApplySubscriptions = { vm.applySubscriptions(m.id, it) },
                    onApplyDebts = { vm.applyDebts(m.id, it) },
                    onApplyExpenses = { vm.applyExpenses(m.id, it) },
                    onUndoExpenses = { vm.undoExpenses(m.id) },
                    onApplyWeeklyTasks = { vm.applyWeeklyTasks(m.id, it) },
                    onApplyPurchaseReschedules = { vm.applyPurchaseGoalReschedules(m.id, it) },
                    onApplyEntryProposal = { vm.applyEntryProposal(m.id, it) },
                    onOpenBudget = onOpenBudget,
                    onOpenRecurring = onOpenRecurring,
                    onOpenDebts = onOpenDebts,
                    onOpenWeekly = onOpenWeekly,
                    onOpenPurchases = onOpenPurchases,
                    onOpenHome = onOpenHome,
                )
            }
            if (vm.busy) {
                item(key = "busy") { AssistantThinking() }
            }
        }

        AssistantInputBar(
            value = input,
            onValueChange = { input = it },
            recordState = recordState,
            busy = vm.busy,
            onSend = send,
            onMic = onMic,
        )
    }

    vm.sheetRows?.let { rows ->
        ExpenseListSheet(
            title = "Траты из ответа",
            rows = rows,
            onOpenExpense = {
                vm.closeSheet()
                onOpenExpense(it)
            },
            onDismiss = vm::closeSheet,
        )
    }
}

@Composable
private fun AssistantBubble(
    m: ChatMessage,
    onShowExpenses: () -> Unit,
    onShowProductExpenses: (List<Long>) -> Unit,
    onApplyPlan: (List<PlanProposal>) -> Unit,
    onApplySubscriptions: (List<SubscriptionChange>) -> Unit,
    onApplyDebts: (List<DebtChange>) -> Unit,
    onApplyExpenses: (List<ExpenseChange>) -> Unit,
    onUndoExpenses: () -> Unit,
    onApplyWeeklyTasks: (List<WeeklyTaskProposal>) -> Unit,
    onApplyPurchaseReschedules: (List<PurchaseGoalRescheduleProposal>) -> Unit,
    onApplyEntryProposal: (List<EntryRow>) -> Unit,
    onOpenBudget: () -> Unit,
    onOpenRecurring: () -> Unit,
    onOpenDebts: () -> Unit,
    onOpenWeekly: () -> Unit,
    onOpenPurchases: () -> Unit,
    onOpenHome: () -> Unit,
) {
    var showFacts by rememberSaveable(m.id) { mutableStateOf(false) }
    TratyCard(
        modifier = Modifier.fillMaxWidth().padding(horizontal = TratyTheme.spacing.lg),
        backgroundColor = TratyTheme.colors.surface,
    ) {
        Column(Modifier.padding(TratyTheme.spacing.md)) {
            if (m.headline != null) {
                Text(m.headline, style = TratyTheme.typography.mediumAmount, color = TratyTheme.colors.onSurface)
                m.caption?.let {
                    Text(it, style = TratyTheme.typography.labelSmall, color = TratyTheme.colors.onSurfaceVariant)
                }
                Spacer(Modifier.height(TratyTheme.spacing.sm))
            }
            Text(
                m.productReport?.title ?: m.text,
                style = TratyTheme.typography.bodyMedium,
                color = if (m.error) TratyTheme.colors.expense else TratyTheme.colors.onSurface,
            )
            m.productReport?.let { ProductReportRows(it, onShowProductExpenses) }
            if (m.planProposals.isNotEmpty()) {
                Spacer(Modifier.height(TratyTheme.spacing.sm))
                PlanProposals(m, onApply = onApplyPlan, onOpenBudget = onOpenBudget)
            }
            if (m.subscriptionChanges.isNotEmpty()) {
                Spacer(Modifier.height(TratyTheme.spacing.sm))
                SubscriptionChanges(m, onApply = onApplySubscriptions, onOpenRecurring = onOpenRecurring)
            }
            if (m.debtChanges.isNotEmpty()) {
                Spacer(Modifier.height(TratyTheme.spacing.sm))
                DebtChanges(m, onApply = onApplyDebts, onOpenDebts = onOpenDebts)
            }
            if (m.expenseChanges.isNotEmpty()) {
                Spacer(Modifier.height(TratyTheme.spacing.sm))
                ExpenseChanges(m, onApply = onApplyExpenses, onUndo = onUndoExpenses)
            }
            if (m.weeklyTaskProposals.isNotEmpty()) {
                Spacer(Modifier.height(TratyTheme.spacing.sm))
                WeeklyTaskProposals(m, onApply = onApplyWeeklyTasks, onOpenWeekly = onOpenWeekly)
            }
            if (m.purchaseGoalReschedules.isNotEmpty()) {
                Spacer(Modifier.height(TratyTheme.spacing.sm))
                PurchaseGoalReschedules(m, onApply = onApplyPurchaseReschedules, onOpenPurchases = onOpenPurchases)
            }
            if (m.entryProposal != null) {
                Spacer(Modifier.height(TratyTheme.spacing.sm))
                EntryProposals(m, onApply = onApplyEntryProposal, onOpenHome = onOpenHome)
            }
            if (m.expenseIds.isNotEmpty() || m.sentFacts != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(TratyTheme.spacing.xs)) {
                    if (m.expenseIds.isNotEmpty()) {
                        TratyTextButton(onClick = onShowExpenses) {
                            Text("Показать траты (${m.expenseIds.size})", style = TratyTheme.typography.labelMedium)
                        }
                    }
                    if (m.sentFacts != null) {
                        TratyTextButton(onClick = { showFacts = !showFacts }, contentColor = TratyTheme.colors.onSurfaceVariant) {
                            Text(if (showFacts) "Скрыть" else "Что ушло в ИИ", style = TratyTheme.typography.labelMedium)
                        }
                    }
                }
            }
            if (showFacts && m.sentFacts != null) {
                HorizontalDivider(color = TratyTheme.colors.borderSubtle)
                Text(
                    m.sentFacts,
                    style = TratyTheme.typography.bodySmall,
                    color = TratyTheme.colors.onSurfaceVariant,
                    modifier = Modifier.padding(top = TratyTheme.spacing.xs),
                )
            }
        }
    }
}
