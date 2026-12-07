package ru.my.traty.backup

import kotlinx.serialization.Serializable
import ru.my.traty.data.apartments.UtilityBill
import ru.my.traty.data.apartments.UtilityBillDetails
import ru.my.traty.data.apartments.UtilityCharge
import ru.my.traty.data.apartments.UtilityChargeRow
import ru.my.traty.data.apartments.UtilityTemplate
import ru.my.traty.data.apartments.validateUtilityBill
import ru.my.traty.data.apartments.validateUtilityTemplate
import ru.my.traty.data.backup.DbSnapshot

@Serializable
data class BackupUtilityBill(
    val apartment: Long,
    val month: Int,
    val title: String,
    val charges: List<UtilityCharge>,
    val expense: Long? = null,
    val note: String? = null,
)

@Serializable
data class BackupUtilityTemplate(
    val apartment: Long,
    val position: Int = 0,
    val name: String,
    val note: String? = null,
    val fromMonth: Int = 0,
)

internal fun portableUtilityBills(snapshot: DbSnapshot, expenses: Map<Long, Long>): List<BackupUtilityBill> {
    val apartments = snapshot.housing.apartments.mapIndexed { index, apartment -> apartment.id to index + 1L }.toMap()
    return snapshot.utilityBills.map { details ->
        val bill = details.bill
        BackupUtilityBill(
            apartment = apartments[bill.apartmentId] ?: invalidUtilityBackup(),
            month = bill.month,
            title = bill.title,
            charges = details.charges,
            expense = bill.expenseId?.let { expenses[it] ?: invalidUtilityBackup() },
            note = bill.note,
        )
    }
}

internal fun portableUtilityTemplates(snapshot: DbSnapshot): List<BackupUtilityTemplate> {
    val apartments = snapshot.housing.apartments.mapIndexed { index, apartment -> apartment.id to index + 1L }.toMap()
    return snapshot.utilityTemplates.map { t ->
        BackupUtilityTemplate(
            apartment = apartments[t.apartmentId] ?: invalidUtilityBackup(),
            position = t.position,
            name = t.name,
            note = t.note,
            fromMonth = t.fromMonth,
        )
    }
}

internal fun restoreUtilityBills(backup: FullBackup, expenseIds: Map<Long, Long>): List<UtilityBillDetails> {
    val apartments = backup.housing.apartments.map { it.id }.toSet()
    val expenses = backup.expenses.associateBy { it.key }
    val linkedExpenses = mutableSetOf<Long>()
    return backup.utilityBills.mapIndexed { index, item ->
        if (item.apartment !in apartments) invalidUtilityBackup()
        val expenseId = item.expense?.let { key ->
            if (expenses[key]?.currency != "RUB" || !linkedExpenses.add(key)) invalidUtilityBackup()
            expenseIds[key] ?: invalidUtilityBackup()
        }
        val bill = UtilityBill(index + 1L, item.apartment, item.month, item.title, expenseId, item.note)
        try {
            validateUtilityBill(bill, item.charges)
        } catch (_: IllegalArgumentException) {
            invalidUtilityBackup()
        }
        UtilityBillDetails(bill, item.charges.mapIndexed { i, charge -> UtilityChargeRow(bill.id, i, charge) }, null)
    }
}

internal fun restoreUtilityTemplates(backup: FullBackup): List<UtilityTemplate> {
    val apartments = backup.housing.apartments.map { it.id }.toSet()
    return backup.utilityTemplates.mapIndexed { index, item ->
        if (item.apartment !in apartments) invalidUtilityBackup()
        val template = UtilityTemplate(
            id = index + 1L,
            apartmentId = item.apartment,
            position = item.position,
            name = item.name,
            note = item.note,
            fromMonth = item.fromMonth,
        )
        try {
            validateUtilityTemplate(template)
        } catch (_: IllegalArgumentException) {
            invalidUtilityBackup()
        }
        template
    }
}

private fun invalidUtilityBackup(): Nothing =
    throw FullBackupException("Проверьте квитанции и связанные оплаты в полной копии.")
