package ru.my.traty.data.insights

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import ru.my.traty.data.Expense
import ru.my.traty.data.ExpenseSource
import ru.my.traty.data.ExpenseWithCategory
import java.time.LocalDate
import java.time.ZoneId

class StatsObservationsTest {
    private val zone = ZoneId.of("Europe/Moscow")
    private val start = LocalDate.of(2026, 12, 1)
    private val prior = LocalDate.of(2026, 11, 1)
    private val today = start.plusDays(2)

    @Test
    fun concentratedDayUsesOnlyRecordedSpendingInSelectedDays() {
        val rows = listOf(
            row(1, start, 175_000),
            row(2, start, 41_000),
            row(3, start.plusDays(1), 105_000),
            row(4, today, 129_000),
            row(5, start, 900_000, source = ExpenseSource.RECONCILE),
            row(6, start.plusDays(3), 700_000),
        )
        val report = build(rows, emptyList())
        val day = requireNotNull(report.concentratedDay)
        assertEquals(start, day.date)
        assertEquals(216_000L, day.amount)
        assertEquals(450_000L, day.total)
        assertEquals(48, day.percent)
        assertEquals(listOf(1L, 2L), day.rows.map { it.expense.id })
    }

    @Test
    fun doesNotPresentOneActiveDayOrAWeakConcentrationAsUnusual() {
        assertNull(build(listOf(row(1, start, 150_000)), emptyList()).concentratedDay)
        val equalDays = (0L..2L).map { row(it + 1, start.plusDays(it), 150_000) }
        assertNull(build(equalDays, emptyList()).concentratedDay)
    }

    @Test
    fun singleDayHighlightsItsLargestExpenseAndKeepsTheSupportingRows() {
        val report = StatsObservations.build(
            current = listOf(
                row(1, start, 40_000),
                row(2, today, 70_000, categoryId = 2),
                row(3, today, 24_000),
                row(4, today, 300_000, source = ExpenseSource.RECONCILE),
            ),
            previous = emptyList(),
            window = today..today,
            previousWindow = today.minusDays(1)..today.minusDays(1),
            today = today,
            zone = zone,
        )

        val selected = requireNotNull(report.selectedDay)
        assertEquals(today, selected.date)
        assertEquals(2L, selected.largest.expense.id)
        assertEquals(listOf(2L, 3L), selected.rows.map { it.expense.id })
        assertNull(report.concentratedDay)
    }

    @Test
    fun fixesOnlyTheDayFilterAndLeavesEmptyOrFutureDaysWithoutAnObservation() {
        assertNull(build(listOf(row(1, start, 150_000)), emptyList()).selectedDay)
        val tomorrow = today.plusDays(1)
        val future = StatsObservations.build(
            current = listOf(row(1, tomorrow, 150_000)),
            previous = emptyList(),
            window = tomorrow..tomorrow,
            previousWindow = today..today,
            today = today,
            zone = zone,
        )
        assertNull(future.selectedDay)
    }

    @Test
    fun ignoresPreviousExpensesAfterTheSameNumberOfDays() {
        val current = listOf(row(1, start, 280_000), row(2, today, 40_000))
        assertNull(build(current, listOf(row(3, prior.plusDays(7), 350_000))).categoryGrowth)

        val otherCategoryOnly = listOf(row(4, prior, 200_000, categoryId = 2))
        assertNull(build(current, otherCategoryOnly).categoryGrowth)
    }

    @Test
    fun largestCategoryGrowthShowsWhatRemainsWithoutTheLargestRecord() {
        val current = listOf(
            row(1, start, 150_000),
            row(2, today, 170_000),
            row(3, today, 180_000, categoryId = 2),
        )
        val previous = listOf(
            row(4, prior, 100_000),
            row(5, prior.plusDays(1), 80_000),
            row(6, prior.plusDays(1), 20_000, categoryId = 2),
            row(7, prior.plusDays(9), 400_000),
        )
        val growth = requireNotNull(build(current, previous).categoryGrowth)
        assertEquals(2L, growth.categoryId)
        assertEquals(160_000L, growth.difference)
        assertEquals(0L, growth.currentAmountWithoutLargest)
        assertEquals(listOf(3L), growth.currentRows.map { it.expense.id })
        assertEquals(prior..prior.plusDays(2), growth.previousWindow)
        assertEquals(start..today, growth.currentWindow)
    }

    @Test
    fun repeatedIncreaseIncludesCountsAndAverageValues() {
        val current = (1L..5L).map { row(it, today, 60_000) }
        val previous = listOf(row(6, prior, 50_000), row(7, prior.plusDays(2), 50_000))
        val growth = requireNotNull(build(current, previous).categoryGrowth)
        assertEquals(5, growth.currentRows.size)
        assertEquals(2, growth.previousCount)
        assertEquals(60_000L, growth.currentAverage)
        assertEquals(50_000L, growth.previousAverage)
        assertNull(growth.currentAmountWithoutLargest)
    }

    @Test
    fun shorterPreviousPeriodClipsBothWindowsForGrowth() {
        val end = start.plusDays(3)
        val result = StatsObservations.build(
            current = listOf(row(1, start, 280_000), row(2, end, 450_000)),
            previous = listOf(row(3, prior, 100_000)),
            window = start..end,
            previousWindow = prior..prior.plusDays(1),
            today = end,
            zone = zone,
        )
        val growth = result.categoryGrowth
        assertNotNull(growth)
        requireNotNull(growth)
        assertEquals(start..start.plusDays(1), growth.currentWindow)
        assertEquals(280_000L, growth.currentAmount)
    }

    private fun build(current: List<ExpenseWithCategory>, previous: List<ExpenseWithCategory>) =
        StatsObservations.build(current, previous, start..start.plusDays(30), prior..prior.plusDays(29), today, zone)

    private fun row(
        id: Long,
        date: LocalDate,
        amount: Long,
        categoryId: Long = 1,
        source: String = ExpenseSource.MANUAL,
    ) = ExpenseWithCategory(
        expense = Expense(
            id = id,
            amountKopecks = amount,
            categoryId = categoryId,
            timestamp = date.atTime(0, 30).atZone(zone).toInstant().toEpochMilli(),
            source = source,
        ),
        categoryName = if (categoryId == 1L) "Продукты" else "Транспорт",
        categoryEmoji = "",
        subcategoryName = null,
    )
}
