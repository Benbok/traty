package ru.my.traty.ui.apartments

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import ru.my.traty.data.apartments.Meter
import ru.my.traty.data.apartments.MeterRegister
import ru.my.traty.data.apartments.ReadingDates
import ru.my.traty.data.apartments.ReadingValues
import ru.my.traty.data.apartments.UtilityTrendMonthInput
import ru.my.traty.data.apartments.UtilityTrendPoint
import ru.my.traty.data.apartments.UtilityTrendTarget
import ru.my.traty.data.apartments.trendResource
import ru.my.traty.ui.designsystem.components.TratyIconButton
import ru.my.traty.ui.designsystem.components.TratyTextButton
import ru.my.traty.ui.designsystem.components.TratyTonalCard
import ru.my.traty.ui.designsystem.theme.TratyTheme
import ru.my.traty.ui.home.DatePickerModal
import java.time.LocalDate
import java.time.YearMonth

@Composable
internal fun UtilityTrendMeterDialog(
    meters: List<Meter>,
    registers: List<MeterRegister>,
    linked: Set<Long>,
    vm: UtilityTrendViewModel,
    onDismiss: () -> Unit,
    onSave: (Set<Long>) -> Unit,
) {
    var selection by rememberSaveable { mutableStateOf(linked.toList()) }
    val selectedMeters = registers.filter { it.id in selection }.map { it.meterId }.toSet()
    val compatible = selection.isEmpty() || trendResource(meters.filter { it.id in selectedMeters }) != null
    val registersByMeter = registers.groupBy { it.meterId }
    HousingDialog(
        title = "Счётчики для этой строки",
        error = if (compatible) vm.message else "Выберите счётчики одного ресурса. Холодную и горячую воду можно объединить.",
        busy = vm.busy,
        onDismiss = onDismiss,
        onSave = { onSave(selection.toSet()) },
        saveEnabled = compatible,
    ) {
        HousingHint("Выбор применяется ко всем месяцам. Для истории только по суммам снимите все отметки.")
        meters.sortedBy { it.archived }.forEach { meter ->
            registersByMeter[meter.id].orEmpty().sortedBy { it.code }.forEach { register ->
                TrendRegisterCheckbox(meter, register, register.id in selection, enabled = !vm.busy) {
                    selection = if (it) selection + register.id else selection - register.id
                }
            }
        }
    }
}

@Composable
private fun TrendRegisterCheckbox(
    meter: Meter,
    register: MeterRegister,
    selected: Boolean,
    enabled: Boolean,
    onSelect: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(selected, enabled = enabled, role = Role.Checkbox, onValueChange = onSelect)
            .padding(vertical = TratyTheme.spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = selected, onCheckedChange = null, enabled = enabled)
        Text(utilityTrendMeterLabel(meter, register.code), style = TratyTheme.typography.bodyMedium)
    }
}

