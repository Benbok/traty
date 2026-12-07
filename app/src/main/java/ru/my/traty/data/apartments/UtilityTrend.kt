package ru.my.traty.data.apartments

import ru.my.traty.data.normalizeName
import java.time.YearMonth

internal data class UtilityTrendTarget(val billTitle: String, val chargeName: String) {
    val billKey: String = trendNameKey(billTitle)
    val chargeKey: String = trendNameKey(chargeName)
}

private fun trendNameKey(name: String): String = normalizeName(name, Int.MAX_VALUE).lowercase()

internal data class UtilityTrendInterval(
    val meterId: Long,
    val registerCode: String,
    val from: Long,
    val to: Long,
    val startMilli: Long,
    val endMilli: Long,
    val fromSubmission: Boolean,
) {
    val milli: Long get() = endMilli - startMilli
}

internal data class UtilityTrendPoint(
    val month: Int,
    val amountKopecks: Long,
    val changeKopecks: Long?,
    val resource: ResourceType?,
    val consumptionMilli: Long?,
    val unitPriceKopecks: Long?,
    val intervals: List<UtilityTrendInterval>,
    val input: UtilityTrendMonthInput?,
) {
    val unit: String? get() = resource?.unit
    val billedVolumeMilli: Long? get() = input?.takeIf { it.billedResource == resource?.name }?.billedVolumeMilli
}

internal fun trendResource(meters: List<Meter>): ResourceType? {
    val kinds = meters.map { meter ->
        when (meter.resource) {
            ResourceType.COLD_WATER.name, ResourceType.HOT_WATER.name -> ResourceType.COLD_WATER
            ResourceType.GAS.name -> ResourceType.GAS
            ResourceType.ELECTRICITY.name -> ResourceType.ELECTRICITY
            else -> null
        }
    }
    return kinds.distinct().singleOrNull()
}

internal fun buildUtilityTrend(
    apartmentId: Long,
    target: UtilityTrendTarget,
    bills: List<UtilityBillDetails>,
    snapshot: ApartmentSnapshot,
    links: List<UtilityTrendMeterLink>,
    inputs: List<UtilityTrendMonthInput>,
): List<UtilityTrendPoint> {
    val billKey = target.billKey
    val chargeKey = target.chargeKey
    val matching = bills.asSequence().filter { it.bill.apartmentId == apartmentId && trendNameKey(it.bill.title) == billKey }
        .flatMap { details -> details.charges.asSequence().map { details.bill.month to it } }
        .filter { (_, charge) -> trendNameKey(charge.name) == chargeKey }
        .groupBy({ it.first }, { it.second.amountKopecks })
        .mapValues { (_, amounts) -> amounts.sum() }
    val selectedIds = links.filter { it.apartmentId == apartmentId && it.billKey == billKey && it.chargeKey == chargeKey }
        .mapTo(hashSetOf()) { it.registerId }
    val meters = snapshot.meters.filter { it.apartmentId == apartmentId }.associateBy { it.id }
    val registers = snapshot.registers.filter { it.id in selectedIds && it.meterId in meters }
    val resource = trendResource(registers.map { meters.getValue(it.meterId) })
    val byMonth = inputs.filter { it.apartmentId == apartmentId && it.billKey == billKey && it.chargeKey == chargeKey }
        .associateBy { it.month }
    val readings = snapshot.readings.groupBy { it.registerId }.mapValues { (_, values) -> values.sortedBy { it.measuredAt } }
    val submissions = snapshot.submissions.associateBy { it.id }
    val marked = snapshot.submissionReadings.mapNotNull { link ->
        submissions[link.submissionId]?.let { it.month to link.readingId }
    }.groupBy({ it.first }, { it.second }).mapValues { (_, ids) -> ids.toHashSet() }
    val markedForAnyMonth = marked.values.flatten().toHashSet()

    return matching.keys.sortedDescending().map { month ->
        val calendarMonth = YearMonth.of(month / 100, month % 100)
        val previous = calendarMonth.minusMonths(1)
        val previousKey = previous.year * 100 + previous.monthValue
        val amount = matching.getValue(month)
        val input = byMonth[month]
        val monthReadings = marked[month].orEmpty()
        val from = input?.from ?: ReadingDates.encode(calendarMonth.atDay(1))
        val to = input?.to ?: ReadingDates.encode(calendarMonth.atEndOfMonth())
        val participating = registers.filter { register ->
            val meter = meters.getValue(register.meterId)
            val expectedInPeriod = meter.accountingTo?.let { it >= from } != false &&
                meter.accountingFrom?.let { it <= to } != false
            expectedInPeriod || (input?.from == null && readings[register.id].orEmpty().any { it.id in monthReadings })
        }
        val intervals = participating.mapNotNull { register ->
            trendInterval(
                register, readings[register.id].orEmpty(), monthReadings, marked[previousKey].orEmpty(),
                markedForAnyMonth, calendarMonth, input,
            )
        }
        val consumption = intervals.takeIf {
            resource != null && it.isNotEmpty() && it.size == participating.size && registers.size == selectedIds.size
        }?.let { values ->
            runCatching { values.fold(0L) { total, interval -> Math.addExact(total, interval.milli) } }.getOrNull()
        }
        UtilityTrendPoint(
            month = month,
            amountKopecks = amount,
            changeKopecks = matching[previousKey]?.let {
                runCatching { Math.subtractExact(amount, it) }.getOrNull()
            },
            resource = resource,
            consumptionMilli = consumption,
            unitPriceKopecks = utilityUnitPrice(amount, consumption),
            intervals = intervals,
            input = input,
        )
    }
}

private fun trendInterval(
    register: MeterRegister,
    readings: List<MeterReading>,
    marked: Set<Long>,
    previouslyMarked: Set<Long>,
    markedForAnyMonth: Set<Long>,
    month: YearMonth,
    input: UtilityTrendMonthInput?,
): UtilityTrendInterval? {
    val endOfMonth = ReadingDates.encode(month.atEndOfMonth())
    val startOfMonth = ReadingDates.encode(month.atDay(1))
    val submitted = readings.lastOrNull { it.id in marked }
    val exactFrom = input?.from
    val exactTo = input?.to
    val end = if (exactTo != null) readings.lastOrNull { it.measuredAt == exactTo }
        else submitted ?: readings.lastOrNull { it.measuredAt in startOfMonth..endOfMonth && it.id !in markedForAnyMonth }
    if (end == null) return null
    val endMonth = YearMonth.from(ReadingDates.decode(end.measuredAt))
    val earliestStart = ReadingDates.encode(endMonth.minusMonths(1).atDay(1))
    val latestStart = ReadingDates.encode(endMonth.atDay(1))
    val start = if (exactFrom != null) readings.lastOrNull { it.measuredAt == exactFrom }
        else readings.lastOrNull { it.measuredAt < end.measuredAt && it.id in previouslyMarked }
            ?: readings.lastOrNull { it.measuredAt in earliestStart until latestStart }
    if (start == null || start.measuredAt >= end.measuredAt || start.valueMilli > end.valueMilli) return null
    return UtilityTrendInterval(
        register.meterId, register.code, start.measuredAt, end.measuredAt,
        start.valueMilli, end.valueMilli, exactTo == null && submitted != null,
    )
}
