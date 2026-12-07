package ru.my.traty.data.apartments

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import ru.my.traty.data.ExpenseWithCategory

@Dao
interface UtilityBillDao {
    @Transaction
    @Query("SELECT * FROM utility_bills WHERE apartmentId = :apartmentId ORDER BY month DESC, id")
    fun observe(apartmentId: Long): Flow<List<UtilityBillDetails>>

    @Transaction
    @Query("SELECT * FROM utility_bills WHERE id = :id")
    suspend fun get(id: Long): UtilityBillDetails?

    @Transaction
    @Query("SELECT * FROM utility_bills ORDER BY id")
    suspend fun getAll(): List<UtilityBillDetails>

    @Query("SELECT COUNT(*) FROM utility_bills")
    suspend fun count(): Int

    @Query("SELECT * FROM utility_bills WHERE expenseId IN (:expenseIds)")
    suspend fun forExpenses(expenseIds: List<Long>): List<UtilityBill>

    @Query("UPDATE utility_bills SET expenseId = :expenseId WHERE id = :billId AND expenseId IS NULL")
    suspend fun restorePaymentLink(billId: Long, expenseId: Long)

    @Insert suspend fun insert(bill: UtilityBill): Long
    @Insert suspend fun insertRows(rows: List<UtilityChargeRow>)
    @Update suspend fun update(bill: UtilityBill)
    @Query("DELETE FROM utility_charges WHERE billId = :billId") suspend fun clearRows(billId: Long)
    @Query("DELETE FROM utility_bills WHERE id = :id") suspend fun delete(id: Long)

    @Query("SELECT * FROM utility_templates WHERE apartmentId = :apartmentId ORDER BY position, id")
    fun observeTemplates(apartmentId: Long): Flow<List<UtilityTemplate>>

    @Query("SELECT * FROM utility_templates ORDER BY apartmentId, position, id")
    fun observeAllTemplates(): Flow<List<UtilityTemplate>>

    @Transaction
    @Query("SELECT * FROM utility_bills ORDER BY month DESC, id")
    fun observeAllBills(): Flow<List<UtilityBillDetails>>

    @Query("SELECT * FROM utility_templates WHERE apartmentId = :apartmentId ORDER BY position, id")
    suspend fun getTemplates(apartmentId: Long): List<UtilityTemplate>

    @Query("SELECT * FROM utility_templates ORDER BY apartmentId, position, id")
    suspend fun getAllTemplates(): List<UtilityTemplate>

    @Insert suspend fun insertTemplate(template: UtilityTemplate): Long
    @Insert suspend fun insertTemplates(templates: List<UtilityTemplate>)
    @Update suspend fun updateTemplate(template: UtilityTemplate)
    @Query("DELETE FROM utility_templates WHERE id = :id") suspend fun deleteTemplate(id: Long)

    @Query(
        "SELECT e.*, c.name AS categoryName, c.emoji AS categoryEmoji, s.name AS subcategoryName " +
            "FROM expenses e JOIN categories c ON c.id = e.categoryId " +
            "LEFT JOIN subcategories s ON s.id = e.subcategoryId " +
            "WHERE e.currency = 'RUB' AND e.amountKopecks = :amount " +
            "AND e.source NOT IN ('reconcile', 'purchase_contribution', 'purchase_settlement', 'debt') " +
            "AND NOT EXISTS (SELECT 1 FROM utility_bills b WHERE b.expenseId = e.id) " +
            "ORDER BY e.timestamp DESC"
    )
    suspend fun availablePayments(amount: Long): List<ExpenseWithCategory>
}
