package ru.my.traty.data.apartments

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

internal object UtilityBillMigrations {
    val MIGRATION_19_20 = object : Migration(19, 20) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS utility_bills (
                    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    apartmentId INTEGER NOT NULL,
                    month INTEGER NOT NULL,
                    title TEXT NOT NULL,
                    expenseId INTEGER,
                    FOREIGN KEY(apartmentId) REFERENCES apartments(id) ON UPDATE NO ACTION ON DELETE CASCADE,
                    FOREIGN KEY(expenseId) REFERENCES expenses(id) ON UPDATE NO ACTION ON DELETE SET NULL
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS index_utility_bills_apartmentId_month ON utility_bills(apartmentId, month)")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_utility_bills_expenseId ON utility_bills(expenseId)")
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS utility_charges (
                    billId INTEGER NOT NULL,
                    position INTEGER NOT NULL,
                    name TEXT NOT NULL,
                    amountKopecks INTEGER NOT NULL,
                    PRIMARY KEY(billId, position),
                    FOREIGN KEY(billId) REFERENCES utility_bills(id) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent()
            )
        }
    }

    val MIGRATION_20_21 = object : Migration(20, 21) {
        override fun migrate(db: SupportSQLiteDatabase) {
            if (!hasBillNoteColumn(db)) {
                db.execSQL("ALTER TABLE utility_bills ADD COLUMN note TEXT")
            }
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS utility_templates (
                    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    apartmentId INTEGER NOT NULL,
                    position INTEGER NOT NULL,
                    name TEXT NOT NULL,
                    note TEXT,
                    fromMonth INTEGER NOT NULL DEFAULT 0,
                    FOREIGN KEY(apartmentId) REFERENCES apartments(id) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS index_utility_templates_apartmentId_position ON utility_templates(apartmentId, position)")
        }
    }

    private fun hasBillNoteColumn(db: SupportSQLiteDatabase): Boolean =
        db.query("PRAGMA table_info(utility_bills)").use { cursor ->
            val nameIdx = cursor.getColumnIndex("name")
            while (cursor.moveToNext()) {
                if (nameIdx >= 0 && cursor.getString(nameIdx) == "note") return@use true
            }
            false
        }
}
