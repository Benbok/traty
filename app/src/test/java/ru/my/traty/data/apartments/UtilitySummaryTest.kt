package ru.my.traty.data.apartments

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class UtilitySummaryTest {
    @Test
    fun selectsLatestSubmittedValueForEachRegisterInRequestedMonth() {
        val october = ReadingDates.encode(LocalDate.of(2026, 10, 29))
        val november = ReadingDates.encode(LocalDate.of(2026, 11, 2))
        val older = ReadingDates.encode(LocalDate.of(2026, 10, 21))
        val snapshot = ApartmentSnapshot(
            meters = listOf(Meter(11, 1, "Электросчётчик", "ELECTRICITY"), Meter(12, 2, "Чужой", "GAS")),
            registers = listOf(MeterRegister(21, 11, "T1"), MeterRegister(22, 11, "T2"), MeterRegister(23, 12), MeterRegister(24, 11, "T3")),
            readings = listOf(
                MeterReading(31, 21, october, 7_000), MeterReading(32, 21, november, 8_000),
                MeterReading(33, 22, october, 4_500), MeterReading(34, 23, october, 9_000),
                MeterReading(35, 21, older, 5_000), MeterReading(36, 24, october, 6_500),
            ),
            submissions = listOf(
                ReadingSubmission(41, 11, october, 202611), ReadingSubmission(42, 11, november, 202612),
                ReadingSubmission(43, 12, october, 202611),
            ),
            submissionReadings = listOf(
                SubmissionReading(41, 35), SubmissionReading(41, 31), SubmissionReading(41, 33), SubmissionReading(42, 32), SubmissionReading(43, 34),
            ),
        )
        val meter = utilityMeterSummary(snapshot, 1L, 202611).single()
        assertEquals(11L, meter.meter.id)
        assertEquals(listOf("T1" to 7_000L, "T2" to 4_500L, "T3" to null), meter.values.map { it.code to it.reading?.valueMilli })
        assertEquals(listOf("T3"), meter.missingCodes)
    }

    @Test
    fun onlyMetersInUseDuringSelectedMonthAppearInApartmentOverview() {
        val october = ReadingDates.encode(LocalDate.of(2026, 10, 31))
        val november = ReadingDates.encode(LocalDate.of(2026, 11, 15))
        val december = ReadingDates.encode(LocalDate.of(2026, 12, 1))
        val snapshot = ApartmentSnapshot(
            meters = listOf(
                Meter(1, 1, "Вода", "COLD_WATER", archived = true, accountingTo = october),
                Meter(2, 1, "Электричество", "ELECTRICITY", accountingFrom = november),
                Meter(3, 1, "Газ", "GAS", accountingFrom = december),
                Meter(4, 2, "Вода", "HOT_WATER"),
            ),
            registers = (1L..4L).map { MeterRegister(it, it) },
            readings = listOf(MeterReading(1, 2, november, 10_000)),
        )

        val statuses = utilityMeterSummary(snapshot, month = 202611)
        assertEquals(listOf(2L, 4L), statuses.map { it.meter.id })
        assertEquals(listOf(listOf("TOTAL"), listOf("TOTAL")), statuses.map { it.missingCodes })

        val submitted = snapshot.copy(
            submissions = listOf(ReadingSubmission(1, 2, december, 202611)),
            submissionReadings = listOf(SubmissionReading(1, 1)),
        )
        assertEquals(emptyList<String>(), utilityMeterSummary(submitted, month = 202611, apartmentId = 1).single().missingCodes)
    }

    @Test
    fun meterMonthSummaryShowsSelectedMonthAndExcludesFutureMonths() {
        val meter = Meter(1, 1, "Кухня", "COLD_WATER")
        val sept = ReadingDates.encode(LocalDate.of(2026, 9, 25))
        val oct = ReadingDates.encode(LocalDate.of(2026, 10, 25))
        val dec = ReadingDates.encode(LocalDate.of(2026, 12, 5))
        val snapshot = ApartmentSnapshot(
            meters = listOf(meter),
            registers = listOf(MeterRegister(10, 1)),
            readings = listOf(
                MeterReading(100, 10, sept, 10_000),
                MeterReading(101, 10, oct, 14_000),
                MeterReading(102, 10, dec, 22_000),
            ),
        )

        val octSummary = meterMonthSummary(meter, snapshot, submission = null, month = YearMonth.of(2026, 10))
        val octReg = octSummary.registers.single()
        assertEquals(MeterMonthSource.MEASURED, octReg.source)
        assertEquals(14_000L, octReg.reading?.valueMilli)

        val novSummary = meterMonthSummary(meter, snapshot, submission = null, month = YearMonth.of(2026, 11))
        val novReg = novSummary.registers.single()
        assertEquals(MeterMonthSource.NONE, novReg.source)
        assertNull(novReg.reading)
        assertEquals(14_000L, novReg.previousReading?.valueMilli)
    }

    @Test
    fun meterMonthSummaryPrefersReadingMeasuredInMonthOverOlderSubmissionTaggedForThatMonth() {
        val meter = Meter(3, 1, "Туалет", "HOT_WATER")
        val oct = ReadingDates.encode(LocalDate.of(2026, 10, 26))
        val nov = ReadingDates.encode(LocalDate.of(2026, 11, 26))
        val novSubmitDate = ReadingDates.encode(LocalDate.of(2026, 11, 18))
        val snapshot = ApartmentSnapshot(
            meters = listOf(meter),
            registers = listOf(MeterRegister(3, 3)),
            readings = listOf(
                MeterReading(30, 3, oct, 340_000L),
                MeterReading(41, 3, nov, 344_000L),
            ),
            submissions = listOf(ReadingSubmission(1, 3, novSubmitDate, 202611)),
            submissionReadings = listOf(SubmissionReading(1, 30)),
        )

        val submission = utilityMeterSummary(snapshot, 1L, 202611).single()
        val summary = meterMonthSummary(meter, snapshot, submission, YearMonth.of(2026, 11))
        val reg = summary.registers.single()
        assertEquals(MeterMonthSource.MEASURED, reg.source)
        assertEquals(344_000L, reg.reading?.valueMilli)
    }
}
