package ru.my.traty.data.apartments

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class UtilityTrendTest {
    private val gas = Meter(id = 3, apartmentId = 1, name = "Газ", resource = "GAS")
    private val first = date("2026-09-25")
    private val middle = date("2026-10-25")
    private val last = date("2026-11-26")
    private val snapshot = ApartmentSnapshot(
        meters = listOf(gas),
        registers = listOf(MeterRegister(1, gas.id)),
        readings = listOf(MeterReading(1, 1, first, 366_000), MeterReading(2, 1, middle, 368_000), MeterReading(3, 1, last, 370_000)),
        submissions = listOf(ReadingSubmission(1, gas.id, date("2026-11-21"), 202611), ReadingSubmission(2, gas.id, date("2026-12-03"), 202612)),
        submissionReadings = listOf(SubmissionReading(1, 1), SubmissionReading(1, 2), SubmissionReading(2, 3)),
    )
    private val target = UtilityTrendTarget("Квитанция", "Газоснабжение")
    private val links = listOf(UtilityTrendMeterLink(1, target.billKey, target.chargeKey, registerId = 1))

    @Test
    fun picksNovemberSubmissionInsteadOfNewerNovemberMeasurement() {
        val point = trend(listOf(bill(202611, 2_334))).single()
        assertEquals(2_000L, point.consumptionMilli)
        assertEquals(1_167L, point.unitPriceKopecks)
        assertEquals(first, point.intervals.single().from)
        assertEquals(middle, point.intervals.single().to)
    }

    @Test
    fun exactUserPeriodMaySpanMultipleMonths() {
        val input = UtilityTrendMonthInput(1, target.billKey, target.chargeKey, 202611, first, last, 5_000, billedResource = ResourceType.GAS.name)
        val point = trend(listOf(bill(202611, 4_668)), listOf(input)).single()
        assertEquals(4_000L, point.consumptionMilli)
        assertEquals(1_167L, point.unitPriceKopecks)
        assertEquals(5_000L, point.billedVolumeMilli)
    }

    @Test
    fun missingSelectedReadingLeavesPriceEmpty() {
        val input = UtilityTrendMonthInput(1, target.billKey, target.chargeKey, 202611, first, date("2026-11-25"))
        val point = trend(listOf(bill(202611, 2_334)), listOf(input)).single()
        assertNull(point.consumptionMilli)
        assertNull(point.unitPriceKopecks)
    }

    @Test
    fun tracksOnlyMatchingChargeAndDoesNotTreatMissingMonthAsZero() {
        val history = trend(listOf(bill(202608, 1_000), bill(202610, 2_000), bill(202611, 2_334)))
        assertEquals(listOf(2_334L, 2_000L, 1_000L), history.map { it.amountKopecks })
        assertEquals(listOf(334L, null, null), history.map { it.changeKopecks })
    }

    @Test
    fun noLinkedMeterStillShowsHistory() {
        val point = buildUtilityTrend(1, target, listOf(bill(202611, 2_334)), snapshot, emptyList(), emptyList()).single()
        assertEquals(2_334L, point.amountKopecks)
        assertNull(point.unitPriceKopecks)
    }

    @Test
    fun excludesMeasurementsMarkedForADifferentBillingMonth() {
        val onlyDecember = snapshot.copy(
            submissions = snapshot.submissions.takeLast(1),
            submissionReadings = listOf(SubmissionReading(2, 3)),
        )
        val point = buildUtilityTrend(1, target, listOf(bill(202611, 2_334)), onlyDecember, links, emptyList()).single()
        assertNull(point.consumptionMilli)
    }

    @Test
    fun addsSelectedHotAndColdMetersAndRequiresBoth() {
        val hot = Meter(id = 4, apartmentId = 1, name = "Горячая вода", resource = "HOT_WATER")
        val cold = Meter(id = 5, apartmentId = 1, name = "Холодная вода", resource = "COLD_WATER")
        val water = ApartmentSnapshot(
            meters = listOf(hot, cold),
            registers = listOf(MeterRegister(4, hot.id), MeterRegister(5, cold.id)),
            readings = listOf(
                MeterReading(4, 4, middle, 10_000), MeterReading(5, 4, last, 11_500),
                MeterReading(6, 5, middle, 30_000), MeterReading(7, 5, last, 31_500),
            ),
        )
        val linkedWater = water.registers.map { UtilityTrendMeterLink(1, target.billKey, target.chargeKey, it.id) }
        val months = listOf(bill(202611, 15_000))
        val complete = buildUtilityTrend(1, target, months, water, linkedWater, emptyList()).single()
        assertEquals(3_000L, complete.consumptionMilli)
        assertEquals(5_000L, complete.unitPriceKopecks)
        val missing = water.copy(readings = water.readings.dropLast(1))
        assertNull(buildUtilityTrend(1, target, months, missing, linkedWater, emptyList()).single().unitPriceKopecks)
    }

    @Test
    fun zeroConsumptionDoesNotDivide() {
        val stopped = snapshot.copy(readings = snapshot.readings.map { it.copy(valueMilli = 366_000) })
        val point = buildUtilityTrend(1, target, listOf(bill(202611, 2_334)), stopped, links, emptyList()).single()
        assertEquals(0L, point.consumptionMilli)
        assertNull(point.unitPriceKopecks)
    }

    @Test
    fun longChargeNamesWithSameBeginningKeepSeparateHistory() {
        val prefix = "Горячее водоснабжение с распределением по разным компонентам"
        val firstCharge = "$prefix за нагрев"
        val secondCharge = "$prefix за теплоноситель"
        val details = UtilityBillDetails(
            UtilityBill(1, 1, 202611, "Квитанция"),
            listOf(UtilityChargeRow(1, 0, UtilityCharge(firstCharge, 1_000)), UtilityChargeRow(1, 1, UtilityCharge(secondCharge, 2_000))),
            payment = null,
        )
        val point = buildUtilityTrend(
            1, UtilityTrendTarget("Квитанция", firstCharge), listOf(details), snapshot, emptyList(), emptyList(),
        ).single()
        assertEquals(1_000L, point.amountKopecks)
    }

    @Test
    fun oneElectricTariffUsesOnlyItsOwnReadings() {
        val meter = Meter(id = 3, apartmentId = 1, name = "Свет", resource = "ELECTRICITY")
        val electric = ApartmentSnapshot(
            meters = listOf(meter),
            registers = listOf(MeterRegister(4, meter.id, "T1"), MeterRegister(5, meter.id, "T2")),
            readings = listOf(
                MeterReading(4, 4, middle, 10_000), MeterReading(5, 4, last, 12_000),
                MeterReading(6, 5, middle, 30_000), MeterReading(7, 5, last, 34_000),
            ),
        )
        val billedGas = UtilityTrendMonthInput(1, target.billKey, target.chargeKey, 202611, billedVolumeMilli = 2_000, billedResource = "GAS")
        val day = listOf(UtilityTrendMeterLink(1, target.billKey, target.chargeKey, 4))
        val point = buildUtilityTrend(1, target, listOf(bill(202611, 1_110)), electric, day, listOf(billedGas)).single()
        assertEquals(2_000L, point.consumptionMilli)
        assertEquals(555L, point.unitPriceKopecks)
        assertNull(point.billedVolumeMilli)
    }

    @Test
    fun archivedMeterOutsideChosenPeriodDoesNotBlockReplacement() {
        val old = gas.copy(archived = true, accountingTo = middle)
        val replacement = gas.copy(id = 4, accountingFrom = middle)
        val replaced = ApartmentSnapshot(
            meters = listOf(old, replacement),
            registers = listOf(MeterRegister(1, old.id), MeterRegister(2, replacement.id)),
            readings = listOf(MeterReading(4, 2, middle, 0), MeterReading(5, 2, last, 2_000)),
        )
        val both = links + UtilityTrendMeterLink(1, target.billKey, target.chargeKey, 2)
        val point = buildUtilityTrend(1, target, listOf(bill(202611, 2_334)), replaced, both, emptyList()).single()
        assertEquals(1_167L, point.unitPriceKopecks)
    }

    @Test
    fun extraReadingWithinTheMonthDoesNotShortenAutomaticBillingPeriod() {
        val withSpotCheck = snapshot.copy(
            readings = snapshot.readings + MeterReading(4, 1, date("2026-10-15"), 367_000),
        )
        val point = buildUtilityTrend(
            1, target, listOf(bill(202611, 2_334)), withSpotCheck, links, emptyList(),
        ).single()
        assertEquals(2_000L, point.consumptionMilli)
        assertEquals(1_167L, point.unitPriceKopecks)
    }

    private fun trend(bills: List<UtilityBillDetails>, inputs: List<UtilityTrendMonthInput> = emptyList()) =
        buildUtilityTrend(1, target, bills, snapshot, links, inputs)

    private fun bill(month: Int, amount: Long): UtilityBillDetails {
        val id = month.toLong()
        return UtilityBillDetails(
            UtilityBill(id, 1, month, "квитанция"),
            listOf(UtilityChargeRow(id, 0, UtilityCharge("Газоснабжение", amount)), UtilityChargeRow(id, 1, UtilityCharge("Пени", 3))),
            payment = null,
        )
    }

    private fun date(text: String): Long = ReadingDates.encode(LocalDate.parse(text))
}
