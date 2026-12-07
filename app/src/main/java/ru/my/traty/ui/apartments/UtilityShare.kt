package ru.my.traty.ui.apartments

import android.content.ActivityNotFoundException
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import ru.my.traty.data.apartments.Meter
import ru.my.traty.data.apartments.ReadingValues
import ru.my.traty.data.apartments.ResourceType
import ru.my.traty.data.apartments.UtilityBillDetails
import ru.my.traty.data.apartments.UtilityMeterReading
import ru.my.traty.data.apartments.UtilityRegisterReading
import ru.my.traty.ui.RU
import ru.my.traty.ui.designsystem.components.TratyTextButton
import ru.my.traty.ui.designsystem.theme.TratyTheme
import ru.my.traty.ui.formatMonth
import ru.my.traty.ui.formatRub
import java.math.BigDecimal
import java.text.NumberFormat
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

internal fun utilityShareText(
    apartmentName: String,
    month: YearMonth,
    meters: List<UtilityMeterReading>,
    bills: List<UtilityBillDetails>,
): String = buildString {
    appendLine("$apartmentName · ${formatMonth(month)}")
    appendLine()
    appendLine("Переданные показания")
    if (meters.isEmpty()) appendLine("За этот месяц нет данных по счётчикам")
    meters.forEach { meter ->
        appendLine(meterTitle(meter.meter))
        meter.values.forEach { appendLine("• ${utilityReadingText(meter.meter, it)}") }
    }
    appendLine()
    appendLine("Начисления")
    if (bills.isEmpty()) appendLine("Квитанции за этот месяц не внесены")
    bills.forEach { bill ->
        appendLine(bill.bill.title)
        bill.charges.forEach { appendLine("• ${it.name} · ${formatRub(it.amountKopecks)}") }
        appendLine("Итого · ${formatRub(bill.totalKopecks)}")
        appendLine(utilityPaymentLabel(bill))
        appendLine()
    }
    if (bills.isNotEmpty()) {
        appendLine("Начислено за месяц · ${formatUtilityTotal(bills)}")
        append("Оплачено · ${formatUtilityTotal(bills, payments = true)}")
    }
}.trimEnd()

internal fun meterTitle(meter: Meter): String {
    val resource = ResourceType.valueOf(meter.resource).title
    return if (meter.name.isBlank() || meter.name == resource) resource else "$resource · ${meter.name}"
}

internal fun utilityReadingText(meter: Meter, value: UtilityRegisterReading): String {
    val tariff = if (value.code == "TOTAL") "" else "${value.code.replace('T', 'Т')} · "
    val reading = value.reading ?: return "${tariff}Нет отметки о передаче"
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

internal fun formatUtilityTotal(bills: List<UtilityBillDetails>, payments: Boolean = false): String {
    val total = bills.sumOf {
        BigDecimal.valueOf(if (payments) it.payment?.amountKopecks ?: 0L else it.totalKopecks, 2)
    }
    return NumberFormat.getNumberInstance(RU).apply { maximumFractionDigits = 2 }.format(total) + " ₽"
}

@Composable
internal fun UtilityShareDialog(text: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = TratyTheme.colors.surface,
        title = { Text("Сводка для отправки") },
        text = { Text(text, modifier = Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = {
            TratyTextButton(onClick = {
                val intent = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                try {
                    context.startActivity(Intent.createChooser(intent, null))
                } catch (_: ActivityNotFoundException) {
                    Toast.makeText(context, "Нет приложения для отправки", Toast.LENGTH_SHORT).show()
                }
            }) { Text("Поделиться") }
        },
        dismissButton = { TratyTextButton(onClick = onDismiss) { Text("Закрыть") } },
    )
}
