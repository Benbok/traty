package ru.my.traty.data.apartments

import org.junit.Assert.assertEquals
import org.junit.Test
import ru.my.traty.data.Expense
import java.time.LocalDate
import java.time.YearMonth

class UtilityCycleTest {
    private fun billDetails(id: Long, month: Int, amount: Long, paid: Boolean): UtilityBillDetails = UtilityBillDetails(
        bill = UtilityBill(id = id, apartmentId = 1L, month = month, title = "Электроснабжение", expenseId = if (paid) id else null),
        rows = listOf(UtilityChargeRow(billId = id, position = 0, charge = UtilityCharge("Электроснабжение", amount))),
        payment = if (paid) Expense(id = id, amountKopecks = amount, categoryId = 1L, timestamp = 1L) else null,
    )

    @Test
    fun earlyDecemberFocusesOnNovemberPaymentsAndUnpaidBillsPersistAfter15th() {
        val tpl = UtilityTemplate(id = 1L, apartmentId = 1L, name = "Вода", fromMonth = 202611)
        val novUnpaid = billDetails(1L, 202611, 180_000L, paid = false)
        val novPaid = billDetails(1L, 202611, 180_000L, paid = true)

        // 7 декабря, ноябрь не оплачен -> показываем ноябрь
        val earlyUnpaid = selectApartmentUtilitySummary(listOf(novUnpaid), listOf(tpl), LocalDate.of(2026, 12, 7))
        assertEquals(YearMonth.of(2026, 11), earlyUnpaid.month)

        // 7 декабря, ноябрь оплачен, но шаблон «Вода» ещё ждёт ввода -> всё ещё ноябрь
        val earlyPending = selectApartmentUtilitySummary(listOf(novPaid), listOf(tpl), LocalDate.of(2026, 12, 7))
        assertEquals(YearMonth.of(2026, 11), earlyPending.month)

        // 18 декабря, ноябрь ещё не оплачен -> долг не пропадает
        val lateUnpaid = selectApartmentUtilitySummary(listOf(novUnpaid), emptyList(), LocalDate.of(2026, 12, 18))
        assertEquals(YearMonth.of(2026, 11), lateUnpaid.month)

        // 18 декабря, ноябрь оплачен -> переключаемся на декабрь
        val latePaid = selectApartmentUtilitySummary(listOf(novPaid), listOf(tpl), LocalDate.of(2026, 12, 18))
        assertEquals(YearMonth.of(2026, 12), latePaid.month)
    }

    @Test
    fun earlyDecemberSwitchesToCurrentMonthOnceDecemberBillsExist() {
        val novPaid = billDetails(1L, 202611, 180_000L, paid = true)
        val decUnpaid = billDetails(2L, 202612, 200_000L, paid = false)

        val selected = selectApartmentUtilitySummary(listOf(novPaid, decUnpaid), emptyList(), LocalDate.of(2026, 12, 7))
        assertEquals(YearMonth.of(2026, 12), selected.month)
    }

    @Test
    fun defaultApartmentDetailMonthUsesPreviousMonthInPaymentWindow() {
        val novTpl = UtilityTemplate(id = 1L, apartmentId = 1L, name = "Свет", fromMonth = 202611)
        val emptySnapshot = ApartmentSnapshot()

        // 7 декабря с ноябрьским шаблоном -> открывает ноябрь
        assertEquals(
            YearMonth.of(2026, 11),
            defaultApartmentDetailMonth(emptySnapshot, 1L, emptyList(), listOf(novTpl), LocalDate.of(2026, 12, 7)),
        )

        // 7 декабря на новой квартире с декабрьским шаблоном -> открывает декабрь
        val decTpl = UtilityTemplate(id = 2L, apartmentId = 1L, name = "Свет", fromMonth = 202612)
        assertEquals(
            YearMonth.of(2026, 12),
            defaultApartmentDetailMonth(emptySnapshot, 1L, emptyList(), listOf(decTpl), LocalDate.of(2026, 12, 7)),
        )

        // 22 декабря -> открывает декабрь (пора передавать показания)
        assertEquals(
            YearMonth.of(2026, 12),
            defaultApartmentDetailMonth(emptySnapshot, 1L, emptyList(), listOf(novTpl), LocalDate.of(2026, 12, 22)),
        )
    }

    @Test
    fun defaultSubmissionMonthSuggestsNovemberWhenMarkingNovemberReadingInEarlyDecember() {
        val novReading = MeterReading(1L, 10L, ReadingDates.encode(LocalDate.of(2026, 11, 25)), 12_000L)
        assertEquals(
            YearMonth.of(2026, 11),
            defaultSubmissionMonth(listOf(novReading), LocalDate.of(2026, 12, 3)),
        )
        assertEquals(
            YearMonth.of(2026, 12),
            defaultSubmissionMonth(listOf(novReading), LocalDate.of(2026, 12, 20)),
        )
    }
}
