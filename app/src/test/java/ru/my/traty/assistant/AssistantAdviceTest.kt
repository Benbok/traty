package ru.my.traty.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.my.traty.data.Category
import ru.my.traty.data.CategoryWithSubs
import ru.my.traty.data.Expense
import ru.my.traty.data.ExpenseSource
import ru.my.traty.data.ExpenseWithCategory
import java.time.LocalDate
import java.time.ZoneOffset

class AssistantAdviceTest {
    private val zone = ZoneOffset.UTC
    private val today = LocalDate.of(2026, 11, 14)
    private var nextId = 1L

    private val categories = listOf(
        CategoryWithSubs(Category(id = 1, name = "Продукты", emoji = "🛒"), emptyList()),
        CategoryWithSubs(Category(id = 2, name = "Кафе", emoji = "☕"), emptyList()),
        CategoryWithSubs(Category(id = 3, name = "Техника", emoji = "💻"), emptyList()),
    )

    private fun nov(d: Int) = LocalDate.of(2026, 11, d)
    private fun oct(d: Int) = LocalDate.of(2026, 10, d)

    private fun exp(
        date: LocalDate,
        rub: Long,
        cat: Long = 1,
        name: String = "Продукты",
        place: String? = null,
        source: String = ExpenseSource.MANUAL,
    ) = ExpenseWithCategory(
        Expense(
            id = nextId++,
            amountKopecks = rub * 100,
            categoryId = cat,
            place = place,
            source = source,
            timestamp = date.atTime(12, 0).toInstant(zone).toEpochMilli(),
        ),
        categoryName = name,
        categoryEmoji = "",
        subcategoryName = null,
    )

    private fun runAdvice(
        expenses: List<ExpenseWithCategory>,
        day: LocalDate = today,
        cancelledExpenseIds: Set<Long> = emptySet(),
    ): AssistantData {
        val ctx = AssistantContext(
            expenses = expenses,
            incomes = emptyList(),
            recurring = emptyList(),
            today = day,
            startDay = 1,
            zone = zone,
            categories = categories,
            cancelledExpenseIds = cancelledExpenseIds,
        )
        return AssistantEngine.run(AssistantQuery(intent = Intents.ADVICE), ctx)
    }

    @Test
    fun emptyHistoryExplainsThereIsNothingToCompare() {
        val d = runAdvice(emptyList())
        assertTrue(d.facts, "трат пока нет" in d.facts)
        assertFalse(d.facts, "Выросло сильнее всего" in d.facts)
        assertTrue(d.expenseIds.isEmpty())
    }

    @Test
    fun currentPeriodOnlyHistoryShowsKnownSpendingWithoutGrowthClaim() {
        val rows = listOf(
            exp(nov(5), 2_000, cat = 1, name = "Продукты"),
            exp(nov(10), 1_500, cat = 2, name = "Кафе"),
        )
        val d = runAdvice(rows)
        assertTrue(d.facts, "5 ноября" in d.facts)
        assertTrue(d.facts, "Прошлого периода для сравнения ещё нет" in d.facts)
        assertTrue(d.facts, "Продукты: 2" in d.facts)
        assertFalse(d.facts, "Выросло сильнее всего" in d.facts)
    }

    @Test
    fun incompletePreviousWindowDoesNotReportGrowthAndExplainsAvailableHistory() {
        val rows = listOf(
            // Записи начинаются 10 октября, а сопоставимое окно 1–14 октября неполное
            exp(oct(10), 1_000, cat = 1, name = "Продукты"),
            exp(oct(25), 2_500, cat = 1, name = "Продукты"),
            exp(nov(3), 4_000, cat = 1, name = "Продукты"),
            exp(nov(11), 3_000, cat = 1, name = "Продукты"),
        )
        val d = runAdvice(rows)
        assertTrue(d.facts, "10 октября" in d.facts)
        assertTrue(d.facts, "не хватает начала прошлого периода" in d.facts)
        assertTrue(d.facts, "Доступно для ориентира" in d.facts)
        assertFalse(d.facts, "Выросло сильнее всего" in d.facts)
    }

