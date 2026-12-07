package ru.my.traty.ui.assistant

import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.my.traty.TestTratyApp
import ru.my.traty.TratyApp
import ru.my.traty.ai.EntryType
import ru.my.traty.assistant.PlanProposal
import ru.my.traty.assistant.SubAction
import ru.my.traty.assistant.SubscriptionChange
import ru.my.traty.data.AppSettings
import ru.my.traty.data.ExpenseSource
import ru.my.traty.data.IncomeOrigin
import ru.my.traty.data.LlmProvider
import ru.my.traty.data.Recurring
import ru.my.traty.data.budget.BudgetRepository
import ru.my.traty.data.budget.PlanKey
import ru.my.traty.data.budget.PlanMonth
import ru.my.traty.data.period.BillingPeriod
import ru.my.traty.data.purchases.dailyPurchaseAmount
import java.time.LocalDate
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = TestTratyApp::class)
class AssistantStage4FlowTest {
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

    private suspend fun awaitUntil(condition: () -> Boolean) {
        withTimeout(5_000) {
            while (!condition()) delay(10)
        }
    }

    @Test
    fun purchaseGoalRescheduleMatchesRepositoryAndRevalidatesOnChanges() = runBlocking {
        app.container.categories.seedIfEmpty()
        app.container.settings.save(AppSettings(provider = LlmProvider.OFFLINE))

        val today = LocalDate.now(zone)
        val oldDue = today.plusDays(9)
        val newDue = today.plusDays(19)
        val goalId = app.container.purchaseGoals.create("Наушники", 1_200_000L, oldDue)

        val vm = AssistantViewModel(app)
        vm.ask("Перенеси покупку Наушники на $newDue")
        awaitIdle(vm)

        val msg = vm.messages.last()
        val proposal = msg.purchaseGoalReschedules.single()
        assertEquals(dailyPurchaseAmount(1_200_000L, today, oldDue), proposal.currentDailyKopecks)
        assertEquals(dailyPurchaseAmount(1_200_000L, today, newDue), proposal.newDailyKopecks)
        // До подтверждения срок в базе не менялся
        assertEquals(oldDue, app.container.purchaseGoals.listActive().single().due)

        // Если за время диалога появился взнос -> перепроверка обновляет расчёт без сохранения
        app.container.purchaseGoals.contribute(goalId, 200_000L)
        val staleOutcome = confirmPurchaseGoalReschedules(app.container, listOf(proposal), zone)
        assertTrue(staleOutcome is PurchaseRescheduleOutcome.Refreshed)
        val refreshed = (staleOutcome as PurchaseRescheduleOutcome.Refreshed).proposals.single()
        assertEquals(dailyPurchaseAmount(1_000_000L, today, newDue), refreshed.newDailyKopecks)
        assertEquals(oldDue, app.container.purchaseGoals.listActive().single().due)

        // Подтверждаем актуальный вариант через ViewModel + проверяем идемпотентность
        vm.applyPurchaseGoalReschedules(msg.id, listOf(refreshed))
        awaitUntil { vm.messages.last { it.id == msg.id }.purchaseRescheduleApplied != null }
        val after = app.container.purchaseGoals.listActive().single()
        assertEquals(newDue, after.due)
        val repeatOutcome = confirmPurchaseGoalReschedules(app.container, listOf(refreshed), zone)
        assertTrue(repeatOutcome is PurchaseRescheduleOutcome.Applied && !repeatOutcome.changed)
    }

    @Test
    fun entryCreationViaAssistantMatchesQuickEntryAndShowsPostSaveHint() = runBlocking {
        app.container.categories.seedIfEmpty()
        app.container.settings.save(AppSettings(provider = LlmProvider.OFFLINE))
        val today = LocalDate.now(zone)
        val cafe = app.container.db.categories().getAllWithSubs().first { it.category.name.startsWith("Кафе") }
        val month = PlanMonth.of(BillingPeriod.containing(today, 1))
        BudgetRepository(app.container.db).set(PlanKey(cafe.category.id), month, 100_000L, repeats = true)

        val vm = AssistantViewModel(app)
        vm.ask("Запиши трату кофе 850")
        awaitIdle(vm)

        val msg = vm.messages.last()
        val proposal = msg.entryProposal
        assertNotNull(proposal)
        // Без кнопки подтверждения в базе пусто
        assertTrue(app.container.db.expenses().getAllWithCategory().isEmpty())

        // Подтверждаем через QuickEntry
        vm.applyEntryProposal(msg.id, proposal!!.rows)
        awaitUntil {
            val m = vm.messages.last { it.id == msg.id }
            m.entriesApplied != null || vm.messages.last().error
        }
        val expenses = app.container.db.expenses().getAllWithCategory()
        assertEquals(1, expenses.size)
        val saved = expenses.single()
        assertEquals(85_000L, saved.expense.amountKopecks)
        assertEquals(ExpenseSource.TEXT, saved.expense.source)
        assertEquals(cafe.category.id, saved.expense.categoryId)

        val updatedMsg = vm.messages.last { it.id == msg.id }
        assertEquals(vm.messages.last().text, 1, updatedMsg.entriesApplied)
        val note = requireNotNull(updatedMsg.entryAppliedNote)
        assertTrue(note, "85 %" in note || "Кафе" in note)

        // Повторное нажатие кнопки подтверждения не создаёт дубль
        vm.applyEntryProposal(msg.id, proposal.rows)
        delay(50)
        assertEquals(1, app.container.db.expenses().getAllWithCategory().size)

        // Доход через ассистента создаётся как Income с тем же результатом, что и на обычном экране
        vm.ask("Добавь доход фриланс 5000")
        awaitIdle(vm)
        val incMsg = vm.messages.last()
        val incProposal = incMsg.entryProposal!!
        assertEquals(EntryType.INCOME, incProposal.rows.single().type)
        vm.applyEntryProposal(incMsg.id, incProposal.rows)
        awaitUntil { vm.messages.last { it.id == incMsg.id }.entriesApplied != null }
        val incomes = app.container.db.incomes().getAll()
        assertEquals(1, incomes.size)
        assertEquals(500_000L, incomes.single().amountKopecks)
        assertEquals(IncomeOrigin.TEXT, incomes.single().origin)
    }

