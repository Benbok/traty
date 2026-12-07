package ru.my.traty.ui.apartments

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import ru.my.traty.data.apartments.Meter
import ru.my.traty.data.apartments.ReadingValues
import ru.my.traty.data.apartments.UtilityTrendInterval
import ru.my.traty.data.apartments.UtilityTrendPoint
import ru.my.traty.data.apartments.summarizeUtilityTrendPeriod
import ru.my.traty.ui.designsystem.components.TratyCard
import ru.my.traty.ui.designsystem.components.TratyTextButton
import ru.my.traty.ui.designsystem.components.TratyTonalCard
import ru.my.traty.ui.designsystem.theme.TratyTheme
import ru.my.traty.ui.formatRub
import ru.my.traty.ui.formatRubSigned
import ru.my.traty.ui.pluralRu
import kotlin.math.abs

@Composable
internal fun UtilityTrendMeters(labels: List<String>, hasMeters: Boolean, busy: Boolean, onChoose: () -> Unit) {
    val clickable = hasMeters && !busy
    TratyTonalCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = if (clickable) onChoose else null,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(TratyTheme.spacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TratyTheme.spacing.md),
        ) {
            Surface(
                modifier = Modifier.size(TratyTheme.spacing.xxxl + TratyTheme.spacing.sm),
                shape = TratyTheme.shapes.medium,
                color = if (labels.isEmpty()) TratyTheme.colors.primaryContainer else TratyTheme.colors.surface,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.Speed,
                        contentDescription = null,
                        tint = TratyTheme.colors.primary,
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(TratyTheme.spacing.xxs),
            ) {
                Text(
                    text = if (labels.isEmpty()) "Привязать счётчики" else "Счётчики · ${labels.size}",
                    style = TratyTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = TratyTheme.colors.onSurface,
                )
                Text(
                    text = if (labels.isEmpty()) "Чтобы считать расход и цену за единицу" else labels.joinToString(", "),
                    style = TratyTheme.typography.bodySmall,
                    color = TratyTheme.colors.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (hasMeters) {
                Icon(
                    imageVector = if (labels.isEmpty()) Icons.Filled.ChevronRight else Icons.Filled.Edit,
                    contentDescription = if (labels.isEmpty()) "Привязать счётчики" else "Изменить счётчики",
                    tint = TratyTheme.colors.onSurfaceVariant,
                    modifier = Modifier.size(TratyTheme.spacing.xl),
                )
            }
        }
    }
}

@Composable
internal fun UtilityTrendSummaryBanner(points: List<UtilityTrendPoint>) {
    val period = remember(points) {
        summarizeUtilityTrendPeriod(points, points.minOf { it.month }, points.maxOf { it.month })
    }
    val total = period.totalAmountKopecks ?: 0L
    val unit = period.resource?.unit
    val unitPrice = period.unitPriceKopecks
    val countLabel = "${points.size} ${pluralRu(points.size.toLong(), "месяц", "месяца", "месяцев")}"

    TratyCard(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(TratyTheme.spacing.md),
            horizontalArrangement = Arrangement.spacedBy(TratyTheme.spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(TratyTheme.spacing.xxs),
            ) {
                Text(
                    text = if (unitPrice != null && unit != null) "Средняя цена" else "Всего начислено",
                    style = TratyTheme.typography.labelMedium,
                    color = TratyTheme.colors.onSurfaceVariant,
                )
                Text(
                    text = if (unitPrice != null && unit != null) "${formatRub(unitPrice)}/$unit" else formatRub(total),
                    style = TratyTheme.typography.largeAmount.copy(fontFeatureSettings = "tnum"),
                    color = if (unitPrice != null && unit != null) TratyTheme.colors.primary else TratyTheme.colors.onSurface,
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(TratyTheme.spacing.xxs),
            ) {
                Text(
                    text = if (unitPrice != null) "Всего за $countLabel" else "Среднее за $countLabel",
                    style = TratyTheme.typography.labelMedium,
                    color = TratyTheme.colors.onSurfaceVariant,
                    textAlign = TextAlign.End,
                )
                Text(
                    text = if (unitPrice != null) formatRub(total) else formatRub(total / points.size.coerceAtLeast(1)),
                    style = TratyTheme.typography.mediumAmount.copy(fontFeatureSettings = "tnum"),
                    color = TratyTheme.colors.onSurface,
                    textAlign = TextAlign.End,
                )
                if (unitPrice != null && unit != null && period.consumptionMilli != null) {
                    Text(
                        text = "${ReadingValues.format(period.consumptionMilli)} $unit",
                        style = TratyTheme.typography.labelSmall,
                        color = TratyTheme.colors.onSurfaceVariant,
                        textAlign = TextAlign.End,
                    )
                }
            }
        }
    }
}

