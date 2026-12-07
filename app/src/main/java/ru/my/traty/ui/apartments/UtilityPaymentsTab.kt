package ru.my.traty.ui.apartments

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import ru.my.traty.data.apartments.*
import ru.my.traty.data.sameName
import ru.my.traty.ui.designsystem.components.*
import ru.my.traty.ui.designsystem.theme.TratyTheme
import ru.my.traty.ui.formatRub
import kotlin.time.Duration.Companion.seconds

internal fun LazyListScope.utilityPaymentsTab(
    apartmentId: Long,
    monthKey: Int,
    summary: UtilityMonthSummary?,
    ready: Boolean,
    onAddService: () -> Unit,
    onEditService: (UtilityServiceDraft) -> Unit,
    onEditLegacyBill: (UtilityBillDraft) -> Unit,
    onOpenTrend: (UtilityTrendTarget) -> Unit,
    onPay: (UtilityBillDetails) -> Unit,
    onUnlink: (UtilityBillDetails) -> Unit,
    onDeleteBill: (UtilityBillDetails) -> Unit,
    onDeleteTemplate: (UtilityTemplate) -> Unit,
) {
    if (summary == null) {
        item(key = "payments-loading") { HousingHint("Загружаем начисления…") }
        return
    }
    val entered = summary.entries.filterIsInstance<UtilityMonthlyEntry.Entered>()
    val pending = summary.entries.filterIsInstance<UtilityMonthlyEntry.PendingTemplate>()

    if (entered.isEmpty() && pending.isEmpty()) {
        item(key = "payments-empty") {
            TratyEmptyState(
                icon = Icons.AutoMirrored.Filled.ReceiptLong,
                title = "Начислений пока нет",
                description = "Нажмите на микрофон внизу и скажите, например: «Электроснабжение 1800, Мосэнергосбыт л/с 123»",
                action = {
                    TratyTextButton(onClick = onAddService, enabled = ready) {
                        Text("Добавить вручную")
                    }
                },
            )
        }
        return
    }

    if (entered.isNotEmpty()) {
        item(key = "payments-summary-card") {
            UtilityMonthOverviewCard(summary)
        }
        items(entered, key = { "bill-${it.details.bill.id}" }) { item ->
            UtilityEnteredServiceCard(
                item = item,
                ready = ready,
                onEdit = {
                    if (item.details.hasChargeDetails) {
                        onEditLegacyBill(UtilityBillDraft(item.details.bill, item.details.charges))
                    } else {
                        onEditService(UtilityServiceDraft.fromEntered(item.details, item.template))
                    }
                },
                onOpenTrend = onOpenTrend,
                onPay = { onPay(item.details) },
                onUnlink = { onUnlink(item.details) },
                onDelete = { onDeleteBill(item.details) },
            )
        }
    }

    if (pending.isNotEmpty()) {
        item(key = "payments-pending-title") {
            HousingSectionTitle("Формат квартиры · ждут ввода")
        }
        items(pending, key = { "tpl-${it.template.id}" }) { entry ->
            UtilityPendingTemplateCard(
                entry = entry,
                ready = ready,
                onFill = { onEditService(UtilityServiceDraft.fromTemplate(apartmentId, monthKey, entry)) },
                onEditTemplate = {
                    onEditService(
                        UtilityServiceDraft(
                            apartmentId = apartmentId,
                            month = monthKey,
                            templateId = entry.template.id,
                            name = entry.template.name,
                            note = entry.template.note,
                            templateOnly = true,
                        ),
                    )
                },
                onRemoveTemplate = { onDeleteTemplate(entry.template) },
                onHistory = { onOpenTrend(UtilityTrendTarget(entry.template.name, entry.template.name)) },
            )
        }
    }
}

