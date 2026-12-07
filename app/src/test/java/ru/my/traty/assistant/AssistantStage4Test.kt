package ru.my.traty.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.my.traty.data.Category
import ru.my.traty.data.CategoryWithSubs
import ru.my.traty.data.Expense
import ru.my.traty.data.purchases.PurchaseGoal
import ru.my.traty.data.purchases.PurchaseGoalStatus
import ru.my.traty.data.purchases.dailyPurchaseAmount
import java.time.LocalDate
import java.time.ZoneOffset

class AssistantStage4Test {
    private val today = LocalDate.of(2026, 12, 7)
    private val categories = listOf(
        CategoryWithSubs(Category(id = 1, name = "Продукты", emoji = "🛒"), emptyList()),
        CategoryWithSubs(Category(id = 2, name = "Кафе и рестораны", emoji = "☕"), emptyList()),
    )

    private fun goalStatus(
        id: Long = 1L,
        title: String = "Наушники",
        targetKopecks: Long = 1_200_000L,
        savedKopecks: Long = 200_000L,
        due: LocalDate = today.plusDays(9),
    ): PurchaseGoalStatus = PurchaseGoalStatus(
        goal = PurchaseGoal(id = id, title = title, targetKopecks = targetKopecks, dueEpochDay = due.toEpochDay()),
        contributions = if (savedKopecks > 0) {
            listOf(
                Expense(
                    amountKopecks = savedKopecks,
                    categoryId = 1,
                    timestamp = today.minusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
                ),
            )
        } else emptyList(),
    )

    @Test
    fun rescheduleGoalCalculatesDailyContributionBeforeAndAfter() {
        val oldDue = today.plusDays(9) // 10 дней включая сегодня -> 1_000_000 / 10 = 100_000
        val newDue = today.plusDays(19) // 20 дней включая сегодня -> 1_000_000 / 20 = 50_000
        val ctx = AssistantContext(
            expenses = emptyList(),
            incomes = emptyList(),
            recurring = emptyList(),
            today = today,
            startDay = 1,
            zone = ZoneOffset.UTC,
            categories = categories,
            purchaseGoals = listOf(goalStatus(due = oldDue)),
        )
        val q = QuestionRules.resolve(
            question = "Перенеси покупку Наушники на 26 декабря",
            fromAi = null,
            guessed = QuestionRules.guess("Перенеси покупку Наушники на 26 декабря", categories, today),
            today = today,
            startDay = 1,
            categories = categories,
        )
        assertEquals(Intents.RESCHEDULE_PURCHASE, q.intent)
        val data = AssistantEngine.run(q, ctx)
        val proposal = data.purchaseGoalReschedules.single()
        assertEquals(1L, proposal.goalId)
        assertEquals(newDue.toEpochDay(), proposal.newDueEpochDay)
        assertEquals(dailyPurchaseAmount(1_000_000L, today, oldDue), proposal.currentDailyKopecks)
        assertEquals(dailyPurchaseAmount(1_000_000L, today, newDue), proposal.newDailyKopecks)
        assertEquals(100_000L, proposal.currentDailyKopecks)
        assertEquals(50_000L, proposal.newDailyKopecks)
        assertTrue("снизится" in proposal.expectedResult)
        assertTrue("после нажатия кнопки" in data.facts)
    }

    @Test
    fun rescheduleWithPastDateIsRejectedClearly() {
        val ctx = AssistantContext(
            expenses = emptyList(),
            incomes = emptyList(),
            recurring = emptyList(),
            today = today,
            startDay = 1,
            zone = ZoneOffset.UTC,
            purchaseGoals = listOf(goalStatus()),
        )
        val data = AssistantEngine.run(
            AssistantQuery(intent = Intents.RESCHEDULE_PURCHASE, place = "Наушники", from = today.minusDays(1).toString()),
            ctx,
        )
        assertTrue(data.purchaseGoalReschedules.isEmpty())
        assertTrue(data.facts, "в прошлом" in data.facts)
    }

