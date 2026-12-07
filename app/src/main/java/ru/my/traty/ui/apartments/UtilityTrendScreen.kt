package ru.my.traty.ui.apartments

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ru.my.traty.data.apartments.Meter
import ru.my.traty.data.apartments.ResourceType
import ru.my.traty.data.apartments.UtilityTrendPoint
import ru.my.traty.data.apartments.UtilityTrendTarget
import ru.my.traty.ui.designsystem.components.TratyEmptyState
import ru.my.traty.ui.designsystem.components.TratyIconButton
import ru.my.traty.ui.designsystem.components.TratyIllustrationBadge
import ru.my.traty.ui.designsystem.components.TratyTextButton
import ru.my.traty.ui.designsystem.components.TratyTonalCard
import ru.my.traty.ui.designsystem.theme.TratyTheme
import ru.my.traty.ui.designsystem.tokens.TratyReadingWidth
import ru.my.traty.ui.formatMonth
import java.time.YearMonth

@Composable
internal fun UtilityTrendScreen(
    apartmentId: Long,
    target: UtilityTrendTarget,
    onBack: () -> Unit,
    vm: UtilityTrendViewModel = viewModel(key = "utility-trend-$apartmentId"),
) {
    BackHandler(onBack = onBack)
    var refresh by remember { mutableIntStateOf(0) }
    val data by key(apartmentId, target, refresh) {
        remember(vm) { vm.observe(apartmentId, target) }.collectAsStateWithLifecycle(initialValue = null)
    }
    var choosingMeters by rememberSaveable(target) { mutableStateOf(false) }
    var editingMonth by rememberSaveable(target) { mutableStateOf<Int?>(null) }

    UtilityTrendPage(
        target = target,
        data = data,
        message = vm.message.takeUnless { choosingMeters || editingMonth != null },
        onBack = onBack,
        onChooseMeters = { choosingMeters = true },
        onEditMonth = { editingMonth = it },
        onRetry = { refresh++ },
        busy = vm.busy,
    )

    val current = data
    if (choosingMeters && current != null) {
        UtilityTrendMeterDialog(current.meters, current.registers, current.linkedIds, vm, onDismiss = { choosingMeters = false }) { ids ->
            vm.setRegisters(apartmentId, target, ids) { choosingMeters = false }
        }
    }
    current?.points?.firstOrNull { it.month == editingMonth }?.let { point ->
        UtilityTrendMonthDialog(apartmentId, target, point, vm, onDismiss = { editingMonth = null })
    }
}