@Composable
private fun UtilityMonthOverviewCard(summary: UtilityMonthSummary) {
    val left = (summary.totalAccruedKopecks - summary.totalPaidKopecks).coerceAtLeast(0L)
    TratyTonalCard(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(TratyTheme.spacing.md),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(TratyTheme.spacing.xxs)) {
                Text("Начислено", style = TratyTheme.typography.labelMedium, color = TratyTheme.colors.onSurfaceVariant)
                HousingValue(formatRub(summary.totalAccruedKopecks), "")
            }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(TratyTheme.spacing.xxs)) {
                Text(
                    if (left == 0L && summary.totalAccruedKopecks > 0L) "Оплачено полностью" else "К оплате",
                    style = TratyTheme.typography.labelMedium,
                    color = TratyTheme.colors.onSurfaceVariant,
                )
                Text(
                    formatRub(if (left == 0L && summary.totalAccruedKopecks > 0L) summary.totalPaidKopecks else left),
                    style = TratyTheme.typography.largeAmount.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.SemiBold,
                    color = if (left > 0L) TratyTheme.colors.expense else TratyTheme.colors.primary,
                )
            }
        }
    }
}

@Composable
private fun UtilityEnteredServiceCard(
    item: UtilityMonthlyEntry.Entered,
    ready: Boolean,
    onEdit: () -> Unit,
    onOpenTrend: (UtilityTrendTarget) -> Unit,
    onPay: () -> Unit,
    onUnlink: () -> Unit,
    onDelete: () -> Unit,
) {
    val details = item.details
    val historyTargets = details.charges.map { UtilityTrendTarget(details.bill.title, it.name) }
        .distinctBy { it.chargeKey }
    var choosingCharge by rememberSaveable { mutableStateOf(false) }
    val paid = details.payment != null
    val unpaid = !paid && details.totalKopecks > 0L
    val noteText = details.bill.note?.takeIf { it.isNotBlank() } ?: item.template?.note?.takeIf { it.isNotBlank() }
    val backgroundColor = if (unpaid) TratyTheme.colors.expenseContainer else TratyTheme.colors.surface
    val border = if (unpaid) null else BorderStroke(1.dp, TratyTheme.colors.borderSubtle)
    val amountColor = when {
        unpaid -> TratyTheme.colors.expense
        paid -> TratyTheme.colors.primary
        else -> TratyTheme.colors.onSurfaceVariant
    }

    TratyCard(
        modifier = Modifier.fillMaxWidth(),
        backgroundColor = backgroundColor,
        border = border,
        onClick = if (ready) onEdit else null,
    ) {
        Column(
            Modifier.padding(TratyTheme.spacing.md),
            verticalArrangement = Arrangement.spacedBy(TratyTheme.spacing.sm),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TratyIllustrationBadge(
                    illustration = utilityServiceIllustration(details.bill.title, noteText),
                    size = 44.dp,
                )
                Spacer(Modifier.width(TratyTheme.spacing.sm))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(TratyTheme.spacing.xxs)) {
                    Text(
                        text = details.bill.title,
                        style = TratyTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium,
                        color = TratyTheme.colors.onSurface,
                    )
                    Text(
                        text = formatRub(details.totalKopecks),
                        style = TratyTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.SemiBold,
                        color = amountColor,
                    )
                    if (!noteText.isNullOrBlank()) {
                        Text(
                            text = noteText,
                            style = TratyTheme.typography.bodySmall,
                            color = TratyTheme.colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (paid) {
                    TratyIconButton(
                        icon = Icons.Filled.Check,
                        contentDescription = "Оплачено · отвязать платёж для ${details.bill.title}",
                        onClick = onUnlink,
                        enabled = ready,
                        tint = TratyTheme.colors.primary,
                        containerColor = TratyTheme.colors.primaryContainer,
                    )
                } else if (details.totalKopecks > 0L) {
                    TratyIconButton(
                        icon = Icons.Filled.Payments,
                        contentDescription = "Оплатить ${details.bill.title}",
                        onClick = onPay,
                        enabled = ready,
                        tint = TratyTheme.colors.expense,
                        containerColor = TratyTheme.colors.surface,
                    )
                }
                HousingMenu(
                    description = "Действия с начислением ${details.bill.title}",
                    onEdit = onEdit,
                    onDelete = onDelete,
                    additionalActions = if (historyTargets.isEmpty()) emptyList() else listOf(
                        HousingMenuAction("История и расход", Icons.AutoMirrored.Filled.ShowChart) {
                            val target = historyTargets.singleOrNull()
                            if (target == null) choosingCharge = true else onOpenTrend(target)
                        },
                    ),
                )
            }
            if (details.hasChargeDetails) UtilityChargeRows(details.charges)
        }
    }
    if (choosingCharge) {
        UtilityChargeHistoryPicker(historyTargets, onDismiss = { choosingCharge = false }) { target ->
            choosingCharge = false
            onOpenTrend(target)
        }
    }
}

@Composable
private fun UtilityChargeRows(charges: List<UtilityCharge>) {
    HorizontalDivider(color = TratyTheme.colors.borderSubtle)
    charges.forEach { charge ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                charge.name,
                modifier = Modifier.weight(1f, fill = false),
                style = TratyTheme.typography.bodySmall,
                color = TratyTheme.colors.onSurfaceVariant,
            )
            Text(formatRub(charge.amountKopecks), style = TratyTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun UtilityChargeHistoryPicker(
    targets: List<UtilityTrendTarget>,
    onDismiss: () -> Unit,
    onSelect: (UtilityTrendTarget) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = TratyTheme.colors.surface,
        title = { Text("История и расход") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                targets.forEach { target ->
                    TratyTextButton(onClick = { onSelect(target) }) { Text(target.chargeName) }
                }
            }
        },
        confirmButton = {
            TratyTextButton(onClick = onDismiss) { Text("Закрыть") }
        },
    )
}

@Composable
private fun UtilityPendingTemplateCard(
    entry: UtilityMonthlyEntry.PendingTemplate,
    ready: Boolean,
    onFill: () -> Unit,
    onEditTemplate: () -> Unit,
    onRemoveTemplate: () -> Unit,
    onHistory: () -> Unit,
) {
    TratyTonalCard(Modifier.fillMaxWidth(), onClick = if (ready) onFill else null) {
        Row(
            Modifier.fillMaxWidth().padding(TratyTheme.spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TratyIllustrationBadge(
                illustration = utilityServiceIllustration(entry.template.name, entry.template.note),
                size = 44.dp,
            )
            Spacer(Modifier.width(TratyTheme.spacing.sm))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(TratyTheme.spacing.xxs)) {
                Text(entry.template.name, style = TratyTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
                entry.template.note?.takeIf { it.isNotBlank() }?.let {
                    Text(it, style = TratyTheme.typography.bodySmall, color = TratyTheme.colors.onSurfaceVariant)
                }
                val hint = entry.lastAmountKopecks?.takeIf { it > 0L }?.let {
                    "Прошлый месяц: ${formatRub(it)}"
                } ?: "Не введено в этом месяце"
                Text(hint, style = TratyTheme.typography.labelMedium, color = TratyTheme.colors.onSurfaceVariant)
            }
            TratyIconButton(
                icon = Icons.Filled.Add,
                contentDescription = "Внести сумму для ${entry.template.name}",
                onClick = onFill,
                enabled = ready,
                tint = TratyTheme.colors.primary,
                containerColor = TratyTheme.colors.primaryContainer,
            )
            HousingMenu(
                description = "Действия с форматом ${entry.template.name}",
                onEdit = onEditTemplate,
                onDelete = onRemoveTemplate,
                additionalActions = listOf(HousingMenuAction("История и расход", Icons.AutoMirrored.Filled.ShowChart, onHistory)),
            )
        }
    }
}

@Composable
internal fun UtilitySavedSnackbar(
    snackbar: SnackbarHostState,
    billsVm: UtilityBillsViewModel,
    allBills: List<UtilityBillDetails>?,
    templates: List<UtilityTemplate>,
    onEdit: (UtilityServiceDraft) -> Unit,
) {
    LaunchedEffect(billsVm.snackbarMessage) {
        val msg = billsVm.snackbarMessage ?: return@LaunchedEffect
        val editId = billsVm.lastSavedBillId
        val result = try {
            withTimeoutOrNull(4.seconds) {
                snackbar.showSnackbar(
                    message = msg,
                    actionLabel = if (editId != null) "Изменить" else null,
                    withDismissAction = editId == null,
                    duration = SnackbarDuration.Short,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        if (result == SnackbarResult.ActionPerformed && editId != null) {
            val found = allBills?.firstOrNull { it.bill.id == editId }
            if (found != null) {
                val tpl = templates.firstOrNull { sameName(it.name, found.bill.title) }
                onEdit(UtilityServiceDraft.fromEntered(found, tpl))
            }
        }
        billsVm.lastSavedBillId = null
        billsVm.snackbarMessage = null
    }
}
