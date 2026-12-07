package ru.my.traty.ui.apartments

import androidx.compose.foundation.layout.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import ru.my.traty.data.apartments.ReadingValues
import ru.my.traty.data.apartments.ConsumptionComparison
import ru.my.traty.data.apartments.ConsumptionInterval
import ru.my.traty.data.apartments.ConsumptionTrend
import ru.my.traty.data.apartments.ReadingDates
import ru.my.traty.data.apartments.RegisterSeries
import ru.my.traty.ui.designsystem.components.TratyCard
import ru.my.traty.ui.designsystem.components.TratyTextButton
import ru.my.traty.ui.designsystem.theme.TratyTheme
import ru.my.traty.ui.home.DatePickerModal
import ru.my.traty.ui.stats.ModeChip
import java.time.LocalDate
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MeterConsumptionChart(series: List<RegisterSeries>, unit: String) {
    val today = LocalDate.now()
    val defaultStart = today.minusMonths(6)
    var startMillis by rememberSaveable { mutableStateOf(ReadingDates.encode(defaultStart)) }
    var endMillis by rememberSaveable { mutableStateOf(ReadingDates.encode(today)) }
    var choosingStart by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var registerId by rememberSaveable { mutableStateOf<Long?>(null) }
    val register = series.firstOrNull { it.registerId == registerId } ?: series.firstOrNull()
    val intervals = remember(register, startMillis, endMillis) {
        register?.let { ConsumptionTrend.forPeriod(it.points, startMillis, endMillis) }.orEmpty()
    }

    TratyCard(Modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth().padding(TratyTheme.spacing.md),
            verticalArrangement = Arrangement.spacedBy(TratyTheme.spacing.sm),
        ) {
            Text("Динамика потребления", style = TratyTheme.typography.titleMedium)
            HousingHint("Средний расход за сутки между замерами")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(TratyTheme.spacing.xs)) {
                TratyTextButton(onClick = { choosingStart = true }) {
                    Text("С ${HousingDates.format(startMillis)}")
                }
                TratyTextButton(onClick = { choosingStart = false }) {
                    Text("По ${HousingDates.format(endMillis)}")
                }
            }
            if (startMillis != ReadingDates.encode(defaultStart) || endMillis != ReadingDates.encode(today)) {
                TratyTextButton(onClick = {
                    startMillis = ReadingDates.encode(defaultStart)
                    endMillis = ReadingDates.encode(today)
                }) { Text("Последние 6 месяцев") }
            }
            if (series.size > 1) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(TratyTheme.spacing.xs)) {
                    series.forEach { item ->
                        ModeChip(registerTitle(item.code), selected = item == register) {
                            registerId = item.registerId
                        }
                    }
                }
            }
            when {
                startMillis > endMillis -> HousingHint("Дата начала должна быть не позже даты окончания.")
                intervals.isEmpty() -> HousingHint("За этот период нет интервалов расхода. Измените даты или добавьте показания.")
                else -> ConsumptionTrendPlot(intervals, startMillis, endMillis, unit)
            }
        }
    }
    choosingStart?.let { start ->
        DatePickerModal(
            initialDate = ReadingDates.decode(if (start) startMillis else endMillis),
            latestDate = today,
            onDateSelected = {
                if (start) startMillis = ReadingDates.encode(it) else endMillis = ReadingDates.encode(it)
            },
            onDismiss = { choosingStart = null },
        )
    }
}

@Composable
internal fun ConsumptionTrendPlot(intervals: List<ConsumptionInterval>, from: Long, to: Long, unit: String) {
    var selectedDate by rememberSaveable { mutableStateOf<Long?>(null) }
    val selected = intervals.firstOrNull { it.to == selectedDate } ?: intervals.last()
    val index = intervals.indexOf(selected)
    val samples = remember(intervals) {
        intervals.mapIndexed { position, interval ->
            HousingTrendSample(interval.to, interval.daily, intervals.getOrNull(position - 1)?.to == interval.from)
        }
    }
    HousingTrendPlot(
        samples = samples,
        range = from..to,
        selected = selected.to,
        description = "График среднего расхода за сутки",
        label = ::dailyText,
        onSelect = { selectedDate = it },
        minimumScale = 0.003,
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(HousingDates.format(from), style = TratyTheme.typography.labelSmall)
        if (from != to) Text(HousingDates.format(to), style = TratyTheme.typography.labelSmall)
    }

    HorizontalDivider(color = TratyTheme.colors.borderSubtle)
    Text(
        "${dailyText(selected.daily)} $unit/сутки",
        style = TratyTheme.typography.titleMedium,
        color = TratyTheme.colors.primary,
    )
    HousingHint("${HousingDates.format(selected.from)} — ${HousingDates.format(selected.to)}")
    HousingHint("Всего ${ReadingValues.format(selected.milli)} $unit за ${selected.days} дн.")
    val previous = intervals.getOrNull(index - 1)
    if (previous != null && previous.to == selected.from) {
        ConsumptionComparison(previous, selected).dailyChangePercent?.let { percent ->
            val difference = String.format(Locale.forLanguageTag("ru"), "%+.1f", percent)
            HousingHint("$difference % к предыдущему интервалу")
        }
    }
}

private fun dailyText(value: Double): String =
    String.format(Locale.forLanguageTag("ru"), "%.3f", value).trimEnd('0').trimEnd(',')
