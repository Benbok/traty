package ru.my.traty.ui.apartments

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ru.my.traty.R
import ru.my.traty.data.apartments.*
import ru.my.traty.ui.designsystem.components.*
import ru.my.traty.ui.designsystem.components.TratyDropdownMenuItem
import ru.my.traty.ui.designsystem.theme.TratyTheme
import ru.my.traty.ui.formatRub
import java.time.YearMonth
import java.util.Locale

internal fun registerTitle(code: String) = if (code == "TOTAL") "Общее показание" else "Тариф $code"

@Composable
internal fun HousingMenu(
    description: String,
    onEdit: () -> Unit,
    onDelete: (() -> Unit)? = null,
    archived: Boolean = false,
    onArchive: (() -> Unit)? = null,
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
    utilitySummary: UtilityMonthSummary?,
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
            val showBadges = submissions.isNotEmpty() || (utilitySummary != null && utilitySummary.entries.isNotEmpty())
            if (showBadges) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(TratyTheme.spacing.xs),
                    verticalArrangement = Arrangement.spacedBy(TratyTheme.spacing.xs),
                ) {
                    HousingSubmissionOverview(submissions)
                    utilitySummary?.let { summary ->
                        val unpaid = (summary.totalAccruedKopecks - summary.totalPaidKopecks).coerceAtLeast(0L)
                        when {
                            summary.totalAccruedKopecks > 0L && unpaid == 0L -> HousingStatusBadge(
                                "ЖКУ: оплачено ${formatRub(summary.totalPaidKopecks)}",
                                HousingBadgeTone.POSITIVE,
                            )
                            unpaid > 0L -> HousingStatusBadge(
                                "ЖКУ к оплате: ${formatRub(unpaid)}",
                                HousingBadgeTone.WARNING,
                            )
                            summary.pendingTemplateCount > 0 -> HousingStatusBadge(
                                "ЖКУ: ждут ввода ${summary.pendingTemplateCount}",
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
    onOpen: () -> Unit,
    actions: @Composable () -> Unit,
) {
    val resource = ResourceType.valueOf(value.resource)
    val series = snapshot.series(setOf(value.id))
    TratyCard(Modifier.fillMaxWidth(), onClick = onOpen) {
        Column(Modifier.padding(TratyTheme.spacing.md), verticalArrangement = Arrangement.spacedBy(TratyTheme.spacing.sm)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TratyIllustrationBadge(resource.illustration, size = 44.dp)
                Spacer(Modifier.width(TratyTheme.spacing.sm))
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
            val latest = series.mapNotNull { reg -> reg.points.maxByOrNull { it.measuredAt }?.let { reg to it } }
            if (latest.isEmpty()) HousingHint("Нет показаний · откройте счётчик для ввода")
            else {
                HorizontalDivider(color = TratyTheme.colors.borderSubtle)
                latest.forEach { (reg, point) ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(registerTitle(reg.code), style = TratyTheme.typography.labelMedium, color = TratyTheme.colors.onSurfaceVariant)
                            Text(HousingDates.format(point.measuredAt), style = TratyTheme.typography.bodySmall, color = TratyTheme.colors.onSurfaceVariant)
                        }
                        HousingValue(ReadingValues.format(point.valueMilli), resource.unit, modifier = Modifier.weight(1f))
                    }
                }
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
    val activeSeries = snapshot.series(active.map { it.id }.toSet())
    val allSeries = snapshot.series(meters.map { it.id }.toSet())
    val monthResult = remember(allSeries, month) {
        val from = ReadingDates.encode(month.atDay(1))
        val to = ReadingDates.encode(month.plusMonths(1).atDay(1))
        runCatching { ConsumptionPeriod.calculate(allSeries, from, to) }.getOrNull()
    }
    val comparison = remember(activeSeries) { ConsumptionGroups.lastComparison(activeSeries) }
    TratyCard(Modifier.fillMaxWidth(), onClick = onOpen) {
        Column(Modifier.padding(TratyTheme.spacing.md), verticalArrangement = Arrangement.spacedBy(TratyTheme.spacing.sm)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TratyIllustrationBadge(resource.illustration, size = 32.dp)
                Spacer(Modifier.width(TratyTheme.spacing.sm))
                Text(resource.title, modifier = Modifier.weight(1f), style = TratyTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Icon(Icons.Filled.ChevronRight, null, tint = TratyTheme.colors.onSurfaceVariant)
            }
            when {
                monthResult != null -> {
                    HousingValue(ReadingValues.format(monthResult.milli), resource.unit, large = true)
                    val label = if (monthResult.estimated) "Оценка за выбранный месяц" else "Расход за выбранный месяц"
                    HousingStatusBadge(label, if (monthResult.complete) HousingBadgeTone.POSITIVE else HousingBadgeTone.NEUTRAL)
                }
                comparison != null -> {
                    HousingValue(ReadingValues.format(comparison.current.milli), resource.unit, large = true)
                    HousingHint("${HousingDates.format(comparison.current.from)} — ${HousingDates.format(comparison.current.to)}")
                }
                else -> HousingHint("Для расчёта за месяц нужны два замера")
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
