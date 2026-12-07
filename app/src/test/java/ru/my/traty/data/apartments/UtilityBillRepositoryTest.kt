package ru.my.traty.data.apartments

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import ru.my.traty.backup.FullBackupRestore
import ru.my.traty.backup.FullBackupWriter
import ru.my.traty.data.AppDatabase
import ru.my.traty.data.Category
import ru.my.traty.data.CategoryRepository
import ru.my.traty.data.Expense
import ru.my.traty.data.PortableSettings
import ru.my.traty.data.backup.BackupRepository
import ru.my.traty.data.debt.DebtPaymentRemoval
import ru.my.traty.data.reporting.FinancialReportRepository
import java.time.LocalDate
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
class UtilityBillRepositoryTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val lines = listOf(UtilityCharge("Вода", 25_000), UtilityCharge("Вывоз мусора", 8_000))

    @Test
    fun paymentAppearsOnceInExpensesOnPaymentDateAndDeletionUnlinksIt() = runTest {
        Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build().withOpen { db ->
            val apartment = db.apartments().insertApartment(Apartment(name = "Дом"))
            val repo = UtilityBillRepository(db, CategoryRepository(db))
            val bill = repo.save(UtilityBill(apartmentId = apartment, month = 202511, title = "Квитанция"), lines)
            val paid = LocalDate.of(2025, 12, 5)
            val timestamp = paid.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

            repo.recordPayment(bill, paid, ZoneOffset.UTC)
            repo.recordPayment(bill, paid, ZoneOffset.UTC)

            val reports = FinancialReportRepository(db)
            assertEquals(emptyList<Any>(), reports.expenses(timestamp - 86_400_000, timestamp).first())
            val expense = reports.expenses(timestamp, timestamp + 86_400_000).first().single()
            assertEquals(33_000L, expense.expense.amountKopecks)
            assertEquals("Коммунальные услуги", expense.categoryName)
            assertEquals(expense.expense.id, repo.observe(apartment).first().single().bill.expenseId)

            val removal = DebtPaymentRemoval(db)
            val removed = removal.delete(expense.expense, ZoneOffset.UTC)
            assertNull(repo.observe(apartment).first().single().bill.expenseId)
            removal.restore(removed)
            assertEquals(expense.expense.id, repo.observe(apartment).first().single().bill.expenseId)
        }
    }

    @Test
    fun backupRemapsApartmentAndExistingPaymentWithoutCreatingAnExpense() = runTest {
        Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build().withOpen { db ->
            val apartment = db.apartments().insertApartment(Apartment(id = 22, name = "Дом"))
            val category = db.categories().insert(Category(name = "Коммунальные услуги", emoji = "💡"))
            val expense = db.expenses().insert(Expense(id = 64, amountKopecks = 33_000, categoryId = category, timestamp = 15L))
            val repo = UtilityBillRepository(db, CategoryRepository(db))
            val bill = repo.save(UtilityBill(apartmentId = apartment, month = 202611, title = "Квитанция"), lines)

            repo.linkPayment(bill, expense)
            repo.saveService(
                apartmentId = apartment,
                month = 202612,
                billId = 0L,
                templateId = null,
                name = "Электроснабжение",
                amountKopecks = 180_000L,
                note = "Мосэнергосбыт · л/с 45218",
                saveAsTemplate = true,
            )
            val exported = FullBackupWriter.build(BackupRepository(db).snapshot(), PortableSettings(), 1L, "test", 21)
            val restored = FullBackupRestore.toSnapshot(exported)
            BackupRepository(db).replaceAll(restored)

            val savedBills = repo.observe(1L).first()
            assertEquals(2, savedBills.size)
            val legacy = savedBills.first { it.bill.title == "Квитанция" }
            assertEquals(1L, legacy.bill.apartmentId)
            assertEquals(1L, legacy.bill.expenseId)
            assertEquals(lines, legacy.charges)
            val service = savedBills.first { it.bill.title == "Электроснабжение" }
            assertEquals("Мосэнергосбыт · л/с 45218", service.bill.note)
            val templates = repo.observeTemplates(1L).first()
            assertEquals(1, templates.size)
            assertEquals("Электроснабжение", templates.single().name)
            assertEquals("Мосэнергосбыт · л/с 45218", templates.single().note)
            assertEquals(1, db.expenses().getAllWithCategory().size)
        }
    }

    @Test
    fun migrationPreservesApartmentsAndExpenses() = runTest {
        val name = "utility-migration-test.db"
        context.deleteDatabase(name)
        try {
            AppDatabase.build(context, name).withOpen { db ->
                val apartment = db.apartments().insertApartment(Apartment(name = "Дом"))
                val category = db.categories().insert(Category(name = "Коммунальные услуги", emoji = "💡"))
                db.expenses().insert(Expense(amountKopecks = 33_000, categoryId = category, timestamp = 15L))
                val sqlite = db.openHelper.writableDatabase
                sqlite.execSQL("DROP TABLE utility_templates")
                sqlite.execSQL("DROP TABLE utility_charges")
                sqlite.execSQL("DROP TABLE utility_bills")
                sqlite.version = 19
                assertEquals(1L, apartment)
            }
            AppDatabase.build(context, name).withOpen { db ->
                assertEquals("Дом", db.apartments().apartments().single().name)
                assertEquals(33_000L, db.expenses().getAllWithCategory().single().expense.amountKopecks)
                val repo = UtilityBillRepository(db, CategoryRepository(db))
                repo.save(UtilityBill(apartmentId = 1L, month = 202611, title = "Квитанция"), lines)
                assertEquals(lines, repo.observe(1L).first().single().charges)
                repo.saveService(
                    apartmentId = 1L,
                    month = 202612,
                    billId = 0L,
                    templateId = null,
                    name = "Водоснабжение",
                    amountKopecks = 95_000L,
                    note = "Водоканал · л/с 101",
                    saveAsTemplate = true,
                )
                assertEquals("Водоснабжение", repo.observeTemplates(1L).first().single().name)
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test
    fun migration20To21PreservesBillsAndCreatesTemplates() = runTest {
        val name = "utility-migration-20-21-test.db"
        context.deleteDatabase(name)
        try {
            AppDatabase.build(context, name).withOpen { db ->
                val apartment = db.apartments().insertApartment(Apartment(name = "Дом"))
                val sqlite = db.openHelper.writableDatabase
                sqlite.execSQL("DROP TABLE utility_templates")
                sqlite.execSQL("DROP TABLE utility_charges")
                sqlite.execSQL("DROP TABLE utility_bills")
                UtilityBillMigrations.MIGRATION_19_20.migrate(sqlite)
                sqlite.execSQL("INSERT INTO utility_bills (id, apartmentId, month, title, expenseId) VALUES (1, $apartment, 202611, 'Свет', NULL)")
                sqlite.execSQL("INSERT INTO utility_charges VALUES (1, 0, 'Свет', 120000)")
                sqlite.version = 20
            }
            AppDatabase.build(context, name).withOpen { db ->
                val repo = UtilityBillRepository(db, CategoryRepository(db))
                val bills = repo.observe(1L).first()
                assertEquals(1, bills.size)
                assertEquals("Свет", bills.single().bill.title)
                assertEquals(120_000L, bills.single().totalKopecks)
                repo.saveVoiceServices(
                    apartmentId = 1L,
                    month = 202612,
                    services = listOf(UtilityServiceDraft("Электроснабжение", 180_000L, "л/с 555")),
                )
                assertEquals("Электроснабжение", repo.observeTemplates(1L).first().single().name)
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test
    fun voiceEntryDoesNotCreateDuplicateWhenMonthHasDetailedBill() = runTest {
        Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build().withOpen { db ->
            val apartment = db.apartments().insertApartment(Apartment(name = "Дом"))
            val repo = UtilityBillRepository(db, CategoryRepository(db))
            repo.save(UtilityBill(apartmentId = apartment, month = 202611, title = "Квитанция"), lines)
            val error = try {
                repo.saveVoiceServices(apartment, 202611, listOf(UtilityServiceDraft("Квитанция", 33_000)))
                null
            } catch (e: IllegalArgumentException) {
                e
            }
            assertTrue(error != null)
            assertEquals(lines, repo.observe(apartment).first().single().charges)
        }
    }

    private inline fun <T> AppDatabase.withOpen(block: (AppDatabase) -> T): T =
        try {
            block(this)
        } finally {
            close()
        }
}
