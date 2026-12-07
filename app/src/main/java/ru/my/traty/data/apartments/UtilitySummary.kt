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
