package ru.my.traty.data.apartments

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.my.traty.data.Expense

class UtilityMonthlyListTest {
    @Test
    fun templateAppearsInCreationAndFutureMonthsWithPreviousAmountHint() {
        val template = UtilityTemplate(
            id = 1L,
            apartmentId = 10L,
            position = 0,
            name = "Электроснабжение",
            note = "Мосэнергосбыт · л/с 45218",
            fromMonth = 202611,
        )
        val novemberBill = UtilityBillDetails(
            bill = UtilityBill(id = 1L, apartmentId = 10L, month = 202611, title = "Электроснабжение", note = "Мосэнергосбыт · л/с 45218", expenseId = 99L),
            rows = listOf(UtilityChargeRow(1L, 0, UtilityCharge("Электроснабжение", 180_000))),
            payment = Expense(id = 99L, amountKopecks = 180_000, categoryId = 1L, timestamp = 1L),
        )

        val oct = buildUtilityMonthlySummary(listOf(novemberBill), listOf(template), 202610)
        assertTrue(oct.entries.isEmpty())

        val nov = buildUtilityMonthlySummary(listOf(novemberBill), listOf(template), 202611)
        assertEquals(1, nov.entries.size)
        assertTrue(nov.entries.single() is UtilityMonthlyEntry.Entered)
        assertEquals(180_000L, nov.totalAccruedKopecks)
        assertEquals(180_000L, nov.totalPaidKopecks)
        assertEquals(0, nov.unpaidCount)
        assertEquals(0, nov.pendingTemplateCount)

        val dec = buildUtilityMonthlySummary(listOf(novemberBill), listOf(template), 202612)
        assertEquals(1, dec.entries.size)
        val pending = dec.entries.single() as UtilityMonthlyEntry.PendingTemplate
        assertEquals("Электроснабжение", pending.template.name)
        assertEquals(180_000L, pending.lastAmountKopecks)
        assertEquals(1, dec.pendingTemplateCount)
    }
}