    @Test
    fun twoConfirmationsWhileSavingOnlyRecordOneEntry() = runBlocking {
        val c = app.container
        c.categories.seedIfEmpty()
        c.settings.save(AppSettings(provider = LlmProvider.OFFLINE))
        c.quickEntry.save(c.quickEntry.prepareForConfirm("кофе 250", ru.my.traty.capture.EntryOrigin.TEXT).draft)

        val vm = AssistantViewModel(app)
        vm.ask("Запиши трату кофе 250")
        awaitIdle(vm)
        val message = vm.messages.last()
        val rows = requireNotNull(message.entryProposal).rows
        assertNotNull(rows.single().duplicate)

        val job = vm.viewModelScope.coroutineContext.job
        val existingJobs = job.children.toSet()
        vm.applyEntryProposal(message.id, rows)
        vm.applyEntryProposal(message.id, rows)
        withTimeout(5_000) {
            job.children.filter { it !in existingJobs }.toList().joinAll()
        }

        assertEquals(1, vm.messages.last { it.id == message.id }.entriesApplied)
        assertEquals(2, c.db.expenses().getAllWithCategory().size)
    }

    @Test
    fun entryRevalidationDetectsDuplicateInsertedBeforeConfirm() = runBlocking {
        app.container.categories.seedIfEmpty()
        app.container.settings.save(AppSettings(provider = LlmProvider.OFFLINE))

        val vm = AssistantViewModel(app)
        vm.ask("Запиши трату кофе 250")
        awaitIdle(vm)
        val proposal = vm.messages.last().entryProposal!!
        assertNull(proposal.rows.single().duplicate)

        // Пока диалог был открыт, пользователь уже записал такую же трату на главном экране через QuickEntry
        val sameDraft = app.container.quickEntry.prepareForConfirm("кофе 250", ru.my.traty.capture.EntryOrigin.MANUAL).draft
        app.container.quickEntry.save(sameDraft)

        val outcome = confirmAssistantEntries(app.container, proposal, proposal.rows)
        assertTrue(outcome is EntryApplyOutcome.Refreshed)
        val refreshed = (outcome as EntryApplyOutcome.Refreshed).proposal
        assertNotNull(refreshed.rows.single().duplicate)
        assertEquals(1, app.container.db.expenses().getAllWithCategory().size)
    }

    @Test
    fun planAndSubscriptionConfirmationsRevalidateFreshData() = runBlocking {
        app.container.categories.seedIfEmpty()
        val today = LocalDate.now(zone)
        val month = PlanMonth.of(BillingPeriod.containing(today, 1))
        val cafe = app.container.db.categories().getAllWithSubs().first { it.category.name.startsWith("Кафе") }
        BudgetRepository(app.container.db).set(PlanKey(cafe.category.id), month, 300_000L, repeats = true)

        // Предложение было сделано при текущем плане 3 000 ₽, но затем его поменяли на 4 500 ₽
        val staleProposal = PlanProposal(
            categoryId = cafe.category.id,
            subcategoryId = null,
            title = cafe.category.name,
            emoji = cafe.category.emoji,
            amountKopecks = 500_000L,
            currentKopecks = 300_000L,
        )
        BudgetRepository(app.container.db).set(PlanKey(cafe.category.id), month, 450_000L, repeats = true)
        val planOutcome = confirmPlans(app.container, month, listOf(staleProposal))
        assertTrue(planOutcome is PlanApplyOutcome.Refreshed)
        assertEquals(450_000L, (planOutcome as PlanApplyOutcome.Refreshed).proposals.single().currentKopecks)

        // То же для подписки: сумма изменилась до подтверждения -> обновление карточки
        val subId = app.container.db.recurring().insert(
            Recurring(
                title = "Кинопоиск",
                amountKopecks = 39_900L,
                categoryId = cafe.category.id,
                periodUnit = "month",
                nextEpochDay = today.plusDays(5).toEpochDay(),
            ),
        )
        val staleSub = SubscriptionChange(
            id = subId,
            title = "Кинопоиск",
            action = SubAction.PAUSE,
            amountKopecks = 39_900L,
            summary = "пауза",
        )
        val currentItem = app.container.db.recurring().getById(subId)!!
        app.container.db.recurring().update(currentItem.copy(amountKopecks = 49_900L))
        val subOutcome = confirmSubscriptions(app.container, listOf(staleSub), today, 1, zone)
        assertTrue(subOutcome is SubscriptionApplyOutcome.Refreshed)
        assertEquals(49_900L, (subOutcome as SubscriptionApplyOutcome.Refreshed).changes.single().amountKopecks)
    }
}