    @Test
    fun rescheduleAmbiguousGoalAsksForClarification() {
        val ctx = AssistantContext(
            expenses = emptyList(),
            incomes = emptyList(),
            recurring = emptyList(),
            today = today,
            startDay = 1,
            zone = ZoneOffset.UTC,
            purchaseGoals = listOf(
                goalStatus(id = 1L, title = "Наушники Sony"),
                goalStatus(id = 2L, title = "Наушники Apple"),
            ),
        )
        val data = AssistantEngine.run(
            AssistantQuery(intent = Intents.RESCHEDULE_PURCHASE, place = "наушники", from = today.plusDays(20).toString()),
            ctx,
        )
        assertTrue(data.purchaseGoalReschedules.isEmpty())
        assertTrue(data.facts, "подходит несколько" in data.facts)
    }

    @Test
    fun offlineRulesParseFutureDatesAcrossYearBoundaryAndKeepExpenseMoveSeparate() {
        val jan = QuestionRules.guess("Сдвинь цель Ноутбук на 15 января", categories, today)!!
        assertEquals(Intents.RESCHEDULE_PURCHASE, jan.intent)
        assertEquals("2027-01-15", jan.from)
        assertEquals("ноутбук", jan.place)

        val relative = QuestionRules.guess("Перенеси покупку Наушники на через 2 недели", categories, today)!!
        assertEquals(Intents.RESCHEDULE_PURCHASE, relative.intent)
        assertEquals(today.plusWeeks(2).toString(), relative.from)

        val move = AssistantQueries.correct(
            "Перенеси траты в Пятёрочке в Продукты",
            AssistantQuery(intent = Intents.UNKNOWN),
            categories = categories,
            today = today,
        )
        assertEquals(Intents.MOVE_EXPENSE, move.intent)
    }

    @Test
    fun entryCommandsRecognizeExpenseAndIncomeWithoutHijackingOtherCommands() {
        assertEquals(Intents.ADD_ENTRY, QuestionRules.guess("Запиши трату кофе 250", categories, today)?.intent)
        assertEquals(Intents.ADD_ENTRY, QuestionRules.guess("Добавь расход такси 450 вчера", categories, today)?.intent)
        assertEquals(Intents.ADD_ENTRY, QuestionRules.guess("Добавь доход зарплата 80000", categories, today)?.intent)
        assertEquals(Intents.ADD_ENTRY, QuestionRules.guess("Внеси пополнение 5000 фриланс", categories, today)?.intent)

        // Команды плана, задач и рассрочек не превращаются в add_entry
        val addToLimit = AssistantQueries.correct("Добавь к лимиту на кафе 1000", AssistantQuery(intent = Intents.UNKNOWN), categories = categories, today = today)
        assertTrue(addToLimit.intent != Intents.ADD_ENTRY)
        val setLimit = AssistantQueries.correct("Увеличь лимит на кафе на 1000", AssistantQuery(intent = Intents.UNKNOWN), categories = categories, today = today)
        assertEquals(Intents.SET_PLAN, setLimit.intent)
        assertNull(QuestionRules.guess("Сколько я потратил на кофе", categories, today)?.takeIf { it.intent == Intents.ADD_ENTRY })
        assertEquals(Intents.WEEKLY_TASK, QuestionRules.guess("Недельная задача на кафе 2000", categories, today)?.intent)

        val extractedExpense = EntryCommands.extractPhrase("Запиши трату кофе 250")
        assertEquals("кофе 250", extractedExpense.phrase)
        assertEquals(EntryTypeHint.EXPENSE, extractedExpense.forcedType)

        val extractedIncome = EntryCommands.extractPhrase("Добавь доход фриланс 5000")
        assertEquals("доход фриланс 5000", extractedIncome.phrase)
        assertEquals(EntryTypeHint.INCOME, extractedIncome.forcedType)
    }
}