@Composable
internal fun UtilityTrendMonthCard(
    point: UtilityTrendPoint,
    meters: Map<Long, Meter>,
    busy: Boolean,
    onEdit: () -> Unit,
) {
    var readingsExpanded by rememberSaveable(point.month) { mutableStateOf(false) }
    TratyCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(TratyTheme.spacing.md), verticalArrangement = Arrangement.spacedBy(TratyTheme.spacing.sm)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = trendMonthLabel(point.month),
                    style = TratyTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                point.changeKopecks?.let { UtilityTrendDeltaBadge(it) }
            }
            Text(
                text = formatRub(point.amountKopecks),
                style = TratyTheme.typography.largeAmount.copy(fontFeatureSettings = "tnum"),
                color = TratyTheme.colors.onSurface,
                modifier = Modifier.clearAndSetSemantics { contentDescription = "Начислено: ${formatRub(point.amountKopecks)}" },
            )
            point.unit?.let { unit ->
                HorizontalDivider(color = TratyTheme.colors.borderSubtle)
                UtilityTrendMetrics(point, unit)
                UtilityTrendMonthActions(
                    intervalCount = point.intervals.size,
                    readingsExpanded = readingsExpanded,
                    busy = busy,
                    onEdit = onEdit,
                    onToggleReadings = { readingsExpanded = !readingsExpanded },
                )
                AnimatedVisibility(visible = readingsExpanded && point.intervals.isNotEmpty()) {
                    UtilityTrendReadings(point, meters, unit)
                }
            }
        }
    }
}

@Composable
private fun UtilityTrendDeltaBadge(delta: Long) {
    val (text, tone) = when {
        delta == 0L -> "= к пред." to HousingBadgeTone.NEUTRAL
        delta > 0L -> formatRubSigned(delta) to HousingBadgeTone.WARNING
        else -> formatRubSigned(delta) to HousingBadgeTone.POSITIVE
    }
    HousingStatusBadge(text, tone)
}

@Composable
private fun UtilityTrendMonthActions(
    intervalCount: Int,
    readingsExpanded: Boolean,
    busy: Boolean,
    onEdit: () -> Unit,
    onToggleReadings: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(TratyTheme.spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TratyTextButton(onClick = onEdit, enabled = !busy) {
            Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(TratyTheme.spacing.lg))
            Spacer(Modifier.width(TratyTheme.spacing.xs))
            Text("Сверка")
        }
        if (intervalCount > 0) {
            TratyTextButton(
                onClick = onToggleReadings,
                modifier = Modifier.semantics { stateDescription = if (readingsExpanded) "Развёрнуто" else "Свёрнуто" },
            ) {
                Text("Показания ($intervalCount)")
                Icon(
                    if (readingsExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = null,
                )
            }
        }
    }
}

