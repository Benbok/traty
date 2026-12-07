package ru.my.traty.ui.apartments

import androidx.compose.runtime.Composable
import ru.my.traty.data.apartments.UtilityCycle
import ru.my.traty.data.apartments.UtilityMeterReading
import java.time.LocalDate
import java.time.YearMonth

internal fun YearMonth.utilityKey(): Int = year * 100 + monthValue

internal data class MeterSubmissionCycleStatus(
    val text: String,
    val tone: HousingBadgeTone,
    val needsAttention: Boolean,
)

internal fun meterSubmissionSummary(
    meters: List<UtilityMeterReading>,
    month: YearMonth = YearMonth.now(),
    today: LocalDate = LocalDate.now(),
): MeterSubmissionCycleStatus? {
    if (meters.isEmpty()) return null
    val missing = meters.count { it.missingCodes.isNotEmpty() }
    if (missing == 0) {
        return MeterSubmissionCycleStatus("Показания: все переданы", HousingBadgeTone.POSITIVE, needsAttention = false)
    }
    val currentMonth = YearMonth.from(today)
    return when {
        month.isBefore(currentMonth) -> MeterSubmissionCycleStatus(
            text = "Не передано: $missing из ${meters.size}",
            tone = HousingBadgeTone.WARNING,
            needsAttention = true,
        )
        month.isAfter(currentMonth) -> MeterSubmissionCycleStatus(
            text = "Будущий месяц",
            tone = HousingBadgeTone.NEUTRAL,
            needsAttention = false,
        )
        today.dayOfMonth < UtilityCycle.METER_REMINDER_START_DAY -> {
            val text = if (missing == meters.size) {
                "Сдача с ${UtilityCycle.METER_REMINDER_START_DAY} числа"
            } else {
                "Передано ${meters.size - missing} из ${meters.size} · с ${UtilityCycle.METER_REMINDER_START_DAY} числа"
            }
            MeterSubmissionCycleStatus(text, HousingBadgeTone.NEUTRAL, needsAttention = false)
        }
        else -> MeterSubmissionCycleStatus(
            text = "Передать показания: $missing из ${meters.size}",
            tone = HousingBadgeTone.WARNING,
            needsAttention = true,
        )
    }
}

@Composable
internal fun HousingSubmissionOverview(meters: List<UtilityMeterReading>) {
    val status = meterSubmissionSummary(meters) ?: return
    HousingStatusBadge(text = status.text, tone = status.tone)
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
