package ru.my.traty.data.apartments

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import ru.my.traty.data.AppDatabase
import ru.my.traty.data.backup.BackupRepository

@RunWith(RobolectricTestRunner::class)
class UtilityTrendMigrationTest {
    @Test
    fun migrationPreservesBillsAndLinksSurviveExport() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "utility-trend-migration.db"
        context.deleteDatabase(name)
        try {
            val db = AppDatabase.build(context, name)
            val billId = try {
                val apartmentId = db.apartments().insertApartment(Apartment(name = "Дом"))
                val id = db.utilityBills().insert(UtilityBill(apartmentId = apartmentId, month = 202611, title = "Газ"))
                db.utilityBills().insertRows(listOf(UtilityChargeRow(id, 0, UtilityCharge("Газ", 2_334))))
                val meterId = db.apartments().insertMeter(Meter(apartmentId = apartmentId, name = "Счётчик газа", resource = "GAS"))
                db.apartments().insertRegister(MeterRegister(meterId = meterId))
                db.openHelper.writableDatabase.apply {
                    execSQL("DROP TABLE utility_trend_month_inputs")
                    execSQL("DROP TABLE utility_trend_meter_links")
                    version = 21
                }
                id
            } finally {
                db.close()
            }
            val migrated = AppDatabase.build(context, name)
            try {
                val bill = checkNotNull(migrated.utilityBills().get(billId))
                assertEquals(2_334L, bill.totalKopecks)
                val register = migrated.apartments().registers().single()
                val target = UtilityTrendTarget("Газ", "Газ")
                val repo = UtilityTrendRepository(migrated)
                repo.setRegisters(bill.bill.apartmentId, target, setOf(register.id))
                val input = UtilityTrendMonthInput(bill.bill.apartmentId, target.billKey, target.chargeKey, 202611, billedVolumeMilli = 2_000, billedResource = "GAS")
                repo.saveMonth(input)
                val backup = BackupRepository(migrated)
                val snapshot = backup.snapshot()
                backup.replaceAll(snapshot.copy(housing = snapshot.housing.copy(utilityTrendLinks = emptyList(), utilityTrendInputs = emptyList())))
                backup.replaceAll(snapshot)
                assertEquals(register.id, migrated.utilityTrend().allLinks().single().registerId)
                assertEquals(input, migrated.utilityTrend().allInputs().single())
            } finally {
                migrated.close()
            }
        } finally {
            context.deleteDatabase(name)
        }
    }
}
