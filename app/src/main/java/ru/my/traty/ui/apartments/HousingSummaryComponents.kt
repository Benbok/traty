package ru.my.traty.ui.apartments

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ru.my.traty.R
import ru.my.traty.data.apartments.*
import ru.my.traty.ui.designsystem.components.*
import ru.my.traty.ui.designsystem.components.TratyDropdownMenuItem
import ru.my.traty.ui.designsystem.theme.TratyTheme
import ru.my.traty.ui.formatMonth
import ru.my.traty.ui.formatRub
import java.time.YearMonth
import java.util.Locale

internal fun registerTitle(code: String) = if (code == "TOTAL") "Общее показание" else "Тариф $code"

internal data class HousingMenuAction(val title: String, val icon: ImageVector, val onClick: () -> Unit)

@Composable
internal fun HousingMenu(
    description: String,
    onEdit: () -> Unit,
    onDelete: (() -> Unit)? = null,
    archived: Boolean = false,
    onArchive: (() -> Unit)? = null,
    additionalActions: List<HousingMenuAction> = emptyList(),
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        TratyIconButton(Icons.Filled.MoreVert, description, { expanded = true })
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            TratyDropdownMenuItem(
                text = { Text("Редактировать") },
                leadingIcon = { Icon(Icons.Filled.Edit, null) },
                onClick = { expanded = false; onEdit() },
            )
            additionalActions.forEach { action ->
                TratyDropdownMenuItem(
                    text = { Text(action.title) },
                    leadingIcon = { Icon(action.icon, null) },
                    onClick = { expanded = false; action.onClick() },
                )
            }
            if (onArchive != null) TratyDropdownMenuItem(
                text = { Text(if (archived) "Вернуть из архива" else "В архив") },
                leadingIcon = { Icon(if (archived) Icons.Filled.Unarchive else Icons.Filled.Archive, null) },
                onClick = { expanded = false; onArchive() },
            )
            if (onDelete != null) TratyDropdownMenuItem(
                text = { Text("Удалить", color = TratyTheme.colors.expense) },
                leadingIcon = { Icon(Icons.Filled.DeleteOutline, null, tint = TratyTheme.colors.expense) },
                onClick = { expanded = false; onDelete() },
            )
        }
    }
}

@Composable
internal fun HousingHint(text: String) {
    Text(text, style = TratyTheme.typography.bodyMedium, color = TratyTheme.colors.onSurfaceVariant)
}

@Composable
internal fun HousingValue(value: String, unit: String, large: Boolean = false, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            value,
            style = (if (large) TratyTheme.typography.heroAmount else TratyTheme.typography.largeAmount)
                .copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.SemiBold,
            color = TratyTheme.colors.onSurface,
        )
        if (unit.isNotBlank()) Text(
            unit, style = TratyTheme.typography.labelMedium, color = TratyTheme.colors.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ApartmentSummaryCard(
    value: Apartment,
    meterCount: Int,
    resources: List<ResourceType>,
    submissions: List<UtilityMeterReading>,
    utility: ActiveUtilitySummary?,
    onOpen: () -> Unit,
    actions: @Composable () -> Unit,
) {
    TratyCard(Modifier.fillMaxWidth(), onClick = onOpen) {
        Column(Modifier.padding(TratyTheme.spacing.md), verticalArrangement = Arrangement.spacedBy(TratyTheme.spacing.md)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TratyIllustrationBadge(R.drawable.ic_category_home, size = 44.dp)
                Spacer(Modifier.width(TratyTheme.spacing.sm))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(value.name, style = TratyTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    value.address?.takeIf { it.isNotBlank() }?.let { HousingHint(it) }
                }
                actions()
            }
            val showBadges = submissions.isNotEmpty() || (utility != null && utility.summary.entries.isNotEmpty())
            if (showBadges) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(TratyTheme.spacing.xs),
                    verticalArrangement = Arrangement.spacedBy(TratyTheme.spacing.xs),
                ) {
                    HousingSubmissionOverview(submissions)
                    utility?.let { (utilityMonth, summary) ->
                        val monthSuffix = if (utilityMonth != YearMonth.now()) " за ${formatMonth(utilityMonth)}" else ""
                        val unpaid = (summary.totalAccruedKopecks - summary.totalPaidKopecks).coerceAtLeast(0L)
                        when {
                            summary.totalAccruedKopecks > 0L && unpaid == 0L -> HousingStatusBadge(
                                "ЖКУ$monthSuffix: оплачено ${formatRub(summary.totalPaidKopecks)}",
                                HousingBadgeTone.POSITIVE,
                            )
                            unpaid > 0L -> HousingStatusBadge(
                                "ЖКУ$monthSuffix к оплате: ${formatRub(unpaid)}",
                                HousingBadgeTone.WARNING,
                            )
                            summary.pendingTemplateCount > 0 -> HousingStatusBadge(
                                "ЖКУ$monthSuffix: ждут ввода ${summary.pendingTemplateCount}",
                                HousingBadgeTone.NEUTRAL,
                            )
                        }
                    }
                }
            }
            HorizontalDivider(color = TratyTheme.colors.borderSubtle)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(TratyTheme.spacing.sm)) {
                Text(
                    if (value.archived) "Квартира в архиве" else "Счётчиков: $meterCount",
                    modifier = Modifier.weight(1f),
                    style = TratyTheme.typography.labelLarge,
                    color = TratyTheme.colors.onSurfaceVariant,
                )
                resources.forEach {
                    TratyIllustrationBadge(it.illustration, size = 18.dp, contentDescription = it.title)
                }
                Icon(Icons.Filled.ChevronRight, null, tint = TratyTheme.colors.onSurfaceVariant)
            }
        }
    }
}

