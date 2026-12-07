package ru.my.traty.ui

import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.my.traty.TestTratyApp
import ru.my.traty.TratyApp
import ru.my.traty.ai.LlmClient
import ru.my.traty.backup.CsvParseResult
import ru.my.traty.backup.CsvRow
import ru.my.traty.capture.EntryDraft
import ru.my.traty.capture.EntryOrigin
import ru.my.traty.capture.EntryRow
import ru.my.traty.capture.QuickEntry
import ru.my.traty.data.budget.PlanKey
import ru.my.traty.data.budget.PlanMonth
import ru.my.traty.data.budget.PostSaveHintChecker
import ru.my.traty.data.insights.HintKey
import ru.my.traty.data.insights.HintStore
import ru.my.traty.data.period.BillingPeriod
import ru.my.traty.ui.capture.CaptureUi
import ru.my.traty.ui.capture.CaptureViewModel
import ru.my.traty.ui.home.EditFields
import java.time.LocalDate
import java.time.ZoneId

private class StubEntryLlm(private val reply: () -> String) : LlmClient {
    override val name = "Fake"
    override suspend fun complete(system: String, user: String, jsonMode: Boolean): String = reply()
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = TestTratyApp::class)
class DailyHintsFlowTest {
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

    private suspend fun seedBudgetForCafe(limitRub: Long): Pair<Long, String> {
        app.container.categories.seedIfEmpty()
        val cafe = app.container.db.categories().getAllWithSubs().first { it.category.name.startsWith("Кафе") }
        val month = PlanMonth.of(BillingPeriod.containing(LocalDate.now(zone), 1))
        app.container.budgets.set(PlanKey(cafe.category.id), month, limitRub * 100, repeats = true)
        return cafe.category.id to cafe.category.name
    }

    @Test
    fun newEntryEditAndDeleteRecalculateAndShowPostSaveHintOnFirstRiskOnly() = runBlocking {
        val (_, cafeName) = seedBudgetForCafe(limitRub = 1_000)
        val vm = MainViewModel(app)

        // 1. Новая запись 850 из 1 000 -> сразу подсказка о риске (85 %)
        val firstDraft = EntryDraft(
            listOf(EntryRow.empty().copy(amountText = "850", category = cafeName, dateText = LocalDate.now(zone).toString())),
            "кофе 850", EntryOrigin.MANUAL,
        )
        vm.saveEntry(firstDraft).join()
        assertNotNull(vm.message)
        assertTrue(vm.message!!, "85 %" in vm.message!!)

        // 2. Повторная запись в том же состоянии (900 из 1 000) не повторяет подсказку о 80%
        val secondDraft = EntryDraft(
            listOf(EntryRow.empty().copy(amountText = "50", category = cafeName, dateText = LocalDate.now(zone).toString())),
            "чай 50", EntryOrigin.MANUAL,
        )
        vm.saveEntry(secondDraft).join()
        assertEquals("Сохранено: 1", vm.message)

        // 3. Правка второй записи до 300 (итого 1 150 > 1 000) -> пересчёт + подсказка о превышении
        val smallExpense = app.container.db.expenses().getAllWithCategory().minBy { it.expense.amountKopecks }
        val changeWaiter = async { withTimeout(3_000) { app.container.quickEntry.changes.first() } }
        vm.updateExpense(
            smallExpense,
            EditFields(
                amountText = "300",
                category = cafeName,
                subcategory = "",
                place = "",
                note = "",
                dateText = LocalDate.now(zone).toString(),
            ),
        )
        withTimeout(3_000) {
            while (vm.message == "Сохранено: 1") kotlinx.coroutines.delay(10)
        }
        changeWaiter.await()
        assertTrue(vm.message!!, "превышен" in vm.message!!)

        // 4. Удаление траты вызывает событие пересчёта
        val deleteChange = async { withTimeout(3_000) { app.container.quickEntry.changes.first() } }
        vm.delete(smallExpense.expense)
        deleteChange.await()
    }

    @Test
    fun hintFailureAfterCommitStillReportsSuccessfulSave() = runBlocking {
        val (_, cafeName) = seedBudgetForCafe(limitRub = 1_000)
        val c = app.container
        val brokenStore = object : HintStore {
            override fun seen(): Set<String> = error("Хранилище подсказок недоступно")
            override fun mark(keys: Iterable<HintKey>) = Unit
            override fun clear() = Unit
        }
        val entry = QuickEntry(c.db, c.categories, c.settings, zone, postSaveHints = PostSaveHintChecker(c.db, brokenStore, zone = zone))
        val draft = EntryDraft(
            listOf(EntryRow.empty().copy(amountText = "850", category = cafeName, dateText = LocalDate.now(zone).toString())),
            "кофе 850", EntryOrigin.MANUAL,
        )

        val result = entry.save(draft)

        assertEquals(1, result.saved.count)
        assertEquals(null, result.limitHint)
        assertEquals(1, c.db.expenses().getAllWithCategory().size)
    }

    @Test
    fun captureViewModelShowsLimitHintInsteadOfSilentClose() = runBlocking {
        val (_, cafeName) = seedBudgetForCafe(limitRub = 1_000)
        TestTratyApp.llm = StubEntryLlm { """{"items":[{"type":"expense","amount":900,"category":"$cafeName"}]}""" }
        val captureVm = CaptureViewModel(app)
        captureVm.onSpokenText("кофе 900").join()
        val draft = (captureVm.ui.value as CaptureUi.Confirm).draft
        captureVm.save(draft).join()
        assertFalse(captureVm.finishRequested.value)
        val saved = captureVm.ui.value as CaptureUi.Saved
        val hint = saved.result.limitHint
        assertNotNull(hint)
        assertTrue(hint!!, "90 %" in hint)
    }

    @Test
    fun csvImportUpdatesCalculationsWithoutHintBurst() = runBlocking {
        val (_, cafeName) = seedBudgetForCafe(limitRub = 1_000)
        val today = LocalDate.now(zone)
        val todayStr = today.toString()
        val parsed = CsvParseResult(
            rows = listOf(
                CsvRow(
                    timestamp = today.atTime(12, 0).atZone(zone).toInstant().toEpochMilli(),
                    amountKopecks = 85_000L,
                    currency = "RUB",
                    category = cafeName,
                    subcategory = null,
                    place = null,
                    note = null,
                    rawText = null,
                ),
            ),
            badLines = emptyList(),
        )

        val changeWaiter = async { withTimeout(3_000) { app.container.quickEntry.changes.first() } }
        val result = app.container.importCsv(parsed)
        assertEquals(1, result.imported)
        changeWaiter.await()

        // Импорт пометил 85% в базовом состоянии -> новая небольшая трата (900 из 1 000) не даёт всплытия старого порога
        val vm = MainViewModel(app)
        vm.saveEntry(
            EntryDraft(
                listOf(EntryRow.empty().copy(amountText = "50", category = cafeName, dateText = todayStr)),
                "ещё", EntryOrigin.MANUAL,
            ),
        ).join()
        assertEquals("Сохранено: 1", vm.message)

        // Но реальное превышение после импорта (900 + 200 = 1 100) срабатывает один раз
        vm.saveEntry(
            EntryDraft(
                listOf(EntryRow.empty().copy(amountText = "200", category = cafeName, dateText = todayStr)),
                "ещё", EntryOrigin.MANUAL,
            ),
        ).join()
        assertNotNull(vm.message)
        assertTrue(vm.message!!, "превышен" in vm.message!!)
    }
}
