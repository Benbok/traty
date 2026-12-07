package ru.my.traty.ui.apartments

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.my.traty.data.Expense
import ru.my.traty.data.apartments.Meter
import ru.my.traty.data.apartments.MeterReading
import ru.my.traty.data.apartments.ReadingDates
import ru.my.traty.data.apartments.UtilityBill
import ru.my.traty.data.apartments.UtilityBillDetails
import ru.my.traty.data.apartments.UtilityCharge
import ru.my.traty.data.apartments.UtilityChargeRow
import ru.my.traty.data.apartments.UtilityMeterReading
import ru.my.traty.data.apartments.UtilityRegisterReading
import java.time.LocalDate
import java.time.YearMonth

class UtilityShareTest {
    @Test
    fun shareIncludesChargesAndReadingsButOmitsPrivateDetails() {
        val date = ReadingDates.encode(LocalDate.of(2025, 11, 27))
        val meter = Meter(1, 1, "Кухня", "COLD_WATER", serialNumber = "Личный номер", account = "Лицевой счёт")
        val reading = MeterReading(1, 1, date, 42_500, note = "Личная заметка")
        val details = UtilityBillDetails(
            UtilityBill(1, 1, 202511, "Управляющая компания", 1),
            listOf(UtilityChargeRow(1, 0, UtilityCharge("Вывоз мусора", 500_00))),
            Expense(1, 300_00, categoryId = 1, note = "Заметка к трате", timestamp = date),
        )

        val text = utilityShareText(
            "Квартира", YearMonth.of(2025, 11),
            listOf(UtilityMeterReading(meter, listOf(UtilityRegisterReading("TOTAL", reading, date)))),
            listOf(details),
        )

        assertTrue(text.contains("42,5 м³"))
        assertTrue(text.contains("Вывоз мусора · 500 ₽"))
        assertTrue(text.contains("Оплачено частично 300 ₽ · осталось 200 ₽"))
        listOf("Личный номер", "Лицевой счёт", "Личная заметка", "Заметка к трате").forEach {
            assertFalse(text.contains(it))
        }
    }
}
