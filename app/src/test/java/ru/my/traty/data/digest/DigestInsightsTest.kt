package ru.my.traty.data.digest

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.my.traty.data.Expense
import ru.my.traty.data.ExpenseSource
import ru.my.traty.data.ExpenseWithCategory
import ru.my.traty.data.insights.InMemoryHintStore
import ru.my.traty.data.weekly.WeeklyTask
import ru.my.traty.data.weekly.WeeklyTaskType
import ru.my.traty.data.weekly.Weeks
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneOffset

class DigestInsightsTest {
    private val zone = ZoneOffset.UTC
    private val sunday = LocalDate.of(2026, 11, 22) // воскресенье
    private val weekMonday = Weeks.monday(sunday)
    private var nextId = 1L

    private fun exp(date: LocalDate, rub: Long, cat: Long = 1L, name: String = "Кафе") = ExpenseWithCategory(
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

    @Test
    fun includesWeeklyTaskResultAndWeekdayPatternAndDeduplicatesPerPeriod() {
        assertEquals(DayOfWeek.SUNDAY, sunday.dayOfWeek)
        val rows = ArrayList<ExpenseWithCategory>()
        // 8 недель: по пятницам траты намного выше, остальные дни — не меньше 100 ₽ в среднем
        for (w in 1L..8L) {
            val mon = weekMonday.minusWeeks(w)
            rows += exp(mon, 400, cat = 2L, name = "Продукты")
            rows += exp(mon.plusDays(2), 400, cat = 2L, name = "Продукты")
            rows += exp(mon.plusDays(4), 3_000, cat = 1L, name = "Кафе")
        }
        // На текущей неделе есть траты в Кафе на 1 500 ₽ при цели 2 000 ₽ и базе 2 500 ₽
        rows += exp(weekMonday.plusDays(1), 700, cat = 1L, name = "Кафе")
        rows += exp(sunday, 800, cat = 1L, name = "Кафе")

        val task = WeeklyTask(
            id = 5L,
            weekStart = weekMonday.toEpochDay(),
            type = WeeklyTaskType.CATEGORY_LIMIT.name,
            categoryId = 1L,
            title = "«Кафе» — не больше 2 000 ₽",
            target = 200_000L,
            usual = 250_000L,
            usualKopecks = 250_000L,
        )

        val store = InMemoryHintStore()
        val sundayPreview = DigestInsights.build(rows, listOf(task), sunday, 1, zone)
        assertTrue(sundayPreview.keysToMark.none { it.rule == "digest_weekly_result" })
        assertTrue(sundayPreview.lines.any { "Пятница" in it })

        // В итог должны войти и траты, записанные в конце воскресенья.
        rows += exp(sunday, 600)
        val monday = sunday.plusDays(1)
        val first = DigestInsights.build(
            expenses = rows,
            weeklyTasks = listOf(task),
            today = monday,
            startDay = 1,
            zone = zone,
            seenHints = store.seen(),
        )
        assertTrue(first.lines.any { "не выполнена" in it && "3 записи" in it && "меньше сохранённой базы" in it })
        assertTrue(first.lines.any { "Пятница" in it })

        val digest = DailyDigests.build(rows, emptyList(), monday, zone)
        val notification = digestNotification(digest, emptyList(), first.lines)!!
        assertTrue("3 записи" in notification.body)
        assertTrue("Пятница" in notification.body)

        // После показа уведомления эти же правила не дублируются в том же периоде/неделе
        store.mark(first.keysToMark)
        val second = DigestInsights.build(
            expenses = rows,
            weeklyTasks = listOf(task),
            today = monday.plusDays(1),
            startDay = 1,
            zone = zone,
            seenHints = store.seen(),
        )
        assertTrue(second.lines.none { "выполнена" in it })
        assertTrue(second.lines.none { "Пятница" in it })
    }
}
