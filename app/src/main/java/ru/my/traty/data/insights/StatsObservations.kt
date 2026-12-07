package ru.my.traty.data.insights

import ru.my.traty.data.ExpenseSource
import ru.my.traty.data.ExpenseWithCategory
import ru.my.traty.data.isPurchaseGoalEntry
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

internal data class StatsObservationReport(
    val concentratedDay: ConcentratedSpendingDay? = null,
    val categoryGrowth: CategoryGrowth? = null,
    val selectedDay: SelectedSpendingDay? = null,
) {
    val hasObservations: Boolean
        get() = concentratedDay != null || categoryGrowth != null || selectedDay != null
}

internal data class SelectedSpendingDay(
    val date: LocalDate,
    val largest: ExpenseWithCategory,
    val rows: List<ExpenseWithCategory>,
)

internal data class ConcentratedSpendingDay(
    val date: LocalDate,
    val amount: Long,
    val total: Long,
    val percent: Int,
    val rows: List<ExpenseWithCategory>,
)

internal data class CategoryGrowth(
    val categoryId: Long,
    val name: String,
    val currentWindow: ClosedRange<LocalDate>,
    val previousWindow: ClosedRange<LocalDate>,
    val currentRows: List<ExpenseWithCategory>,
    val currentAmount: Long,
    val previousAmount: Long,
    val previousCount: Int,
    val currentAmountWithoutLargest: Long?,
) {
    val difference: Long get() = currentAmount - previousAmount
    val currentAverage: Long get() = currentAmount / currentRows.size
    val previousAverage: Long get() = previousAmount / previousCount
}

internal object StatsObservations {
    private const val MIN_DAY_SHARE = 0.4

    fun build(
        current: List<ExpenseWithCategory>,
        previous: List<ExpenseWithCategory>,
        window: ClosedRange<LocalDate>,
        previousWindow: ClosedRange<LocalDate>,
        today: LocalDate,
        zone: ZoneId,
    ): StatsObservationReport {
        val end = minOf(window.endInclusive, today)
        val days = ChronoUnit.DAYS.between(window.start, end)
        if (days < 0) return StatsObservationReport()

        val currentByDay = spendingByDay(current, window.start..end, zone)
        if (window.start == window.endInclusive) {
            val rows = currentByDay[window.start].orEmpty()
            val largest = rows.maxByOrNull { it.expense.amountKopecks } ?: return StatsObservationReport()
            return StatsObservationReport(selectedDay = SelectedSpendingDay(window.start, largest, rows))
        }
        val matchedDays = minOf(days, ChronoUnit.DAYS.between(previousWindow.start, previousWindow.endInclusive))
        val matchedCurrent = window.start..window.start.plusDays(matchedDays)
        val matchedPrevious = previousWindow.start..previousWindow.start.plusDays(matchedDays)
        val previousByDay = spendingByDay(previous, matchedPrevious, zone)
        val growth = if (matchedDays > 0 && previousByDay.isNotEmpty()) {
            largestGrowth(
                current = currentByDay.filterKeys { it in matchedCurrent }.values.flatten(),
                previous = previousByDay.values.flatten(),
                currentWindow = matchedCurrent,
                previousWindow = matchedPrevious,
            )
        } else null

        return StatsObservationReport(concentratedDay(currentByDay), growth)
    }

    private fun spendingByDay(
        rows: List<ExpenseWithCategory>,
        window: ClosedRange<LocalDate>,
        zone: ZoneId,
    ): Map<LocalDate, List<ExpenseWithCategory>> {
        val from = window.start.atStartOfDay(zone).toInstant().toEpochMilli()
        val until = window.endInclusive.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return rows.filter { row ->
            val expense = row.expense
            expense.timestamp >= from && expense.timestamp < until &&
                expense.amountKopecks > 0 && expense.source != ExpenseSource.RECONCILE && !expense.isPurchaseGoalEntry
        }.groupBy { Instant.ofEpochMilli(it.expense.timestamp).atZone(zone).toLocalDate() }
    }

    private fun concentratedDay(byDay: Map<LocalDate, List<ExpenseWithCategory>>): ConcentratedSpendingDay? {
        if (byDay.size < 2) return null
        val sums = byDay.mapValues { (_, rows) -> rows.total() }
        val largest = sums.entries.maxWithOrNull(
            compareBy<Map.Entry<LocalDate, Long>> { it.value }.thenBy { it.key },
        ) ?: return null
        val total = sums.values.sum()
        val share = largest.value.toDouble() / total
        if (share < MIN_DAY_SHARE) return null

        return ConcentratedSpendingDay(
            date = largest.key,
            amount = largest.value,
            total = total,
            percent = (share * 100).roundToInt(),
            rows = byDay.getValue(largest.key),
        )
    }

    internal fun categoryGrowths(
        current: List<ExpenseWithCategory>,
        previous: List<ExpenseWithCategory>,
        currentWindow: ClosedRange<LocalDate>,
        previousWindow: ClosedRange<LocalDate>,
        zone: ZoneId,
    ): List<CategoryGrowth> {
        val currentRows = spendingByDay(current, currentWindow, zone).values.flatten()
        val previousRows = spendingByDay(previous, previousWindow, zone).values.flatten()
        if (currentRows.isEmpty() || previousRows.isEmpty()) return emptyList()
        return categoryGrowthsFor(currentRows, previousRows, currentWindow, previousWindow)
    }

    private fun largestGrowth(
        current: List<ExpenseWithCategory>,
        previous: List<ExpenseWithCategory>,
        currentWindow: ClosedRange<LocalDate>,
        previousWindow: ClosedRange<LocalDate>,
    ): CategoryGrowth? = categoryGrowthsFor(current, previous, currentWindow, previousWindow).firstOrNull()

    private fun categoryGrowthsFor(
        current: List<ExpenseWithCategory>,
        previous: List<ExpenseWithCategory>,
        currentWindow: ClosedRange<LocalDate>,
        previousWindow: ClosedRange<LocalDate>,
    ): List<CategoryGrowth> {
        val previousByCategory = previous.groupBy { it.expense.categoryId }
        return current.groupBy { it.expense.categoryId }.mapNotNull { (id, rows) ->
            val earlier = previousByCategory[id] ?: return@mapNotNull null
            val currentAmount = rows.total()
            val previousAmount = earlier.total()
            val difference = currentAmount - previousAmount
            if (difference < Observations.CATEGORY_MIN_KOPECKS ||
                difference.toDouble() / previousAmount < Observations.CATEGORY_MIN_RATIO
            ) return@mapNotNull null

            val largest = rows.maxOf { it.expense.amountKopecks }
            CategoryGrowth(
                categoryId = id,
                name = rows.first().categoryName,
                currentWindow = currentWindow,
                previousWindow = previousWindow,
                currentRows = rows,
                currentAmount = currentAmount,
                previousAmount = previousAmount,
                previousCount = earlier.size,
                currentAmountWithoutLargest = (currentAmount - largest).takeIf { largest >= difference },
            )
        }.sortedWith(compareByDescending<CategoryGrowth> { it.difference }.thenBy { it.categoryId })
    }

    private fun List<ExpenseWithCategory>.total(): Long = sumOf { it.expense.amountKopecks }
}