@Composable
internal fun UtilityTrendPage(
    target: UtilityTrendTarget,
    data: UtilityTrendViewData?,
    message: String?,
    onBack: () -> Unit,
    onChooseMeters: () -> Unit,
    onEditMonth: (Int) -> Unit,
    onRetry: () -> Unit,
    busy: Boolean = false,
) {
    var section by rememberSaveable(target) { mutableStateOf(UtilityTrendSection.HISTORY) }
    var monthFilter by rememberSaveable(target) { mutableStateOf<Int?>(null) }
    var pickingMonth by rememberSaveable(target) { mutableStateOf(false) }
    val chartState = rememberSaveableStateHolder()
    val meters = remember(data?.meters) { data?.meters.orEmpty().associateBy { it.id } }
    val linked = remember(data?.registers, data?.linkedIds, meters) {
        data?.registers.orEmpty().filter { it.id in data?.linkedIds.orEmpty() }.mapNotNull { register ->
            meters[register.meterId]?.let { utilityTrendMeterLabel(it, register.code) }
        }
    }
    Box(
        Modifier.fillMaxSize().background(TratyTheme.colors.background),
        contentAlignment = Alignment.TopCenter,
    ) {
        Box(Modifier.widthIn(max = TratyReadingWidth).fillMaxWidth()) {
            HousingPage(
                title = target.chargeName,
                subtitle = if (target.billKey == target.chargeKey) "История начислений" else target.billTitle,
                message = message,
                onBack = onBack,
                actions = {
                    TratyIllustrationBadge(
                        illustration = utilityServiceIllustration(target.chargeName, target.billTitle),
                        size = TratyTheme.spacing.xxxl + TratyTheme.spacing.sm,
                    )
                },
            ) {
                when {
                    data == null -> item(key = "trend-loading") { UtilityTrendLoading() }
                    data.error != null -> item(key = "trend-error") {
                        HousingCard(title = data.error) {
                            TratyTextButton(onClick = onRetry) { Text("Повторить") }
                        }
                    }
                    else -> {
                        item(key = "trend-sections") {
                            UtilityTrendSectionPicker(section) { section = it }
                        }
                        when (section) {
                            UtilityTrendSection.HISTORY -> {
                                if (data.registers.isNotEmpty() || linked.isNotEmpty()) {
                                    item(key = "trend-meters") {
                                        UtilityTrendMeters(linked, data.registers.isNotEmpty(), busy, onChooseMeters)
                                    }
                                }
                                utilityTrendHistory(
                                    points = data.points,
                                    month = monthFilter,
                                    meters = meters,
                                    busy = busy,
                                    onEdit = onEditMonth,
                                    onChooseMonth = { pickingMonth = true },
                                    onClearMonth = { monthFilter = null },
                                )
                            }
                            UtilityTrendSection.CHARTS -> item(key = "trend-period") {
                                chartState.SaveableStateProvider("utility-chart") {
                                    UtilityTrendPeriodChart(data.points)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (pickingMonth && data != null) {
        SubmissionMonthPicker(
            initial = (monthFilter ?: data.points.firstOrNull()?.month)?.let(::utilityYearMonth) ?: YearMonth.now(),
            onPick = {
                monthFilter = it.utilityKey()
                pickingMonth = false
            },
            onDismiss = { pickingMonth = false },
            title = "Выберите месяц начисления",
        )
    }
}

private enum class UtilityTrendSection(val title: String) { HISTORY("История"), CHARTS("Графики") }

@Composable
private fun UtilityTrendSectionPicker(selected: UtilityTrendSection, onSelect: (UtilityTrendSection) -> Unit) {
    TratyTonalCard(modifier = Modifier.fillMaxWidth(), shape = TratyTheme.shapes.medium) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(TratyTheme.spacing.xs),
            horizontalArrangement = Arrangement.spacedBy(TratyTheme.spacing.xs),
        ) {
            UtilityTrendSection.entries.forEach { section ->
                val isSelected = section == selected
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .clip(TratyTheme.shapes.small)
                        .semantics { this.selected = isSelected },
                    shape = TratyTheme.shapes.small,
                    color = if (isSelected) TratyTheme.colors.surface else TratyTheme.colors.surfaceContainer,
                    onClick = { onSelect(section) },
                ) {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = TratyTheme.spacing.sm),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = section.title,
                            style = TratyTheme.typography.labelLarge,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (isSelected) TratyTheme.colors.primary else TratyTheme.colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

private fun LazyListScope.utilityTrendHistory(
    points: List<UtilityTrendPoint>,
    month: Int?,
    meters: Map<Long, Meter>,
    busy: Boolean,
    onEdit: (Int) -> Unit,
    onChooseMonth: () -> Unit,
    onClearMonth: () -> Unit,
) {
    if (points.isEmpty()) {
        item(key = "trend-empty") {
            TratyEmptyState(
                Icons.AutoMirrored.Filled.ReceiptLong,
                "Начислений пока нет",
                "Добавьте сумму в разделе «Платежи», чтобы увидеть её здесь.",
            )
        }
        return
    }
    if (points.size > 1 || points.any { it.unitPriceKopecks != null }) {
        item(key = "trend-summary") {
            UtilityTrendSummaryBanner(points)
        }
    }
    item(key = "trend-months") {
        UtilityTrendHistoryHeader(
            month = month,
            onChooseMonth = onChooseMonth,
            onClearMonth = onClearMonth,
        )
    }
    val visible = if (month == null) points else points.filter { it.month == month }
    if (visible.isEmpty()) item(key = "trend-month-empty") {
        HousingCard(title = "За этот месяц начислений нет") {
            TratyTextButton(onClick = onClearMonth) { Text("Показать все месяцы") }
        }
    }
    items(visible, key = { it.month }) { point ->
        UtilityTrendMonthCard(point, meters, busy) { onEdit(point.month) }
    }
}

@Composable
private fun UtilityTrendHistoryHeader(
    month: Int?,
    onChooseMonth: () -> Unit,
    onClearMonth: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = TratyTheme.spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = "По месяцам",
            modifier = Modifier.semantics { heading() },
            style = TratyTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = TratyTheme.colors.onSurface,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TratyTheme.spacing.xs),
        ) {
            Surface(
                shape = TratyTheme.shapes.small,
                color = if (month != null) TratyTheme.colors.primaryContainer else TratyTheme.colors.surfaceContainer,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(TratyTheme.shapes.small)
                    .clickable(role = Role.Button, onClick = onChooseMonth),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = TratyTheme.spacing.md, vertical = TratyTheme.spacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(TratyTheme.spacing.xs),
                ) {
                    Icon(
                        imageVector = Icons.Filled.CalendarMonth,
                        contentDescription = null,
                        tint = if (month != null) TratyTheme.colors.primary else TratyTheme.colors.onSurfaceVariant,
                        modifier = Modifier.size(TratyTheme.spacing.lg),
                    )
                    Text(
                        text = month?.let(HousingDates::formatMonth) ?: "Все месяцы",
                        style = TratyTheme.typography.labelLarge,
                        fontWeight = if (month != null) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (month != null) TratyTheme.colors.primary else TratyTheme.colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Icon(
                        imageVector = Icons.Filled.ArrowDropDown,
                        contentDescription = null,
                        tint = if (month != null) TratyTheme.colors.primary else TratyTheme.colors.onSurfaceVariant,
                        modifier = Modifier.size(TratyTheme.spacing.lg),
                    )
                }
            }
            if (month != null) {
                TratyIconButton(
                    icon = Icons.Filled.Close,
                    contentDescription = "Показать все месяцы",
                    onClick = onClearMonth,
                    containerColor = TratyTheme.colors.surfaceContainer,
                    modifier = Modifier.size(TratyTheme.spacing.xxxl + TratyTheme.spacing.xs),
                )
            }
        }
    }
}

@Composable
private fun UtilityTrendLoading() {
    Box(Modifier.fillMaxWidth().padding(TratyTheme.spacing.xxl), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(
            modifier = Modifier.size(TratyTheme.spacing.xxl),
            color = TratyTheme.colors.primary,
            strokeWidth = TratyTheme.spacing.xxs,
        )
    }
}

internal fun utilityTrendMeterLabel(meter: Meter, code: String): String {
    val resource = ResourceType.entries.firstOrNull { it.name == meter.resource }?.title
    val tariff = code.takeUnless { it == "TOTAL" }?.let(::registerTitle)
    return listOfNotNull(meter.name, resource?.takeUnless { it == meter.name }, tariff, "архив".takeIf { meter.archived })
        .joinToString(" · ")
}

internal fun trendMonthLabel(month: Int): String = formatMonth(utilityYearMonth(month))
