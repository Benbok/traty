package ru.my.traty.ui.apartments

import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.my.traty.TestTratyApp
import ru.my.traty.data.apartments.Apartment

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = TestTratyApp::class)
class UtilityBillsViewModelTest {
    @Test
    fun voiceInputSavesServiceAndCreatesTemplateForNextMonths() = runBlocking {
        Dispatchers.setMain(Dispatchers.Unconfined)
        val app = ApplicationProvider.getApplicationContext<TestTratyApp>()
        val aptId = app.container.apartments.saveApartment(Apartment(name = "Дом"))
        val vm = UtilityBillsViewModel(app)
        val store = ViewModelStore().apply { put("bills", vm) }
        try {
            val done = CompletableDeferred<Unit>()
            vm.processVoice(
                apartmentId = aptId,
                month = 202612,
                spokenText = "Электроснабжение 1800р, Мосэнергосбыт лицевой счёт 12345",
                templates = emptyList(),
            ) { done.complete(Unit) }
            withTimeout(5000) { done.await() }
            withTimeout(5000) { while (vm.voiceBusy) delay(1) }

            assertFalse(vm.voiceBusy)
            assertNotNull(vm.snackbarMessage)
            assertNotNull(vm.lastSavedBillId)

            val bills = vm.observe(aptId).first()
            assertEquals(1, bills.size)
            assertEquals("Электроснабжение", bills.single().bill.title)
            assertEquals(180_000L, bills.single().totalKopecks)

            val templates = vm.observeTemplates(aptId).first()
            assertEquals(1, templates.size)
            assertEquals("Электроснабжение", templates.single().name)
            assertEquals(202612, templates.single().fromMonth)
        } finally {
            store.clear()
            Dispatchers.resetMain()
            app.container.db.close()
        }
    }

    @Test
    fun saveServiceWithMarkPaidTodayCreatesExpenseInStatsAndExpenses() = runBlocking {
        Dispatchers.setMain(Dispatchers.Unconfined)
        val app = ApplicationProvider.getApplicationContext<TestTratyApp>()
        val aptId = app.container.apartments.saveApartment(Apartment(name = "Дом"))
        val vm = UtilityBillsViewModel(app)
        val store = ViewModelStore().apply { put("bills-paid", vm) }
        try {
            val done = CompletableDeferred<Unit>()
            vm.saveService(
                apartmentId = aptId,
                month = 202612,
                billId = 0L,
                templateId = null,
                name = "Водоснабжение",
                amountKopecks = 95_000L,
                note = "Водоканал",
                saveAsTemplate = true,
                markPaidToday = true,
            ) { done.complete(Unit) }
            withTimeout(5000) { done.await() }
            withTimeout(5000) { while (vm.busy) delay(1) }

            val bills = vm.observe(aptId).first()
            assertEquals(1, bills.size)
            assertNotNull(bills.single().payment)

            val expenses = app.container.db.expenses().getAllWithCategory()
            assertEquals(1, expenses.size)
            assertEquals(95_000L, expenses.single().expense.amountKopecks)
            assertEquals("Коммунальные услуги", expenses.single().categoryName)
            assertEquals("Дом · Водоснабжение", expenses.single().expense.note)
        } finally {
            store.clear()
            Dispatchers.resetMain()
            app.container.db.close()
        }
    }
}
