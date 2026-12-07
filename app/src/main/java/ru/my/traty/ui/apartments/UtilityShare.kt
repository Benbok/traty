package ru.my.traty.ui.apartments

import ru.my.traty.data.apartments.ApartmentSnapshot
import ru.my.traty.data.apartments.Meter
import ru.my.traty.data.apartments.MeterMonthSource
import ru.my.traty.data.apartments.ReadingValues
import ru.my.traty.data.apartments.ResourceType
import ru.my.traty.data.apartments.TenantShareItem
import ru.my.traty.data.apartments.UtilityBillDetails
import ru.my.traty.data.apartments.UtilityMeterReading
import ru.my.traty.data.apartments.UtilityRegisterReading
import ru.my.traty.data.apartments.meterMonthSummary
import ru.my.traty.data.apartments.utilityMeterSummary
import ru.my.traty.ui.formatMonth
import ru.my.traty.ui.formatRub
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

internal fun monthMeterReadingsForShare(
    snapshot: ApartmentSnapshot,
    apartmentId: Long,
    month: YearMonth,
): List<UtilityMeterReading> {
    val submissionsByMeter = utilityMeterSummary(snapshot, apartmentId, month.utilityKey())
        .associateBy { it.meter.id }
    return snapshot.meters
        .filter { it.apartmentId == apartmentId }
        .mapNotNull { meter ->
            val submission = submissionsByMeter[meter.id]
            val summary = meterMonthSummary(meter, snapshot, submission, month)
            val values = summary.registers.mapNotNull { reg ->
                val point = reg.reading ?: return@mapNotNull null
                UtilityRegisterReading(
                    code = reg.code,
                    reading = point,
                    submittedAt = reg.submittedAt.takeIf { reg.source == MeterMonthSource.SUBMITTED },
                )
            }
            if (values.isEmpty()) null else UtilityMeterReading(meter, values)
        }
}

internal fun utilityShareText(
    month: YearMonth,
    meters: List<UtilityMeterReading>,
    items: List<TenantShareItem>,
    includeMeters: Boolean = true,
): String = buildString {
    appendLine("Аренда · ${formatMonth(month)}")

    val nonEmptyMeters = meters.filter { meter -> meter.values.any { it.reading != null } }
    if (includeMeters && nonEmptyMeters.isNotEmpty()) {
        appendLine()
        appendLine("Показания счётчиков")
        nonEmptyMeters.forEach { meter ->
            appendLine(meterTitle(meter.meter))
            meter.values.forEach { reg ->
                if (reg.reading != null) appendLine("• ${utilityReadingText(meter.meter, reg)}")
            }
        }
    }

    appendLine()
    appendLine("Начисления для оплаты")
    val selected = items.filter { it.included }
    if (selected.isEmpty()) {
        appendLine("Пункты начислений не выбраны")
    } else {
        selected.forEach { item ->
            if (item.percent >= 100) {
                appendLine("• ${item.title} — ${formatRub(item.tenantAmountKopecks)}")
            } else {
                appendLine(
                    "• ${item.title} (${item.percent}% от ${formatRub(item.fullAmountKopecks)}) — ${formatRub(item.tenantAmountKopecks)}",
                )
            }
        }
        appendLine()
        val total = selected.sumOf { it.tenantAmountKopecks }
        append("Итого к оплате · ${formatRub(total)}")
    }
}.trimEnd()

internal fun meterTitle(meter: Meter): String {
    val resource = ResourceType.valueOf(meter.resource).title
    return if (meter.name.isBlank() || meter.name == resource) resource else "$resource · ${meter.name}"
}

internal fun utilityReadingText(meter: Meter, value: UtilityRegisterReading): String {
    val tariff = if (value.code == "TOTAL") "" else "${value.code.replace('T', 'Т')} · "
    val reading = value.reading ?: return "${tariff}Нет показаний"
    val unit = ResourceType.valueOf(meter.resource).unit
    val submission = value.submittedAt?.let { " · передано ${HousingDates.format(it)}" }.orEmpty()
    return "$tariff${ReadingValues.format(reading.valueMilli)} $unit · замер ${HousingDates.format(reading.measuredAt)}$submission"
}

internal fun utilityPaymentLabel(details: UtilityBillDetails): String {
    val payment = details.payment ?: return if (details.totalKopecks == 0L) "К оплате 0 ₽" else "Не оплачено"
    val date = Instant.ofEpochMilli(payment.timestamp).atZone(ZoneId.systemDefault()).toLocalDate()
    val paid = payment.amountKopecks
    val total = details.totalKopecks
    val label = when {
        paid < total -> "Оплачено частично ${formatRub(paid)} · осталось ${formatRub(total - paid)}"
        paid > total -> "Оплачено ${formatRub(paid)} · переплата ${formatRub(paid - total)}"
        else -> "Оплачено ${formatRub(paid)}"
    }
    return "$label · ${HousingDates.format(date)}"
}
