package ru.my.traty.ui.apartments

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.my.traty.data.apartments.Meter
import ru.my.traty.data.apartments.MeterReading
import ru.my.traty.data.apartments.UtilityMeterReading
import ru.my.traty.data.apartments.UtilityRegisterReading
import java.time.LocalDate
import java.time.YearMonth

class HousingSubmissionStatusTest {
    private val missingMeter = UtilityMeterReading(
        meter = Meter(id = 1L, apartmentId = 1L, name = "ХВС", resource = "COLD_WATER"),
        values = listOf(UtilityRegisterReading("TOTAL", reading = null, submittedAt = null)),
    )
    private val submittedMeter = UtilityMeterReading(
        meter = Meter(id = 2L, apartmentId = 1L, name = "ГВС", resource = "HOT_WATER"),
        values = listOf(UtilityRegisterReading("TOTAL", reading = MeterReading(1L, 1L, 1L, 1_000L), submittedAt = 1L)),
    )

    @Test
    fun meterSubmissionSummaryRespectsEndOfMonthReminderWindow() {
        val dec = YearMonth.of(2026, 12)
        val nov = YearMonth.of(2026, 11)

        // 7 декабря за декабрь: ещё рано, спокойный статус
        val earlyDec = requireNotNull(meterSubmissionSummary(listOf(missingMeter, submittedMeter), dec, LocalDate.of(2026, 12, 7)))
        assertEquals(HousingBadgeTone.NEUTRAL, earlyDec.tone)
        assertFalse(earlyDec.needsAttention)

        // 22 декабря за декабрь: пора передавать
        val lateDec = requireNotNull(meterSubmissionSummary(listOf(missingMeter, submittedMeter), dec, LocalDate.of(2026, 12, 22)))
        assertEquals(HousingBadgeTone.WARNING, lateDec.tone)
        assertTrue(lateDec.needsAttention)
        assertEquals("Передать показания: 1 из 2", lateDec.text)

        // За ноябрь 7 декабря: уже просрочено
        val pastNov = requireNotNull(meterSubmissionSummary(listOf(missingMeter, submittedMeter), nov, LocalDate.of(2026, 12, 7)))
        assertEquals(HousingBadgeTone.WARNING, pastNov.tone)
        assertEquals("Не передано: 1 из 2", pastNov.text)
    }
}
