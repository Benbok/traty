package ru.my.traty.data.apartments

import java.time.YearMonth

internal data class UtilityRegisterReading(val code: String, val reading: MeterReading?, val submittedAt: Long?)
internal data class UtilityMeterReading(val meter: Meter, val values: List<UtilityRegisterReading>) {
    val missingCodes: List<String> = values.filter { it.reading == null }.map { it.code }
}

internal fun utilityMeterSummary(snapshot: ApartmentSnapshot, apartmentId: Long? = null, month: Int): List<UtilityMeterReading> {
    val period = YearMonth.of(month / 100, month % 100)
    val registersByMeter = snapshot.registers.groupBy { it.meterId }
    val readingById = snapshot.readings.associateBy { it.id }
    val linksBySubmission = snapshot.submissionReadings.groupBy { it.submissionId }
    val submissionsByMeter = snapshot.submissions.filter { it.month == month }.groupBy { it.meterId }
    return snapshot.meters.filter { apartmentId == null || it.apartmentId == apartmentId }.mapNotNull { meter ->
        val submissions = submissionsByMeter[meter.id].orEmpty().sortedWith(
            compareByDescending<ReadingSubmission> { it.submittedAt }.thenByDescending { it.id }
        )
        val existedInMonth = (!meter.archived || meter.accountingTo != null) &&
            meter.accountingFrom?.let { ReadingDates.decode(it) <= period.atEndOfMonth() } != false &&
            meter.accountingTo?.let { ReadingDates.decode(it) >= period.atDay(1) } != false
        if (!existedInMonth && submissions.isEmpty()) return@mapNotNull null

        val submittedByRegister = submissions.flatMap { submission ->
            linksBySubmission[submission.id].orEmpty()
                .mapNotNull { readingById[it.readingId] }
                .sortedByDescending { it.measuredAt }
                .map { it to submission.submittedAt }
        }.groupBy { it.first.registerId }
        val values = registersByMeter[meter.id].orEmpty().sortedBy { it.code }.map { register ->
            val value = submittedByRegister[register.id]?.firstOrNull()
            UtilityRegisterReading(register.code, value?.first, value?.second)
        }
        UtilityMeterReading(meter, values)
    }
}

internal enum class MeterMonthSource { SUBMITTED, MEASURED, NONE }

internal data class MeterMonthRegister(
    val code: String,
    val reading: MeterReading?,
    val source: MeterMonthSource,
    val submittedAt: Long?,
    val previousReading: MeterReading?,
)

internal data class MeterMonthSummary(
    val registers: List<MeterMonthRegister>,
    val consumption: ConsumptionPeriodResult?,
)

internal fun meterMonthSummary(
    meter: Meter,
    snapshot: ApartmentSnapshot,
    submission: UtilityMeterReading?,
    month: YearMonth,
): MeterMonthSummary {
    val registers = snapshot.registers.filter { it.meterId == meter.id }.sortedBy { it.code }
    val readingsByRegister = snapshot.readings.groupBy { it.registerId }
    val submissionValues = submission?.values?.associateBy { it.code }.orEmpty()
    val monthStart = ReadingDates.encode(month.atDay(1))
    val monthEnd = ReadingDates.encode(month.plusMonths(1).atDay(1))
    val order = compareBy<MeterReading> { it.measuredAt }.thenBy { it.id }

    val items = registers.map { reg ->
        val all = readingsByRegister[reg.id].orEmpty()
        val sub = submissionValues[reg.code]
        val inMonth = all.filter { it.measuredAt in monthStart until monthEnd }.maxWithOrNull(order)
        when {
            sub?.reading != null && (inMonth == null || sub.reading.measuredAt >= inMonth.measuredAt) ->
                MeterMonthRegister(reg.code, sub.reading, MeterMonthSource.SUBMITTED, sub.submittedAt, null)
            inMonth != null ->
                MeterMonthRegister(reg.code, inMonth, MeterMonthSource.MEASURED, null, null)
            else -> {
                val prev = all.filter { it.measuredAt < monthStart }.maxWithOrNull(order)
                MeterMonthRegister(reg.code, null, MeterMonthSource.NONE, null, prev)
            }
        }
    }
    val series = snapshot.series(setOf(meter.id))
    val consumption = runCatching { ConsumptionPeriod.calculate(series, monthStart, monthEnd) }.getOrNull()
    return MeterMonthSummary(items, consumption)
}
