package ru.my.traty.ui.apartments

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.my.traty.data.Expense
import ru.my.traty.data.apartments.ApartmentSnapshot
import ru.my.traty.data.apartments.Meter
import ru.my.traty.data.apartments.MeterReading
import ru.my.traty.data.apartments.MeterRegister
import ru.my.traty.data.apartments.ReadingDates
import ru.my.traty.data.apartments.TenantShareConfig
import ru.my.traty.data.apartments.UtilityBill
import ru.my.traty.data.apartments.UtilityBillDetails
import ru.my.traty.data.apartments.UtilityCharge
import ru.my.traty.data.apartments.UtilityChargeRow
import ru.my.traty.data.apartments.UtilityMeterReading
import ru.my.traty.data.apartments.UtilityRegisterReading
import ru.my.traty.data.apartments.buildTenantShareItems
import java.time.LocalDate
import java.time.YearMonth

class UtilityShareTest {
    @Test
    fun shareBuildsTenantReportWithSelectedItemsSharesAndWithoutUnpaidStatus() {
        val date = ReadingDates.encode(LocalDate.of(2025, 11, 27))
        val meter = Meter(1, 1, "Кухня", "COLD_WATER", serialNumber = "Личный номер", account = "Лицевой счёт")
        val reading = MeterReading(1, 1, date, 42_500, note = "Личная заметка")

        val heating = UtilityBillDetails(
            UtilityBill(1, 1, 202511, "Отопление", expenseId = null, note = "МОЭК · л/с 999"),
            listOf(UtilityChargeRow(1, 0, UtilityCharge("Отопление", 689_792L))),
            payment = null,
        )
        val trash = UtilityBillDetails(
            UtilityBill(2, 1, 202511, "Вывоз мусора", expenseId = 1L),
            listOf(UtilityChargeRow(2, 0, UtilityCharge("Вывоз мусора", 50_000L))),
            Expense(1, 50_000L, categoryId = 1, note = "Заметка к трате", timestamp = date),
        )
        val capitalRepair = UtilityBillDetails(
            UtilityBill(3, 1, 202511, "Капитальный ремонт", expenseId = null),
            listOf(UtilityChargeRow(3, 0, UtilityCharge("Капитальный ремонт", 166_563L))),
            payment = null,
        )

        val config = TenantShareConfig()
            .withServiceRule("Отопление", included = true, percent = 70)
            .withServiceRule("Капитальный ремонт", included = false, percent = 100)
        val items = buildTenantShareItems(listOf(heating, trash, capitalRepair), config)

        val text = utilityShareText(
            month = YearMonth.of(2025, 11),
            meters = listOf(UtilityMeterReading(meter, listOf(UtilityRegisterReading("TOTAL", reading, date)))),
            items = items,
            includeMeters = true,
        ).replace('\u00A0', ' ')

        assertTrue(text.startsWith("Аренда · "))
        assertTrue(text.contains("42,5 м³"))
        assertTrue(text.contains("Отопление (70% от 6 897,92 ₽) — 4 828,54 ₽"))
        assertTrue(text.contains("Вывоз мусора — 500 ₽"))
        assertTrue(text.contains("Итого к оплате · 5 328,54 ₽"))
        assertFalse(text.contains("Капитальный ремонт"))
        assertFalse(text.contains("Не оплачено"))
        listOf("Личный номер", "Лицевой счёт", "Личная заметка", "Заметка к трате", "МОЭК").forEach {
            assertFalse(text.contains(it))
        }
    }

    @Test
    fun monthMeterReadingsForShareIncludesMeasuredReadingsOfSelectedMonth() {
        val oct = ReadingDates.encode(LocalDate.of(2026, 10, 25))
        val dec = ReadingDates.encode(LocalDate.of(2026, 12, 2))
        val snapshot = ApartmentSnapshot(
            meters = listOf(Meter(1, 1, "Кухня", "COLD_WATER")),
            registers = listOf(MeterRegister(10, 1)),
            readings = listOf(
                MeterReading(100, 10, oct, 14_000L),
                MeterReading(101, 10, dec, 20_000L),
            ),
        )

        val octMeters = monthMeterReadingsForShare(snapshot, 1L, YearMonth.of(2026, 10))
        assertTrue(octMeters.single().values.single().reading?.valueMilli == 14_000L)

        val novMeters = monthMeterReadingsForShare(snapshot, 1L, YearMonth.of(2026, 11))
        assertTrue(novMeters.isEmpty())
    }
}