@Composable
private fun UtilityTrendMetrics(point: UtilityTrendPoint, unit: String) {
    val volume = point.consumptionMilli
    val billed = point.billedVolumeMilli
    val unitPrice = point.unitPriceKopecks

    if (volume == null && billed == null) {
        HousingHint("За этот период не хватает показаний")
    }
    if (unitPrice != null) {
        TratyTonalCard(modifier = Modifier.fillMaxWidth(), shape = TratyTheme.shapes.small) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = TratyTheme.spacing.md, vertical = TratyTheme.spacing.sm),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Цена за единицу", style = TratyTheme.typography.labelLarge, color = TratyTheme.colors.onSurfaceVariant)
                Text(
                    text = "${formatRub(unitPrice)}/$unit",
                    style = TratyTheme.typography.mediumAmount.copy(fontFeatureSettings = "tnum"),
                    color = TratyTheme.colors.primary,
                )
            }
        }
    }
    if (volume != null || billed != null) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(TratyTheme.spacing.sm)) {
            volume?.let { UtilityTrendMetric("По счётчикам", "${ReadingValues.format(it)} $unit", Modifier.weight(1f)) }
            billed?.let { UtilityTrendMetric("В квитанции", "${ReadingValues.format(it)} $unit", Modifier.weight(1f)) }
        }
    }
    UtilityTrendMetricBadges(point, volume, billed, unit)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UtilityTrendMetricBadges(
    point: UtilityTrendPoint,
    volume: Long?,
    billed: Long?,
    unit: String,
) {
    val hasDiff = billed != null && volume != null
    val wrongResource = point.input?.billedVolumeMilli != null && billed == null
    val mixedPeriods = point.intervals.map { it.from to it.to }.distinct().size > 1
    if (!hasDiff && !wrongResource && !mixedPeriods) return

    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(TratyTheme.spacing.xs),
        verticalArrangement = Arrangement.spacedBy(TratyTheme.spacing.xs),
    ) {
        if (billed != null && volume != null) {
            if (billed == volume) {
                HousingStatusBadge("Сходится с квитанцией", HousingBadgeTone.POSITIVE)
            } else {
                val diff = volume - billed
                val sign = if (diff > 0L) "+" else "−"
                HousingStatusBadge("Расхождение: $sign${ReadingValues.format(abs(diff))} $unit", HousingBadgeTone.WARNING)
            }
        }
        if (wrongResource) HousingStatusBadge("Уточните ресурс в сверке", HousingBadgeTone.NEUTRAL)
        if (mixedPeriods) HousingStatusBadge("Разные периоды счётчиков", HousingBadgeTone.NEUTRAL)
    }
}

@Composable
internal fun UtilityTrendMetric(label: String, value: String, modifier: Modifier = Modifier) {
    TratyTonalCard(
        modifier = modifier.semantics(mergeDescendants = true) {},
        shape = TratyTheme.shapes.small,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = TratyTheme.spacing.md, vertical = TratyTheme.spacing.sm),
            verticalArrangement = Arrangement.spacedBy(TratyTheme.spacing.xxs),
        ) {
            Text(label, style = TratyTheme.typography.labelMedium, color = TratyTheme.colors.onSurfaceVariant)
            Text(
                value,
                style = TratyTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.SemiBold,
                color = TratyTheme.colors.onSurface,
            )
        }
    }
}

@Composable
private fun UtilityTrendReadings(point: UtilityTrendPoint, meters: Map<Long, Meter>, unit: String) {
    TratyTonalCard(modifier = Modifier.fillMaxWidth(), shape = TratyTheme.shapes.small) {
        Column(
            modifier = Modifier.padding(TratyTheme.spacing.md),
            verticalArrangement = Arrangement.spacedBy(TratyTheme.spacing.sm),
        ) {
            Text(
                text = "Цена за единицу = начисление ÷ расход",
                style = TratyTheme.typography.labelSmall,
                color = TratyTheme.colors.onSurfaceVariant,
            )
            point.intervals.forEachIndexed { index, interval ->
                if (index > 0) HorizontalDivider(color = TratyTheme.colors.border)
                UtilityTrendIntervalRow(interval, meters[interval.meterId], unit)
            }
        }
    }
}

@Composable
private fun UtilityTrendIntervalRow(interval: UtilityTrendInterval, meter: Meter?, unit: String) {
    Column(
        modifier = Modifier.semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(TratyTheme.spacing.xxs),
    ) {
        val label = meter?.let { utilityTrendMeterLabel(it, interval.registerCode) } ?: "Счётчик"
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = TratyTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "${ReadingValues.format(interval.milli)} $unit",
                style = TratyTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                color = TratyTheme.colors.primary,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Text(
            text = "${HousingDates.format(interval.from)} – ${HousingDates.format(interval.to)}",
            style = TratyTheme.typography.bodySmall,
            color = TratyTheme.colors.onSurfaceVariant,
        )
        Text(
            text = "${ReadingValues.format(interval.startMilli)} → ${ReadingValues.format(interval.endMilli)} $unit",
            style = TratyTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
            color = TratyTheme.colors.onSurfaceVariant,
        )
        if (interval.fromSubmission) {
            Text(
                text = "Конечный замер передан за этот месяц",
                style = TratyTheme.typography.labelSmall,
                color = TratyTheme.colors.primary,
            )
        }
    }
}
