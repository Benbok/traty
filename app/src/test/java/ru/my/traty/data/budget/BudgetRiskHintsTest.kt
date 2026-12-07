package ru.my.traty.data.budget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.my.traty.data.insights.InMemoryHintStore
import ru.my.traty.data.period.BillingPeriod
import ru.my.traty.data.weekly.TaskSpend
import ru.my.traty.data.weekly.WeeklyTask
import ru.my.traty.data.weekly.WeeklyTaskType
import ru.my.traty.data.weekly.Weeks
import java.time.LocalDate

class BudgetRiskHintsTest {
    private val today = LocalDate.of(2026, 11, 15)
    private val period = BillingPeriod.containing(today, 1)
    private val budgets = listOf(Budget(id = 1, categoryId = 1, month = PlanMonth.of(period), amountKopecks = 1_000_000L))

    private fun spend(rub: Long, date: LocalDate = today, cat: Long = 1L) =
        PlanSpend(cat, null, rub * 100, date)

    @Test
    fun triggersOnceWhenFirstEnteringRiskAndAgainWhenExceeding() {
        val store = InMemoryHintStore()
        // Было 5 000 из 10 000 (OK) -> добавили ещё 3 500 -> 8 500 (NEAR 85%)
        val first = BudgetRiskHints.detect(
            beforePeriodSpends = listOf(spend(5_000)),
            afterPeriodSpends = listOf(spend(5_000), spend(3_500)),
            budgets = budgets,
            totals = emptyList(),
            period = period,
            today = today,
            nameOf = { "Кафе" },
            seen = store.seen(),
        )
        val hint1 = first.hintText
        assertNotNull(hint1)
        assertTrue(hint1!!, "85 %" in hint1)
        store.mark(first.keysToMark)

        // Ещё 500 -> 9 000 (всё ещё NEAR): повторно не показывается
        val second = BudgetRiskHints.detect(
            beforePeriodSpends = listOf(spend(8_500)),
            afterPeriodSpends = listOf(spend(9_000)),
            budgets = budgets,
            totals = emptyList(),
            period = period,
            today = today,
            nameOf = { "Кафе" },
            seen = store.seen(),
        )
        assertNull(second.hintText)

        // Ещё 1 500 -> 10 500 (OVER): новый уровень превышения показывается один раз
        val over = BudgetRiskHints.detect(
            beforePeriodSpends = listOf(spend(9_000)),
            afterPeriodSpends = listOf(spend(10_500)),
            budgets = budgets,
            totals = emptyList(),
            period = period,
            today = today,
            nameOf = { "Кафе" },
            seen = store.seen(),
        )
        assertNotNull(over.hintText)
        assertTrue(over.hintText!!, "превышен" in over.hintText!!)
        store.mark(over.keysToMark)

        // Уменьшили трату и снова увеличили: повторно в этом же месяце не срабатывает
        val repeatOver = BudgetRiskHints.detect(
            beforePeriodSpends = listOf(spend(7_000)),
            afterPeriodSpends = listOf(spend(11_000)),
            budgets = budgets,
            totals = emptyList(),
            period = period,
            today = today,
            nameOf = { "Кафе" },
            seen = store.seen(),
        )
        assertNull(repeatOver.hintText)

        // В новом периоде подсказка снова работает
        val nextDay = LocalDate.of(2026, 12, 10)
        val nextPeriod = BillingPeriod.containing(nextDay, 1)
        val nextBudgets = listOf(Budget(id = 1, categoryId = 1, month = PlanMonth.of(period), amountKopecks = 1_000_000L, repeats = true))
        val nextMonthHint = BudgetRiskHints.detect(
            beforePeriodSpends = listOf(spend(2_500, nextDay)),
            afterPeriodSpends = listOf(spend(8_500, nextDay)),
            budgets = nextBudgets,
            totals = emptyList(),
            period = nextPeriod,
            today = nextDay,
            nameOf = { "Кафе" },
            seen = store.seen(),
        )
        assertNotNull(nextMonthHint.hintText)
    }

    @Test
    fun detectsWeeklyTaskRiskAndBaselineSuppressesImportedThresholds() {
        val weekStart = Weeks.monday(today)
        val task = WeeklyTask(
            id = 7L,
            weekStart = weekStart.toEpochDay(),
            type = WeeklyTaskType.CATEGORY_LIMIT.name,
            categoryId = 2L,
            title = "«Доставка» — не больше 2 000 ₽",
            target = 200_000L,
            usual = 250_000L,
            usualKopecks = 250_000L,
        )
        val store = InMemoryHintStore()
        // Базовая синхронизация после импорта: 85% уже достигнуто -> помечается молча
        val baseline = BudgetRiskHints.baselineKeys(
            periodSpends = listOf(spend(8_500)),
            budgets = budgets,
            totals = emptyList(),
            period = period,
            today = today,
            nameOf = { "Кафе" },
            weekSpends = listOf(TaskSpend(2L, 170_000L, today)),
            weeklyTasks = listOf(task),
        )
        store.mark(baseline)
        assertEquals(2, baseline.size)

        // Повторное достижение 90% не шумит
        val blocked = BudgetRiskHints.detect(
            beforePeriodSpends = listOf(spend(8_500)),
            afterPeriodSpends = listOf(spend(9_000)),
            budgets = budgets,
            totals = emptyList(),
            period = period,
            today = today,
            nameOf = { "Кафе" },
            beforeWeekSpends = listOf(TaskSpend(2L, 170_000L, today)),
            afterWeekSpends = listOf(TaskSpend(2L, 180_000L, today)),
            weeklyTasks = listOf(task),
            weeklyCategoryName = { "Доставка" },
            seen = store.seen(),
        )
        assertNull(blocked.hintText)

        // Превышение недельной задачи (ранее не было) -> срабатывает один раз
        val weeklyOver = BudgetRiskHints.detect(
            beforePeriodSpends = emptyList(),
            afterPeriodSpends = emptyList(),
            budgets = emptyList(),
            totals = emptyList(),
            period = period,
            today = today,
            nameOf = { null },
            beforeWeekSpends = listOf(TaskSpend(2L, 180_000L, today)),
            afterWeekSpends = listOf(TaskSpend(2L, 220_000L, today)),
            weeklyTasks = listOf(task),
            weeklyCategoryName = { "Доставка" },
            seen = store.seen(),
        )
        assertNotNull(weeklyOver.hintText)
        assertTrue(weeklyOver.hintText!!, "Недельная задача «Доставка»" in weeklyOver.hintText!!)
    }
}
