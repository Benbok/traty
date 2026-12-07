package ru.my.traty.data.apartments

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

internal val UTILITY_TREND_MIGRATION = object : Migration(21, 22) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS utility_trend_meter_links (
                apartmentId INTEGER NOT NULL, billKey TEXT NOT NULL, chargeKey TEXT NOT NULL, registerId INTEGER NOT NULL,
                PRIMARY KEY(apartmentId, billKey, chargeKey, registerId),
                FOREIGN KEY(apartmentId) REFERENCES apartments(id) ON UPDATE NO ACTION ON DELETE CASCADE,
                FOREIGN KEY(registerId) REFERENCES meter_registers(id) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_utility_trend_meter_links_registerId ON utility_trend_meter_links (registerId)")
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS utility_trend_month_inputs (
                apartmentId INTEGER NOT NULL, billKey TEXT NOT NULL, chargeKey TEXT NOT NULL, month INTEGER NOT NULL,
                `from` INTEGER, `to` INTEGER, billedVolumeMilli INTEGER, billedResource TEXT,
                PRIMARY KEY(apartmentId, billKey, chargeKey, month),
                FOREIGN KEY(apartmentId) REFERENCES apartments(id) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent(),
        )
    }
}
