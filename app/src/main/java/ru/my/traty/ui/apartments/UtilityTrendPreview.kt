package ru.my.traty.ui.apartments

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import ru.my.traty.data.apartments.Meter
import ru.my.traty.data.apartments.MeterRegister
import ru.my.traty.data.apartments.ReadingDates
import ru.my.traty.data.apartments.ResourceType
import ru.my.traty.data.apartments.UtilityTrendInterval
import ru.my.traty.data.apartments.UtilityTrendMonthInput
import ru.my.traty.data.apartments.UtilityTrendPoint
import ru.my.traty.data.apartments.UtilityTrendTarget
import ru.my.traty.ui.designsystem.theme.TratyTheme
import java.time.LocalDate

@Preview(name = "Телефон, крупный шрифт", widthDp = 360, heightDp = 860, fontScale = 1.3f)
@Composable
private fun UtilityTrendPhonePreview() {
    TratyTheme { UtilityTrendExample() }
}

@Preview(name = "Широкий экран, тёмная тема", widthDp = 960, heightDp = 900)
@Composable
private fun UtilityTrendWidePreview() {
    TratyTheme(darkTheme = true) { UtilityTrendExample() }
}

@Preview(name = "Графики начислений, крупный шрифт", widthDp = 360, heightDp = 860, fontScale = 1.3f)
@Composable
private fun UtilityTrendChartsPreview() {
    TratyTheme {
        Box(Modifier.padding(TratyTheme.spacing.lg)) {
            UtilityTrendExample(showCharts = true)
        }
    }
}

@Composable
private fun UtilityTrendExample(showCharts: Boolean = false) {
    val target = UtilityTrendTarget("Коммунальные услуги", "Холодная вода")
    val range = UtilityTrendInterval(
        meterId = 1,
        registerCode = "TOTAL",
        from = ReadingDates.encode(LocalDate.of(2026, 10, 25)),
        to = ReadingDates.encode(LocalDate.of(2026, 11, 25)),
        startMilli = 85_000,
        endMilli = 90_000,
        fromSubmission = true,
    )
    val point = UtilityTrendPoint(
        month = 202611,
        amountKopecks = 25_000,
        changeKopecks = 2_500,
        resource = ResourceType.COLD_WATER,
        consumptionMilli = 5_000,
        unitPriceKopecks = 5_000,
        intervals = listOf(range),
        input = UtilityTrendMonthInput(1, target.billKey, target.chargeKey, 202611, billedVolumeMilli = 4_000, billedResource = "COLD_WATER"),
    )
    val points = listOf(
        point,
        point.copy(month = 202610, amountKopecks = 22_500, changeKopecks = -5_500, unitPriceKopecks = 4_500, intervals = emptyList(), input = null),
        point.copy(month = 202609, amountKopecks = 28_000, changeKopecks = null, unitPriceKopecks = 5_600, intervals = emptyList(), input = null),
    )
    if (showCharts) {
        UtilityTrendPeriodChart(points)
        return
    }
    UtilityTrendPage(
        target = target,
        data = UtilityTrendViewData(
            meters = listOf(Meter(1, 1, "Кухня", "COLD_WATER")),
            registers = listOf(MeterRegister(1, 1)),
            linkedIds = setOf(1),
            points = points,
        ),
        message = null,
        onBack = {},
        onChooseMeters = {},
        onEditMonth = {},
        onRetry = {},
    )
}