@Composable
internal fun UtilityTrendMonthDialog(
    apartmentId: Long,
    target: UtilityTrendTarget,
    point: UtilityTrendPoint,
    vm: UtilityTrendViewModel,
    onDismiss: () -> Unit,
) {
    var fromText by rememberSaveable(point.month) { mutableStateOf(point.input?.from?.let(HousingDates::format).orEmpty()) }
    var toText by rememberSaveable(point.month) { mutableStateOf(point.input?.to?.let(HousingDates::format).orEmpty()) }
    var volumeText by rememberSaveable(point.month) { mutableStateOf(point.billedVolumeMilli?.let(ReadingValues::format).orEmpty()) }
    var editingDate by rememberSaveable(point.month) { mutableStateOf<Boolean?>(null) }
    val from = parseTrendDate(fromText)
    val to = parseTrendDate(toText)
    val volume = ReadingValues.parseMilli(volumeText)
    val autoPeriod = fromText.isBlank() && toText.isBlank()
    val today = LocalDate.now()
    val validPeriod = autoPeriod || (from != null && to != null && from < to && to <= today)
    val validVolume = volumeText.isBlank() || volume != null

    HousingDialog(
        title = "Сверка · ${trendMonthLabel(point.month)}",
        error = vm.message ?: when {
            to?.isAfter(today) == true -> "Конечный замер не может быть в будущем."
            !validPeriod -> "Укажите две даты замеров. Начальный замер должен быть раньше конечного."
            !validVolume -> "Укажите объём с точностью до трёх знаков после запятой."
            else -> null
        },
        busy = vm.busy,
        onDismiss = onDismiss,
        saveEnabled = validPeriod && validVolume,
        onSave = {
            vm.saveMonth(
                UtilityTrendMonthInput(
                    apartmentId, target.billKey, target.chargeKey, point.month,
                    from?.let(ReadingDates::encode), to?.let(ReadingDates::encode), volume,
                    billedResource = point.resource?.name?.takeIf { volume != null },
                ),
                onDismiss,
            )
        },
    ) {
        point.consumptionMilli?.let { consumption ->
            TrendCalculatedReference(consumption, point.unit.orEmpty(), point.intervals)
        }
        HousingHint("Оставьте даты пустыми для автоматического выбора периода.")
        TrendDateField(fromText, "Начальный замер", onPick = { editingDate = true }) { fromText = it }
        TrendDateField(toText, "Конечный замер", onPick = { editingDate = false }) { toText = it }
        if (!autoPeriod) TratyTextButton(onClick = { fromText = ""; toText = "" }, enabled = !vm.busy) {
            Text("Выбирать даты автоматически")
        }
        HousingField(volumeText, "Объём из квитанции, ${point.unit.orEmpty()}") { volumeText = it }
    }
    editingDate?.let { isStart ->
        val month = YearMonth.of(point.month / 100, point.month % 100)
        val suggested = if (isStart) from ?: point.intervals.minOfOrNull { it.from }?.let(ReadingDates::decode) ?: month.atDay(1)
        else to ?: point.intervals.maxOfOrNull { it.to }?.let(ReadingDates::decode) ?: month.atEndOfMonth()
        DatePickerModal(
            initialDate = minOf(suggested, today),
            latestDate = today,
            onDateSelected = { picked ->
                if (isStart) fromText = HousingDates.format(picked) else toText = HousingDates.format(picked)
                editingDate = null
            },
            onDismiss = { editingDate = null },
        )
    }
}

@Composable
private fun TrendCalculatedReference(
    consumptionMilli: Long,
    unit: String,
    intervals: List<ru.my.traty.data.apartments.UtilityTrendInterval>,
) {
    val span = intervals.map { it.from to it.to }.distinct().singleOrNull()
    TratyTonalCard(modifier = Modifier.fillMaxWidth(), shape = TratyTheme.shapes.small) {
        Column(
            modifier = Modifier.padding(TratyTheme.spacing.md),
            verticalArrangement = Arrangement.spacedBy(TratyTheme.spacing.xxs),
        ) {
            Text(
                text = "По счётчикам: ${ReadingValues.format(consumptionMilli)} $unit",
                style = TratyTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = TratyTheme.colors.onSurface,
            )
            if (span != null) {
                Text(
                    text = "Период: ${HousingDates.format(span.first)} – ${HousingDates.format(span.second)}",
                    style = TratyTheme.typography.bodySmall,
                    color = TratyTheme.colors.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun TrendDateField(value: String, label: String, onPick: () -> Unit, onChange: (String) -> Unit) {
    HousingField(value, label, trailingIcon = {
        TratyIconButton(Icons.Filled.DateRange, "Выбрать дату: $label", onPick)
    }, onChange = onChange)
}

private fun parseTrendDate(value: String): LocalDate? =
    value.takeIf { it.isNotBlank() }?.let { runCatching { HousingDates.parse(it) }.getOrNull() }