internal fun meterSummarySubtitle(
    meter: Meter,
    resource: ResourceType = ResourceType.valueOf(meter.resource),
): String {
    val serial = meter.serialNumber?.trim()?.takeIf { it.isNotEmpty() }?.let {
        if (it.startsWith("№")) it else "№ $it"
    }
    return listOfNotNull(
        "Архив".takeIf { meter.archived },
        resource.title,
        serial,
    ).joinToString(" · ")
}

@Composable
internal fun MeterSummaryCard(
    value: Meter,
    snapshot: ApartmentSnapshot,
    submission: UtilityMeterReading?,
    month: YearMonth,
    onOpen: () -> Unit,
    showResourceIcon: Boolean = true,
    actions: @Composable () -> Unit,
) {
    TratyCard(Modifier.fillMaxWidth(), onClick = onOpen) {
        MeterSummaryBody(value, snapshot, submission, month, showResourceIcon, actions)
    }
}

@Composable
internal fun MeterSummaryBody(
    value: Meter,
    snapshot: ApartmentSnapshot,
    submission: UtilityMeterReading?,
    month: YearMonth,
    showResourceIcon: Boolean = true,
    actions: @Composable () -> Unit,
) {
    val resource = ResourceType.valueOf(value.resource)
    val monthSummary = remember(value, snapshot, submission, month) {
        meterMonthSummary(value, snapshot, submission, month)
    }
    val monthRegisters = monthSummary.registers.filter { it.reading != null }
    val previousRegisters = monthSummary.registers.filter { it.previousReading != null }
    Column(Modifier.padding(TratyTheme.spacing.md), verticalArrangement = Arrangement.spacedBy(TratyTheme.spacing.sm)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (showResourceIcon) {
                TratyIllustrationBadge(resource.illustration, size = 44.dp)
                Spacer(Modifier.width(TratyTheme.spacing.sm))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(value.name, style = TratyTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    meterSummarySubtitle(value, resource),
                    style = TratyTheme.typography.bodySmall,
                    color = TratyTheme.colors.onSurfaceVariant,
                )
            }
            actions()
        }
        if (submission != null) MeterSubmissionStatus(submission)
        if (monthRegisters.isEmpty()) {
            HousingHint("За ${formatMonth(month)} показаний нет")
            previousRegisters.forEach { reg ->
                val prev = reg.previousReading ?: return@forEach
                val label = if (monthSummary.registers.size > 1) "${registerTitle(reg.code)}: " else "Предыдущее: "
                Text(
                    "$label${ReadingValues.format(prev.valueMilli)} ${resource.unit} · ${HousingDates.format(prev.measuredAt)}",
                    style = TratyTheme.typography.bodySmall,
                    color = TratyTheme.colors.onSurfaceVariant,
                )
            }
        } else {
            HorizontalDivider(color = TratyTheme.colors.borderSubtle)
            monthRegisters.forEach { reg ->
                val point = reg.reading ?: return@forEach
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(registerTitle(reg.code), style = TratyTheme.typography.labelMedium, color = TratyTheme.colors.onSurfaceVariant)
                        val dateNote = if (reg.source == MeterMonthSource.SUBMITTED && reg.submittedAt != null) {
                            "${HousingDates.format(point.measuredAt)} · передано ${HousingDates.format(reg.submittedAt)}"
                        } else {
                            HousingDates.format(point.measuredAt)
                        }
                        Text(dateNote, style = TratyTheme.typography.bodySmall, color = TratyTheme.colors.onSurfaceVariant)
                    }
                    HousingValue(ReadingValues.format(point.valueMilli), resource.unit, modifier = Modifier.weight(1f))
                }
            }
            monthSummary.consumption?.let { c ->
                val prefix = if (c.estimated) "~" else ""
                Text(
                    "Расход за ${formatMonth(month)}: $prefix${ReadingValues.format(c.milli)} ${resource.unit}",
                    style = TratyTheme.typography.labelMedium,
                    color = TratyTheme.colors.primary,
                )
            }
        }
    }
}

