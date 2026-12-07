package ru.my.traty.ui.apartments

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import ru.my.traty.data.apartments.Meter
import ru.my.traty.data.apartments.MeterReading
import ru.my.traty.data.apartments.ResourceType
import ru.my.traty.data.apartments.UtilityMeterReading
import ru.my.traty.data.apartments.UtilityRegisterReading
import java.time.LocalDate
import java.time.YearMonth

class MeterGroupCardTest {
    private val meter1 = Meter(id = 1L, apartmentId = 1L, name = "ХВС кухня", resource = ResourceType.COLD_WATER.name)
    private val meter2 = Meter(id = 2L, apartmentId = 1L, name = "ХВС санузел", resource = ResourceType.COLD_WATER.name)

    private fun submitted(meter: Meter) = UtilityMeterReading(
        meter = meter,
        values = listOf(UtilityRegisterReading("TOTAL", MeterReading(1L, 1L, 1L, 10_000L), submittedAt = 1L)),
    )

    private fun missing(meter: Meter) = UtilityMeterReading(
        meter = meter,
        values = listOf(UtilityRegisterReading("TOTAL", reading = null, submittedAt = null)),
    )

    @Test
    fun activeGroupReportsPluralCountAndSubmissionStatus() {
        val month = YearMonth.of(2026, 12)
        val byMeter = mapOf(
            meter1.id to submitted(meter1),
            meter2.id to missing(meter2),
        )

        val early = meterGroupHeaderState(
            meters = listOf(meter1, meter2),
            submissionsByMeter = byMeter,
            month = month,
            archived = false,
            today = LocalDate.of(2026, 12, 7),
        )
        assertEquals("2 счётчика", early.countText)
        assertEquals(HousingBadgeTone.NEUTRAL, early.tone)
        assertEquals("Передано 1 из 2 · с 20 числа", early.statusText)

        val late = meterGroupHeaderState(
            meters = listOf(meter1, meter2),
            submissionsByMeter = byMeter,
            month = month,
            archived = false,
            today = LocalDate.of(2026, 12, 22),
        )
        assertEquals("2 счётчика", late.countText)
        assertEquals(HousingBadgeTone.WARNING, late.tone)
        assertEquals("Передать показания: 1 из 2", late.statusText)

        val complete = meterGroupHeaderState(
            meters = listOf(meter1),
            submissionsByMeter = mapOf(meter1.id to submitted(meter1)),
            month = month,
            archived = false,
            today = LocalDate.of(2026, 12, 22),
        )
        assertEquals("1 счётчик", complete.countText)
        assertEquals(HousingBadgeTone.POSITIVE, complete.tone)
        assertEquals("Показания: все переданы", complete.statusText)
    }

    @Test
    fun archivedGroupOmitsSubmissionStatus() {
        val archived = meterGroupHeaderState(
            meters = listOf(meter1.copy(archived = true), meter2.copy(archived = true)),
            submissionsByMeter = mapOf(meter1.id to missing(meter1)),
            month = YearMonth.of(2026, 12),
            archived = true,
            today = LocalDate.of(2026, 12, 22),
        )
        assertEquals("2 счётчика", archived.countText)
        assertNull(archived.statusText)
        assertEquals(HousingBadgeTone.NEUTRAL, archived.tone)
    }
}
