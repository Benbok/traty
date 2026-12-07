package ru.my.traty.ui.apartments

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import ru.my.traty.data.apartments.ReadingValues
import ru.my.traty.data.apartments.UtilityTrendPeriod
import ru.my.traty.data.apartments.UtilityTrendPoint
import ru.my.traty.data.apartments.summarizeUtilityTrendPeriod
import ru.my.traty.ui.RU
import ru.my.traty.ui.designsystem.components.TratyCard
import ru.my.traty.ui.designsystem.components.TratyTextButton
import ru.my.traty.ui.designsystem.components.TratyTonalCard
import ru.my.traty.ui.designsystem.theme.TratyTheme
import ru.my.traty.ui.formatRub
import ru.my.traty.ui.stats.ModeChip
import java.text.NumberFormat
import java.time.YearMonth

private enum class UtilityChartMetric(val title: String, val chipTitle: String, val description: String) {
    AMOUNT("Начислено", "Начислено", "График начислений по месяцам"),
    CONSUMPTION("Расход", "Расход", "График расхода по месяцам"),
    UNIT_PRICE("Цена за единицу", "Цена / ед.", "График цены за единицу по месяцам"),
    ;

    fun value(point: UtilityTrendPoint): Long? = when (this) {
        AMOUNT -> point.amountKopecks
        CONSUMPTION -> point.consumptionMilli
        UNIT_PRICE -> point.unitPriceKopecks
    }

    fun displayValue(value: Long, unit: String?): String = when (this) {
        AMOUNT -> formatRub(value)
        CONSUMPTION -> "${ReadingValues.format(value)} ${unit.orEmpty()}"
        UNIT_PRICE -> "${formatRub(value)}/${unit.orEmpty()}"
    }

    fun scale(value: Long): Double = value.toDouble() / if (this == CONSUMPTION) 1_000 else 100
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun UtilityTrendPeriodChart(points: List<UtilityTrendPoint>) {
    val defaultEnd = points.maxOfOrNull { it.month }?.let(::utilityYearMonth) ?: YearMonth.now()
    val defaultStart = defaultEnd.minusMonths(5).coerceAtLeast(YearMonth.of(1, 1))
    var from by rememberSaveable { mutableIntStateOf(defaultStart.utilityKey()) }
    var to by rememberSaveable { mutableIntStateOf(defaultEnd.utilityKey()) }
    var pickingStart by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var metric by rememberSaveable { mutableStateOf(UtilityChartMetric.AMOUNT) }
    val hasResource = points.any { it.resource != null }
    val active = if (hasResource) metric else UtilityChartMetric.AMOUNT
    val period = remember(points, from, to) { summarizeUtilityTrendPeriod(points, from, to) }

    Column(verticalArrangement = Arrangement.spacedBy(TratyTheme.spacing.sm)) {
        TratyCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(TratyTheme.spacing.md), verticalArrangement = Arrangement.spacedBy(TratyTheme.spacing.sm)) {
                Text("Динамика по месяцам", style = TratyTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(TratyTheme.spacing.xs),
                    verticalArrangement = Arrangement.spacedBy(TratyTheme.spacing.xs),
                ) {
                    ChartPeriodPill("С ${HousingDates.formatMonth(from)}") { pickingStart = true }
                    ChartPeriodPill("По ${HousingDates.formatMonth(to)}") { pickingStart = false }
                    if (from != defaultStart.utilityKey() || to != defaultEnd.utilityKey()) {
                        TratyTextButton(onClick = {
                            from = defaultStart.utilityKey()
                            to = defaultEnd.utilityKey()
                        }) { Text("6 мес.") }
                    }
                }
                if (hasResource) FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(TratyTheme.spacing.xs),
                    verticalArrangement = Arrangement.spacedBy(TratyTheme.spacing.xs),
                ) {
                    UtilityChartMetric.entries.forEach { option ->
                        ModeChip(option.chipTitle, selected = active == option) { metric = option }
                    }
                }
                when {
                    from > to -> HousingHint("Начальный месяц должен быть не позже конечного.")
                    period.points.isEmpty() -> HousingHint("За этот период начислений нет.")
                    else -> UtilityTrendGraph(period, active, from, to)
                }
            }
        }
        if (period.points.isNotEmpty()) UtilityTrendPeriodTotals(period)
    }

    pickingStart?.let { start ->
        SubmissionMonthPicker(
            initial = utilityYearMonth(if (start) from else to),
            onPick = {
                if (start) from = it.utilityKey() else to = it.utilityKey()
                pickingStart = null
            },
            onDismiss = { pickingStart = null },
            title = if (start) "Выберите начальный месяц" else "Выберите конечный месяц",
        )
    }
}

