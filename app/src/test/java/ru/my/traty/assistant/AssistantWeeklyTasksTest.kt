package ru.my.traty.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.my.traty.data.Category
import ru.my.traty.data.CategoryWithSubs
import ru.my.traty.data.Expense
import ru.my.traty.data.ExpenseSource
import ru.my.traty.data.ExpenseWithCategory
import ru.my.traty.data.weekly.TaskSpend
import ru.my.traty.data.weekly.TaskState
import ru.my.traty.data.weekly.WeeklyTask
import ru.my.traty.data.weekly.WeeklyTaskEvaluation
import ru.my.traty.data.weekly.WeeklyTaskType
import ru.my.traty.data.weekly.Weeks
import java.time.LocalDate
import java.time.ZoneOffset

class AssistantWeeklyTasksTest {
    private val zone = ZoneOffset.UTC
    private val monday = LocalDate.of(2026, 11, 16)
    private val today = monday.plusDays(2) // среда, 18 ноября
    private var nextId = 1L

    private val categories = listOf(
        CategoryWithSubs(Category(id = 1, name = "Продукты", emoji = "🛒"), emptyList()),
        CategoryWithSubs(Category(id = 2, name = "Кафе", emoji = "☕"), emptyList()),
    )

    private fun exp(
        date: LocalDate,
        rub: Long,
        cat: Long = 2,
        name: String = "Кафе",
    ) = ExpenseWithCategory(
        Expense(
            id = nextId++,
            amountKopecks = rub * 100,
            categoryId = cat,
            source = ExpenseSource.MANUAL,
            timestamp = date.atTime(12, 0).toInstant(zone).toEpochMilli(),
        ),
        categoryName = name,
        categoryEmoji = "☕",
        subcategoryName = null,
    )

    private fun historyForCafe(weeks: Int, rubPerWeek: Long): List<ExpenseWithCategory> =
        (1..weeks).flatMap { w ->
            val start = monday.minusWeeks(w.toLong())
            listOf(
                exp(start, rubPerWeek / 2),
                exp(start.plusDays(3), rubPerWeek / 2),
            )
        }

    @Test
    fun offlineRulesRecognizeWeeklyTaskAndWeeklyResult() {
        val taskQuery = QuestionRules.guess("Хочу меньше тратить на Кафе", categories)
        assertEquals(Intents.WEEKLY_TASK, taskQuery?.intent)
        assertEquals(listOf("Кафе"), taskQuery?.categories)

        val resultQuery = QuestionRules.guess("Итог недели", categories)
        assertEquals(Intents.WEEKLY_RESULT, resultQuery?.intent)

        val adviceQuery = QuestionRules.guess("Где я могу сэкономить?", categories)
        assertEquals(Intents.ADVICE, adviceQuery?.intent)
    }

    @Test
    fun proposesWeeklyTaskForChosenCategoryWithSavedBaseline() {
        val ctx = AssistantContext(
            expenses = historyForCafe(weeks = 4, rubPerWeek = 2_500),
            incomes = emptyList(),
            recurring = emptyList(),
            today = today,
            startDay = 1,
            zone = zone,
            categories = categories,
        )
        val d = AssistantEngine.run(AssistantQuery(intent = Intents.WEEKLY_TASK, categories = listOf("Кафе")), ctx)
        val p = d.weeklyTaskProposals.single()
        assertEquals(2L, p.categoryId)
        assertEquals(250_000L, p.usualKopecks)
        assertEquals(200_000L, p.targetKopecks) // 2500 * 0.8 = 2000
        assertEquals(monday.toEpochDay(), p.weekStartEpochDay)
        assertTrue(d.facts, "Сохранённая база" in d.facts)
        assertTrue(d.facts, "подтверждения" in d.facts)
    }

    @Test
    fun adviceProposesWeeklyTaskWhenRepeatedGrowthDetected() {
        val rows = listOf(
            exp(LocalDate.of(2026, 10, 1), 600),
            exp(LocalDate.of(2026, 10, 10), 600),
            exp(LocalDate.of(2026, 10, 20), 600),
            exp(LocalDate.of(2026, 11, 2), 1_200),
            exp(LocalDate.of(2026, 11, 6), 1_200),
            exp(LocalDate.of(2026, 11, 10), 1_200),
            exp(LocalDate.of(2026, 11, 12), 1_200),
            exp(LocalDate.of(2026, 11, 14), 1_200),
            exp(LocalDate.of(2026, 11, 15), 1_200),
        )
        val ctx = AssistantContext(
            expenses = rows,
            incomes = emptyList(),
            recurring = emptyList(),
            today = today,
            startDay = 1,
            zone = zone,
            categories = categories,
        )
        val d = AssistantEngine.run(AssistantQuery(intent = Intents.ADVICE), ctx)
        assertEquals(1, d.weeklyTaskProposals.size)
        assertEquals("Кафе", d.weeklyTaskProposals.single().categoryName)
    }

