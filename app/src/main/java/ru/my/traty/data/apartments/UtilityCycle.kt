package ru.my.traty.data.apartments

import java.time.LocalDate
import java.time.YearMonth

internal object UtilityCycle {
    const val METER_REMINDER_START_DAY: Int = 20
    const val PAYMENT_WINDOW_END_DAY: Int = 15
}

internal data class ActiveUtilitySummary(
    val month: YearMonth,
    val summary: UtilityMonthSummary,
)

internal fun selectApartmentUtilitySummary(
    allBills: List<UtilityBillDetails>,
    templates: List<UtilityTemplate>,
    today: LocalDate = LocalDate.now(),
): ActiveUtilitySummary {
    val currentMonth = YearMonth.from(today)
    val previousMonth = currentMonth.minusMonths(1)
    val prevSummary = buildUtilityMonthlySummary(allBills, templates, previousMonth.toUtilityKey())
    val curSummary = buildUtilityMonthlySummary(allBills, templates, currentMonth.toUtilityKey())

    val prevUnpaid = (prevSummary.totalAccruedKopecks - prevSummary.totalPaidKopecks).coerceAtLeast(0L)
    val curUnpaid = (curSummary.totalAccruedKopecks - curSummary.totalPaidKopecks).coerceAtLeast(0L)
    val curHasBills = curSummary.totalAccruedKopecks > 0L || curSummary.entries.any { it is UtilityMonthlyEntry.Entered }

    if (prevUnpaid > 0L) {
        return ActiveUtilitySummary(previousMonth, prevSummary)
    }
    if (curHasBills || curUnpaid > 0L) {
        return ActiveUtilitySummary(currentMonth, curSummary)
    }
    if (today.dayOfMonth <= UtilityCycle.PAYMENT_WINDOW_END_DAY && prevSummary.entries.isNotEmpty()) {
        return ActiveUtilitySummary(previousMonth, prevSummary)
    }
    return ActiveUtilitySummary(currentMonth, curSummary)
}

internal fun defaultApartmentDetailMonth(
    snapshot: ApartmentSnapshot,
    apartmentId: Long,
    allBills: List<UtilityBillDetails>,
    templates: List<UtilityTemplate>,
    today: LocalDate = LocalDate.now(),
): YearMonth {
    val currentMonth = YearMonth.from(today)
    val previousMonth = currentMonth.minusMonths(1)
    val prevKey = previousMonth.toUtilityKey()
    val curKey = currentMonth.toUtilityKey()

    val prevSummary = buildUtilityMonthlySummary(allBills, templates, prevKey)
    val curSummary = buildUtilityMonthlySummary(allBills, templates, curKey)
    val curHasEntered = curSummary.entries.any { it is UtilityMonthlyEntry.Entered }

    val meterIds = snapshot.meters.asSequence().filter { it.apartmentId == apartmentId }.map { it.id }.toSet()
    val registerIds = snapshot.registers.asSequence().filter { it.meterId in meterIds }.map { it.id }.toSet()
    val curStart = ReadingDates.encode(currentMonth.atDay(1))
    val curEnd = ReadingDates.encode(currentMonth.plusMonths(1).atDay(1))
    val curHasMeterActivity = snapshot.readings.any { it.registerId in registerIds && it.measuredAt in curStart until curEnd } ||
        snapshot.submissions.any { it.meterId in meterIds && it.month == curKey }

    if (curHasEntered || curHasMeterActivity) return currentMonth

    val prevUnpaid = (prevSummary.totalAccruedKopecks - prevSummary.totalPaidKopecks).coerceAtLeast(0L)
    if (prevUnpaid > 0L) return previousMonth

    if (today.dayOfMonth <= UtilityCycle.PAYMENT_WINDOW_END_DAY) {
        val prevStart = ReadingDates.encode(previousMonth.atDay(1))
        val prevHasMeterActivity = snapshot.readings.any { it.registerId in registerIds && it.measuredAt in prevStart until curStart } ||
            snapshot.submissions.any { it.meterId in meterIds && it.month == prevKey }
        if (prevSummary.entries.isNotEmpty() || prevHasMeterActivity) {
            return previousMonth
        }
    }
    return currentMonth
}

internal fun defaultSubmissionMonth(
    readings: List<MeterReading>,
    today: LocalDate = LocalDate.now(),
): YearMonth {
    val currentMonth = YearMonth.from(today)
    if (today.dayOfMonth <= UtilityCycle.PAYMENT_WINDOW_END_DAY && readings.isNotEmpty()) {
        val latest = readings.maxByOrNull { it.measuredAt }
        if (latest != null) {
            val measuredMonth = YearMonth.from(ReadingDates.decode(latest.measuredAt))
            if (measuredMonth == currentMonth.minusMonths(1)) {
                return measuredMonth
            }
        }
    }
    return currentMonth
}

private fun YearMonth.toUtilityKey(): Int = year * 100 + monthValue