@Composable
private fun ChartPeriodPill(text: String, onClick: () -> Unit) {
    Surface(
        shape = TratyTheme.shapes.small,
        color = TratyTheme.colors.surfaceContainer,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(TratyTheme.shapes.small)
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = TratyTheme.spacing.md, vertical = TratyTheme.spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TratyTheme.spacing.xs),
        ) {
            Icon(
                imageVector = Icons.Filled.CalendarMonth,
                contentDescription = null,
                tint = TratyTheme.colors.primary,
                modifier = Modifier.size(TratyTheme.spacing.lg),
            )
            Text(
                text = text,
                style = TratyTheme.typography.labelLarge,
                color = TratyTheme.colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun UtilityTrendGraph(period: UtilityTrendPeriod, metric: UtilityChartMetric, from: Int, to: Int) {
    val values = remember(period, metric) {
        period.points.mapNotNull { point -> metric.value(point)?.let { point.month to it } }
    }
    if (values.isEmpty()) {
        HousingHint(
            if (metric == UtilityChartMetric.CONSUMPTION) "За этот период не хватает показаний."
            else "Нужен месяц с начислением и ненулевым расходом.",
        )
        return
    }

    val samples = remember(values, metric) {
        values.mapIndexed { index, (month, value) ->
            val position = monthPosition(month)
            val connected = index > 0 && monthPosition(values[index - 1].first) == position - 1
            HousingTrendSample(position, metric.scale(value), connected)
        }
    }
    var selectedMonth by rememberSaveable { mutableStateOf<Long?>(null) }
    val selected = samples.firstOrNull { it.x == selectedMonth } ?: samples.last()
    val (month, value) = values[samples.indexOf(selected)]
    val formatter = remember(metric) {
        NumberFormat.getNumberInstance(RU).apply {
            maximumFractionDigits = if (metric == UtilityChartMetric.CONSUMPTION) 3 else 2
        }
    }
    HousingTrendPlot(
        samples = samples,
        range = monthPosition(from)..monthPosition(to),
        selected = selected.x,
        description = metric.description,
        label = formatter::format,
        onSelect = { selectedMonth = it },
        previousAction = "Предыдущий месяц с данными",
        nextAction = "Следующий месяц с данными",
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(HousingDates.formatMonth(from), style = TratyTheme.typography.labelSmall, color = TratyTheme.colors.onSurfaceVariant)
        if (from != to) Text(HousingDates.formatMonth(to), style = TratyTheme.typography.labelSmall, color = TratyTheme.colors.onSurfaceVariant)
    }
    TratyTonalCard(modifier = Modifier.fillMaxWidth(), shape = TratyTheme.shapes.small) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = TratyTheme.spacing.md, vertical = TratyTheme.spacing.sm),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(TratyTheme.spacing.xxs)) {
                Text(trendMonthLabel(month), style = TratyTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(metric.title, style = TratyTheme.typography.labelMedium, color = TratyTheme.colors.onSurfaceVariant)
            }
            Text(
                text = metric.displayValue(value, period.resource?.unit),
                style = TratyTheme.typography.largeAmount.copy(fontFeatureSettings = "tnum"),
                color = TratyTheme.colors.primary,
            )
        }
    }
}

@Composable
private fun UtilityTrendPeriodTotals(period: UtilityTrendPeriod) {
    val unit = period.resource?.unit
    TratyCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(TratyTheme.spacing.md), verticalArrangement = Arrangement.spacedBy(TratyTheme.spacing.sm)) {
            Text("За выбранный период", style = TratyTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            if (unit != null && period.unitPriceKopecks != null) {
                TratyTonalCard(modifier = Modifier.fillMaxWidth(), shape = TratyTheme.shapes.small) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = TratyTheme.spacing.md, vertical = TratyTheme.spacing.sm),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Средняя цена", style = TratyTheme.typography.labelLarge, color = TratyTheme.colors.onSurfaceVariant)
                        Text(
                            text = "${formatRub(period.unitPriceKopecks)}/$unit",
                            style = TratyTheme.typography.mediumAmount.copy(fontFeatureSettings = "tnum"),
                            color = TratyTheme.colors.primary,
                        )
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(TratyTheme.spacing.sm)) {
                period.totalAmountKopecks?.let {
                    UtilityTrendMetric("Начислено", formatRub(it), Modifier.weight(1f))
                }
                if (unit != null) {
                    period.consumptionMilli?.let {
                        UtilityTrendMetric("Расход", "${ReadingValues.format(it)} $unit", Modifier.weight(1f))
                    }
                }
            }
            if (period.hasOverlappingReadings) {
                HousingHint("Периоды показаний пересекаются. Уточните даты в «Сверке», чтобы посчитать общий расход и цену.")
            } else if (unit != null && period.measuredMonths < period.points.size) {
                HousingHint(
                    if (period.measuredMonths == 0) "За этот период не хватает показаний для расчёта цены."
                    else "Расход и цена рассчитаны по ${period.measuredMonths} из ${period.points.size} месяцев с начислениями.",
                )
            }
            if (unit != null && period.points.size > 1 && period.priceChange == null && period.measuredMonths > 0) {
                HousingHint("Недостаточно данных для сравнения цены за единицу.")
            }
            period.priceChange?.let { change ->
                HorizontalDivider(color = TratyTheme.colors.borderSubtle)
                val percent = change.percent
                val sign = if (percent.signum() > 0) "+" else ""
                val text = "$sign${percent.toPlainString().replace('.', ',')} %"
                val tone = when {
                    percent.signum() > 0 -> HousingBadgeTone.WARNING
                    percent.signum() < 0 -> HousingBadgeTone.POSITIVE
                    else -> HousingBadgeTone.NEUTRAL
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(TratyTheme.spacing.xxs)) {
                        Text("Изменение цены", style = TratyTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
                        Text(
                            text = "${trendMonthLabel(change.fromMonth)} → ${trendMonthLabel(change.toMonth)}",
                            style = TratyTheme.typography.bodySmall,
                            color = TratyTheme.colors.onSurfaceVariant,
                        )
                    }
                    HousingStatusBadge(text, tone)
                }
            }
        }
    }
}

internal fun utilityYearMonth(month: Int): YearMonth = YearMonth.of(month / 100, month % 100)

private fun monthPosition(month: Int): Long = (month / 100L) * 12 + (month % 100)