    @Test
    fun finishedWeekResultShowsCountSumCompletionAndDiffAgainstSavedBaseline() {
        val task = WeeklyTask(
            id = 10,
            weekStart = monday.toEpochDay(),
            type = WeeklyTaskType.CATEGORY_LIMIT.name,
            categoryId = 2L,
            title = "«Кафе» — не больше 2 000 ₽",
            target = 200_000L,
            usual = 250_000L,
            usualKopecks = 250_000L,
        )
        val weekExpenses = listOf(
            exp(monday, 700),
            exp(monday.plusDays(2), 800),
        )
        val nextWeekMonday = monday.plusWeeks(1)
        val ctx = AssistantContext(
            expenses = weekExpenses,
            incomes = emptyList(),
            recurring = emptyList(),
            today = nextWeekMonday,
            startDay = 1,
            zone = zone,
            categories = categories,
            weeklyTasks = listOf(task),
        )
        val d = AssistantEngine.run(AssistantQuery(intent = Intents.WEEKLY_RESULT), ctx)
        assertEquals("Выполнена", d.headline)
        assertTrue(d.facts, "выполнена" in d.facts)
        assertTrue(d.facts, "2 записи" in d.facts)
        assertTrue(d.facts, "1" in d.facts && "500" in d.facts)
        assertTrue(d.facts, "меньше сохранённой базы" in d.facts)
        assertEquals(2, d.expenseIds.size)
    }

    @Test
    fun finishedWeekWithoutAnyRecordsExplainsInsufficientData() {
        val task = WeeklyTask(
            id = 11,
            weekStart = monday.toEpochDay(),
            type = WeeklyTaskType.CATEGORY_LIMIT.name,
            categoryId = 2L,
            title = "«Кафе» — не больше 2 000 ₽",
            target = 200_000L,
            usual = 250_000L,
            usualKopecks = 250_000L,
        )
        val nextWeekMonday = monday.plusWeeks(1)
        val outcome = WeeklyTaskEvaluation.evaluate(task, emptyList(), nextWeekMonday)
        assertFalse(outcome.hasEnoughData)
        assertNull(outcome.diffFromUsualKopecks)

        val ctx = AssistantContext(
            expenses = emptyList(),
            incomes = emptyList(),
            recurring = emptyList(),
            today = nextWeekMonday,
            startDay = 1,
            zone = zone,
            categories = categories,
            weeklyTasks = listOf(task),
        )
        val d = AssistantEngine.run(AssistantQuery(intent = Intents.WEEKLY_RESULT), ctx)
        assertEquals("Недостаточно данных", d.headline)
        assertTrue(d.facts, "данных для вывода недостаточно" in d.facts)
        assertFalse(d.facts, "выполнена" in d.facts)
    }

    @Test
    fun zeroInTargetCategoryWhileOtherCategoriesRecordedCountsAsDoneWithSavings() {
        val task = WeeklyTask(
            id = 12,
            weekStart = monday.toEpochDay(),
            type = WeeklyTaskType.CATEGORY_LIMIT.name,
            categoryId = 2L,
            title = "«Кафе» — не больше 2 000 ₽",
            target = 200_000L,
            usual = 250_000L,
            usualKopecks = 250_000L,
        )
        val spends = listOf(TaskSpend(categoryId = 1L, amountKopecks = 120_000L, date = monday.plusDays(1)))
        val outcome = WeeklyTaskEvaluation.evaluate(task, spends, monday.plusWeeks(1))
        assertTrue(outcome.hasEnoughData)
        assertEquals(TaskState.DONE, outcome.state)
        assertEquals(0, outcome.expenseCount)
        assertEquals(0L, outcome.spentKopecks)
        assertEquals(-250_000L, outcome.diffFromUsualKopecks)
    }

    @Test
    fun shortHistoryWithoutAmountAsksToSpecifyLimit() {
        val ctx = AssistantContext(
            expenses = listOf(exp(Weeks.monday(today).minusDays(2), 500)),
            incomes = emptyList(),
            recurring = emptyList(),
            today = today,
            startDay = 1,
            zone = zone,
            categories = categories,
        )
        val d = AssistantEngine.run(AssistantQuery(intent = Intents.WEEKLY_TASK, categories = listOf("Кафе")), ctx)
        assertTrue(d.weeklyTaskProposals.isEmpty())
        assertTrue(d.facts, "недостаточно" in d.facts)
    }
}
