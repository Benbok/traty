package ru.my.traty.data.apartments

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TenantShareTest {
    private fun bill(id: Long, title: String, vararg rows: Pair<String, Long>): UtilityBillDetails = UtilityBillDetails(
        bill = UtilityBill(id = id, apartmentId = 1L, month = 202611, title = title),
        rows = rows.mapIndexed { index, (name, amount) ->
            UtilityChargeRow(billId = id, position = index, charge = UtilityCharge(name, amount))
        },
        payment = null,
    )

    @Test
    fun calculateTenantShareKopecksUsesExactHalfUpRounding() {
        assertEquals(180_000L, calculateTenantShareKopecks(180_000L, 100))
        assertEquals(482_854L, calculateTenantShareKopecks(689_792L, 70))
        assertEquals(1_000L, calculateTenantShareKopecks(1_999L, 50))
        assertEquals(0L, calculateTenantShareKopecks(100_000L, 0))
    }

    @Test
    fun buildTenantShareItemsAppliesPersistedInclusionAndPercentages() {
        val bills = listOf(
            bill(1L, "Электроснабжение", "Электроснабжение" to 277_500L),
            bill(2L, "Отопление", "Отопление" to 689_792L),
            bill(3L, "Капитальный ремонт", "Капитальный ремонт" to 166_563L),
        )
        val config = TenantShareConfig()
            .withServiceRule("отопление", included = true, percent = 70)
            .withServiceRule("капитальный ремонт", included = false, percent = 100)

        val items = buildTenantShareItems(bills, config)
        assertEquals(3, items.size)

        assertTrue(items[0].included)
        assertEquals(100, items[0].percent)
        assertEquals(277_500L, items[0].tenantAmountKopecks)

        assertTrue(items[1].included)
        assertEquals(70, items[1].percent)
        assertEquals(482_854L, items[1].tenantAmountKopecks)

        assertFalse(items[2].included)
        assertEquals(166_563L, items[2].fullAmountKopecks)
    }

    @Test
    fun multiRowBillSplitsIntoSelectableServices() {
        val epd = bill(
            10L,
            "ЕПД",
            "Содержание" to 150_000L,
            "Отопление" to 200_000L,
        )
        val config = TenantShareConfig()
            .withServiceRule("Содержание", included = false, percent = 100)
            .withServiceRule("Отопление", included = true, percent = 70)

        val items = buildTenantShareItems(listOf(epd), config)
        assertEquals(2, items.size)
        assertFalse(items[0].included)
        assertTrue(items[1].included)
        assertEquals(140_000L, items[1].tenantAmountKopecks)
    }
}
