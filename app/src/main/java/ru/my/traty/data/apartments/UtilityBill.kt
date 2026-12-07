package ru.my.traty.data.apartments

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import kotlinx.serialization.Serializable
import ru.my.traty.data.Expense
import ru.my.traty.data.normalizeName
import java.math.BigDecimal

@Entity(
    tableName = "utility_bills",
    foreignKeys = [
        ForeignKey(entity = Apartment::class, parentColumns = ["id"], childColumns = ["apartmentId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = Expense::class, parentColumns = ["id"], childColumns = ["expenseId"], onDelete = ForeignKey.SET_NULL),
    ],
    indices = [Index(value = ["apartmentId", "month"]), Index(value = ["expenseId"], unique = true)],
)
data class UtilityBill(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val apartmentId: Long,
    val month: Int,
    val title: String,
    val expenseId: Long? = null,
    val note: String? = null,
)

@Entity(
    tableName = "utility_templates",
    foreignKeys = [
        ForeignKey(entity = Apartment::class, parentColumns = ["id"], childColumns = ["apartmentId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index(value = ["apartmentId", "position"])],
)
@Serializable
data class UtilityTemplate(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val apartmentId: Long,
    val position: Int = 0,
    val name: String,
    val note: String? = null,
    val fromMonth: Int = 0,
)

@Entity(
    tableName = "utility_charges",
    primaryKeys = ["billId", "position"],
    foreignKeys = [ForeignKey(entity = UtilityBill::class, parentColumns = ["id"], childColumns = ["billId"], onDelete = ForeignKey.CASCADE)],
)
data class UtilityChargeRow(
    val billId: Long,
    val position: Int,
    @Embedded val charge: UtilityCharge,
)

@Serializable
data class UtilityCharge(val name: String, val amountKopecks: Long)

data class UtilityBillDetails(
    @Embedded val bill: UtilityBill,
    @Relation(parentColumn = "id", entityColumn = "billId") val rows: List<UtilityChargeRow>,
    @Relation(parentColumn = "expenseId", entityColumn = "id") val payment: Expense?,
) {
    val charges: List<UtilityCharge> get() = rows.sortedBy { it.position }.map { it.charge }
    val totalKopecks: Long get() = utilityTotal(charges)

    internal val hasChargeDetails: Boolean get() = rows.size > 1 || rows.singleOrNull()?.let {
        !normalizeName(it.charge.name, Int.MAX_VALUE).equals(normalizeName(bill.title, Int.MAX_VALUE), ignoreCase = true)
    } == true
}

internal fun validUtilityMonth(month: Int): Boolean = month / 100 in 1..9999 && month % 100 in 1..12

internal fun utilityTotal(charges: List<UtilityCharge>): Long =
    charges.fold(0L) { total, charge -> Math.addExact(total, charge.amountKopecks) }

internal fun validateUtilityBill(bill: UtilityBill, charges: List<UtilityCharge>) {
    require(validUtilityMonth(bill.month)) { "Выберите месяц начисления" }
    require(bill.title.isNotBlank()) { "Введите название квитанции" }
    require(charges.isNotEmpty() && charges.all { it.name.isNotBlank() }) { "Укажите название каждой услуги" }
    val total = try {
        utilityTotal(charges)
    } catch (_: ArithmeticException) {
        throw IllegalArgumentException("Сумма квитанции слишком большая")
    }
    require(total >= 0) { "Итог квитанции не может быть отрицательным" }
}

internal fun validateUtilityTemplate(template: UtilityTemplate) {
    require(template.name.isNotBlank()) { "Введите название услуги" }
    require(template.fromMonth == 0 || validUtilityMonth(template.fromMonth)) { "Выберите корректный месяц формата" }
}

internal fun parseUtilityKopecks(text: String): Long? {
    val value = text.trim().replace(',', '.')
    if (!Regex("-?\\d+(?:\\.\\d{1,2})?").matches(value)) return null
    return runCatching { BigDecimal(value).movePointRight(2).longValueExact() }.getOrNull()
}
