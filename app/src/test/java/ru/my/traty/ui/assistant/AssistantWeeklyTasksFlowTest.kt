package ru.my.traty.ui.assistant

import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.my.traty.TestTratyApp
import ru.my.traty.TratyApp
import ru.my.traty.data.AppSettings
import ru.my.traty.data.Expense
import ru.my.traty.data.ExpenseSource
import ru.my.traty.data.LlmProvider
import ru.my.traty.data.weekly.Weeks
import java.time.LocalDate
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = TestTratyApp::class)
class AssistantWeeklyTasksFlowTest {
    private lateinit var app: TratyApp
    private val zone = ZoneId.systemDefault()

    @Before
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        app = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        TestTratyApp.llm = null
        app.container.db.close()
        Dispatchers.resetMain()
    }

    private suspend fun awaitIdle(vm: AssistantViewModel) {
        withTimeout(5_000) {
            while (vm.busy) delay(10)
        }
    }

    private suspend fun seedCafeHistory(rubPerWeek: Long): Long {
        app.container.categories.seedIfEmpty()
        app.container.settings.save(AppSettings(provider = LlmProvider.OFFLINE))
        val cafe = app.container.db.categories().getAllWithSubs()
            .first { it.category.name.startsWith("Кафе") }
        val thisMonday = Weeks.monday(LocalDate.now(zone))
        for (w in 1L..3L) {
            val day = thisMonday.minusWeeks(w)
            app.container.db.expenses().insert(
                Expense(
                    amountKopecks = rubPerWeek * 100,
                    categoryId = cafe.category.id,
                    source = ExpenseSource.MANUAL,
                    timestamp = day.atTime(12, 0).atZone(zone).toInstant().toEpochMilli(),
                ),
            )
        }
        return cafe.category.id
    }

    @Test
    fun offlineFlowCreatesSingleTaskOnRepeatedConfirmAndPreservesSavedBaselineAcrossReload() = runBlocking {
        val cafeId = seedCafeHistory(rubPerWeek = 2_000)

        val vm1 = AssistantViewModel(app)
        vm1.ask("Хочу меньше тратить на Кафе")
        awaitIdle(vm1)
        val proposalMsg = vm1.messages.lastOrNull { it.weeklyTaskProposals.isNotEmpty() }
        val proposal = proposalMsg?.weeklyTaskProposals?.single()
        assertEquals(200_000L, proposal?.usualKopecks)
        assertEquals(160_000L, proposal?.targetKopecks)

        // Повторное подтверждение создаёт ровно одну задачу
        val first = confirmWeeklyTasks(app.container, listOf(proposal!!), zone)
        val second = confirmWeeklyTasks(app.container, listOf(proposal), zone)
        assertTrue(first is WeeklyApplyOutcome.Applied && first.createdNew)
        assertTrue(second is WeeklyApplyOutcome.Applied && !second.createdNew)
        val tasks = app.container.weeklyTasks.getAll()
        assertEquals(1, tasks.size)
        assertEquals(200_000L, tasks.single().usualKopecks)

        // Добавляем трату на текущей неделе и пересоздаём ViewModel (имитация перезапуска)
        app.container.db.expenses().insert(
            Expense(
                amountKopecks = 50_000L,
                categoryId = cafeId,
                source = ExpenseSource.MANUAL,
                timestamp = LocalDate.now(zone).atTime(15, 0).atZone(zone).toInstant().toEpochMilli(),
            ),
        )
        val vm2 = AssistantViewModel(app)
        vm2.ask("Итог недели")
        awaitIdle(vm2)
        val resultText = vm2.messages.last().text
        assertTrue(resultText, "сохранённой базы" in resultText && "2" in resultText && "000" in resultText)
        assertTrue(resultText, "1 запись на 500" in resultText)
    }

    @Test
    fun revalidatesProposalWhenHistoryChangedBeforeConfirmation() = runBlocking {
        val cafeId = seedCafeHistory(rubPerWeek = 2_000)
        val vm = AssistantViewModel(app)
        vm.ask("Сократить траты на Кафе")
        awaitIdle(vm)
        val proposal = vm.messages.last().weeklyTaskProposals.single()

        // До подтверждения пользователь дописал ещё трату в прошлую неделю -> база выросла
        val lastWeekDay = Weeks.monday(LocalDate.now(zone)).minusWeeks(1).plusDays(2)
        app.container.db.expenses().insert(
            Expense(
                amountKopecks = 300_000L,
                categoryId = cafeId,
                source = ExpenseSource.MANUAL,
                timestamp = lastWeekDay.atTime(14, 0).atZone(zone).toInstant().toEpochMilli(),
            ),
        )

        val outcome = confirmWeeklyTasks(app.container, listOf(proposal), zone)
        assertTrue(outcome is WeeklyApplyOutcome.Refreshed)
        val refreshed = outcome as WeeklyApplyOutcome.Refreshed
        assertEquals(300_000L, refreshed.proposals.single().usualKopecks)
        assertEquals(240_000L, refreshed.proposals.single().targetKopecks)
        // Старый вариант не был сохранён
        assertTrue(app.container.weeklyTasks.getAll().isEmpty())

        // Подтверждение обновлённого варианта сохраняет его
        val applied = confirmWeeklyTasks(app.container, refreshed.proposals, zone)
        assertTrue(applied is WeeklyApplyOutcome.Applied && applied.createdNew)
        assertFalse(app.container.weeklyTasks.getAll().isEmpty())
    }
}