    @Test
    fun earlyDaysOfCurrentPeriodWaitForEnoughDaysBeforeEvaluatingGrowth() {
        val rows = listOf(
            exp(oct(1), 500, cat = 1, name = "Продукты"),
            exp(oct(20), 4_500, cat = 1, name = "Продукты"),
            exp(nov(2), 3_000, cat = 1, name = "Продукты"),
        )
        val d = runAdvice(rows, day = nov(2))
        assertTrue(d.facts, "прошло 2 дня" in d.facts)
        assertTrue(d.facts, "Для ориентира доступен полный прошлый период" in d.facts)
        assertFalse(d.facts, "Выросло сильнее всего" in d.facts)
    }

    @Test
    fun singleLargePurchaseGrowthIsExplainedAndNotTreatedAsRecurringGrowth() {
        val rows = listOf(
            exp(oct(1), 1_000, cat = 3, name = "Техника"),
            exp(oct(8), 1_000, cat = 3, name = "Техника"),
            exp(nov(3), 1_000, cat = 3, name = "Техника", place = "Кабель"),
            exp(nov(10), 15_000, cat = 3, name = "Техника", place = "Монитор"),
        )
        val d = runAdvice(rows)
        assertFalse(d.facts, "Выросло сильнее всего" in d.facts)
        assertTrue(d.facts, "одной крупной покупкой" in d.facts)
        assertTrue(d.facts, "Монитор" in d.facts)
        assertTrue(d.facts, "повторяющиеся траты не выросли" in d.facts)
    }

    @Test
    fun repeatedCategoryGrowthIncludesCountsAveragesAndSupportingIds() {
        val rows = listOf(
            exp(oct(1), 500, cat = 2, name = "Кафе"),
            exp(oct(7), 500, cat = 2, name = "Кафе"),
            exp(nov(2), 900, cat = 2, name = "Кафе"),
            exp(nov(5), 900, cat = 2, name = "Кафе"),
            exp(nov(9), 900, cat = 2, name = "Кафе"),
            exp(nov(12), 900, cat = 2, name = "Кафе"),
        )
        val d = runAdvice(rows)
        assertTrue(d.facts, "Выросло сильнее всего" in d.facts)
        assertTrue(d.facts, "Кафе" in d.facts)
        assertTrue(d.facts, "записей: 4 и 2" in d.facts)
        assertEquals(4, d.expenseIds.size)
    }

    @Test
    fun separatesOneOffLargePurchaseFromRepeatedGrowthInAnotherCategory() {
        val rows = listOf(
            exp(oct(1), 1_000, cat = 3, name = "Техника"),
            exp(oct(2), 500, cat = 2, name = "Кафе"),
            exp(oct(6), 500, cat = 2, name = "Кафе"),
            exp(nov(4), 10_000, cat = 3, name = "Техника", place = "Ноутбук"),
            exp(nov(3), 800, cat = 2, name = "Кафе"),
            exp(nov(6), 800, cat = 2, name = "Кафе"),
            exp(nov(9), 800, cat = 2, name = "Кафе"),
            exp(nov(12), 800, cat = 2, name = "Кафе"),
        )
        val d = runAdvice(rows)
        assertTrue(d.facts, "Выросло сильнее всего" in d.facts)
        assertTrue(d.facts, "Кафе" in d.facts)
        assertTrue(d.facts, "Техника" in d.facts && "одной крупной покупкой" in d.facts)
    }

    @Test
    fun cancelledPurchaseGoalAndContributionsAreExcludedFromAdvice() {
        val cancelledContribution = exp(nov(6), 8_000, cat = 3, name = "Техника")
        val normalSaving = exp(nov(7), 5_000, cat = 3, name = "Техника", source = ExpenseSource.PURCHASE_CONTRIBUTION)
        val rows = listOf(
            exp(oct(1), 1_000, cat = 1, name = "Продукты"),
            exp(nov(4), 1_000, cat = 1, name = "Продукты"),
            cancelledContribution,
            normalSaving,
        )
        val d = runAdvice(rows, cancelledExpenseIds = setOf(cancelledContribution.expense.id))
        assertTrue(d.facts, "потрачено 1" in d.facts)
        assertFalse(d.facts, "Техника" in d.facts)
    }
}
