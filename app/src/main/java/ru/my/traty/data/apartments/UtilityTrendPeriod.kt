package ru.my.traty.data.apartments

import java.math.BigDecimal
import java.math.RoundingMode

internal data class UtilityTrendPeriod(
    val points: List<UtilityTrendPoint>,
    val totalAmountKopecks: Long?,
    val measuredMonths: Int,
    val hasOverlappingReadings: Boolean,
    val resource: ResourceType?,
    val consumptionMilli: Long?,
    val unitPriceKopecks: Long?,
    val priceChange: UtilityPriceChange?,
)

internal data class UtilityPriceChange(val fromMonth: Int, val toMonth: Int, val percent: BigDecimal)

internal fun summarizeUtilityTrendPeriod(points: List<UtilityTrendPoint>, from: Int, to: Int): UtilityTrendPeriod {
    val selected = points.filter { it.month in from..to }.sortedBy { it.month }
    val resource = selected.mapNotNull { it.resource }.distinct().singleOrNull()
    val measured = selected.filter { resource != null && it.resource == resource && it.consumptionMilli != null }
    val hasOverlaps = hasOverlappingReadings(measured)
    val consumption = if (hasOverlaps) null else sumTrendValues(measured.mapNotNull { it.consumptionMilli })
    val measuredAmount = sumTrendValues(measured.map { it.amountKopecks })
    val withPrice = measured.filter { (it.consumptionMilli ?: 0L) > 0L }
    return UtilityTrendPeriod(
        points = selected,
        totalAmountKopecks = sumTrendValues(selected.map { it.amountKopecks }),
        measuredMonths = measured.size,
        hasOverlappingReadings = hasOverlaps,
        resource = resource,
        consumptionMilli = consumption,
        unitPriceKopecks = if (measuredAmount != null) utilityUnitPrice(measuredAmount, consumption) else null,
        priceChange = compareUtilityPrices(withPrice),
    )
}

private fun hasOverlappingReadings(points: List<UtilityTrendPoint>): Boolean =
    points.flatMap { it.intervals }.groupBy { it.meterId to it.registerCode }.values.any { intervals ->
        intervals.sortedBy { it.from }.zipWithNext().any { (previous, next) -> previous.to > next.from }
    }

internal fun utilityUnitPrice(amountKopecks: Long, consumptionMilli: Long?): Long? {
    if (consumptionMilli == null || consumptionMilli <= 0L) return null
    return runCatching {
        BigDecimal.valueOf(amountKopecks).divide(BigDecimal.valueOf(consumptionMilli, 3), 0, RoundingMode.HALF_UP)
            .longValueExact()
    }.getOrNull()
}

private fun sumTrendValues(values: List<Long>): Long? =
    values.takeUnless { it.isEmpty() }?.let { amounts ->
        runCatching { amounts.fold(0L, Math::addExact) }.getOrNull()
    }

private fun compareUtilityPrices(months: List<UtilityTrendPoint>): UtilityPriceChange? {
    if (months.size < 2) return null
    val first = months.first()
    val last = months.last()
    if (first.amountKopecks <= 0L || last.amountKopecks < 0L) return null
    val firstVolume = first.consumptionMilli ?: return null
    val lastVolume = last.consumptionMilli ?: return null
    val base = BigDecimal.valueOf(first.amountKopecks).multiply(BigDecimal.valueOf(lastVolume))
    val current = BigDecimal.valueOf(last.amountKopecks).multiply(BigDecimal.valueOf(firstVolume))
    val percent = current.subtract(base).movePointRight(2).divide(base, 1, RoundingMode.HALF_UP)
    return UtilityPriceChange(first.month, last.month, percent)
}