@Composable
internal fun ResourceSummaryCard(
    resource: ResourceType,
    meters: List<Meter>,
    snapshot: ApartmentSnapshot,
    month: YearMonth,
    onOpen: () -> Unit,
) {
    val active = meters.filterNot { it.archived }
    val allSeries = snapshot.series(meters.map { it.id }.toSet())
    val monthResult = remember(allSeries, month) {
        val from = ReadingDates.encode(month.atDay(1))
        val to = ReadingDates.encode(month.plusMonths(1).atDay(1))
        runCatching { ConsumptionPeriod.calculate(allSeries, from, to) }.getOrNull()
    }
    TratyCard(Modifier.fillMaxWidth(), onClick = onOpen) {
        Column(Modifier.padding(TratyTheme.spacing.md), verticalArrangement = Arrangement.spacedBy(TratyTheme.spacing.sm)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TratyIllustrationBadge(resource.illustration, size = 32.dp)
                Spacer(Modifier.width(TratyTheme.spacing.sm))
                Text(resource.title, modifier = Modifier.weight(1f), style = TratyTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Icon(Icons.Filled.ChevronRight, null, tint = TratyTheme.colors.onSurfaceVariant)
            }
            if (monthResult != null) {
                HousingValue(ReadingValues.format(monthResult.milli), resource.unit, large = true)
                val label = if (monthResult.estimated) "Оценка за выбранный месяц" else "Расход за выбранный месяц"
                HousingStatusBadge(label, if (monthResult.complete) HousingBadgeTone.POSITIVE else HousingBadgeTone.NEUTRAL)
            } else {
                HousingHint("За ${formatMonth(month)} данных для расчёта нет")
            }
            HorizontalDivider(color = TratyTheme.colors.borderSubtle)
            Text(
                "Активных приборов: ${active.size} · Подробнее о потреблении",
                style = TratyTheme.typography.bodySmall,
                color = TratyTheme.colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun ConsumptionIntervalRow(interval: ConsumptionInterval, unit: String, label: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(TratyTheme.spacing.xs)) {
        if (label != null) Text(label, style = TratyTheme.typography.labelLarge, color = TratyTheme.colors.primary)
        Text(
            "${HousingDates.format(interval.from)} — ${HousingDates.format(interval.to)}",
            style = TratyTheme.typography.bodyMedium,
            color = TratyTheme.colors.onSurfaceVariant,
        )
        HousingValue(ReadingValues.format(interval.milli), unit)
        Text(
            "${interval.days} дн. · ${String.format(Locale.forLanguageTag("ru"), "%.3f", interval.daily)} $unit в сутки",
            style = TratyTheme.typography.bodySmall,
            color = TratyTheme.colors.onSurfaceVariant,
        )
    }
}
