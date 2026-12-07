package ru.my.traty.ui.apartments

import androidx.compose.runtime.Composable
import ru.my.traty.data.apartments.UtilityMeterReading
import java.time.YearMonth

internal fun YearMonth.utilityKey(): Int = year * 100 + monthValue

internal fun meterSubmissionSummary(meters: List<UtilityMeterReading>): Pair<String, Boolean>? {
    if (meters.isEmpty()) return null
    val missing = meters.count { it.missingCodes.isNotEmpty() }
    return if (missing == 0) "Показания: все переданы" to false
    else "Передать показания: $missing из ${meters.size}" to true
}

@Composable
internal fun HousingSubmissionOverview(meters: List<UtilityMeterReading>) {
    val (text, missing) = meterSubmissionSummary(meters) ?: return
    HousingStatusBadge(
        text = text,
        tone = if (missing) HousingBadgeTone.WARNING else HousingBadgeTone.POSITIVE,
    )
}

@Composable
internal fun MeterSubmissionStatus(meter: UtilityMeterReading) {
    val missing = meter.missingCodes
    val text = when {
        missing.isEmpty() -> "Передано за месяц"
        missing.size == meter.values.size -> "Не передано"
        else -> "Не передано · " + missing.joinToString(", ") { it.replace('T', 'Т') }
    }
    HousingStatusBadge(
        text = text,
        tone = if (missing.isNotEmpty()) HousingBadgeTone.WARNING else HousingBadgeTone.POSITIVE,
    )
}
