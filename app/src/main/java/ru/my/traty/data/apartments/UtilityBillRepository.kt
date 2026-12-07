package ru.my.traty.data.apartments

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import ru.my.traty.data.AppDatabase
import ru.my.traty.data.CategoryRepository
import ru.my.traty.data.Expense
import ru.my.traty.data.ExpenseSource
import ru.my.traty.data.ExpenseWithCategory
import ru.my.traty.data.entryTimestamp
import ru.my.traty.data.sameName
import java.time.LocalDate
import java.time.ZoneId

data class UtilityServiceDraft(
    val name: String,
    val amountKopecks: Long,
    val note: String? = null,
    val matchedTemplate: String? = null,
)

class UtilityBillRepository(private val db: AppDatabase, private val categories: CategoryRepository) {
    private val dao get() = db.utilityBills()

    fun observe(apartmentId: Long) = dao.observe(apartmentId)

    fun observeAll(): Flow<List<UtilityBillDetails>> = dao.observeAllBills()

    fun observeTemplates(apartmentId: Long): Flow<List<UtilityTemplate>> = dao.observeTemplates(apartmentId)

    fun observeAllTemplates(): Flow<List<UtilityTemplate>> = dao.observeAllTemplates()

    suspend fun getAll(): List<UtilityBillDetails> = dao.getAll()

    suspend fun getAllTemplates(): List<UtilityTemplate> = dao.getAllTemplates()

    suspend fun count(): Int = dao.count()

    suspend fun save(bill: UtilityBill, charges: List<UtilityCharge>): Long = db.withTransaction {
        val clean = bill.copy(
            title = bill.title.trim(),
            note = bill.note?.trim()?.ifBlank { null },
        )
        val rows = charges.map { it.copy(name = it.name.trim()) }
        validateUtilityBill(clean, rows)
        val id = if (clean.id == 0L) {
            dao.insert(clean.copy(expenseId = null))
        } else {
            val saved = requireBill(clean.id).bill
            require(saved.apartmentId == clean.apartmentId && saved.month == clean.month) { "Квитанция относится к другому месяцу" }
            dao.update(saved.copy(title = clean.title, note = clean.note))
            dao.clearRows(clean.id)
            clean.id
        }
        dao.insertRows(rows.mapIndexed { index, row -> UtilityChargeRow(id, index, row) })
        id
    }

    /**
     * Сохраняет услугу за выбранный месяц и при [saveAsTemplate] запоминает её формат
     * (название и заметку) для следующих месяцев этой квартиры.
     */
    suspend fun saveService(
        apartmentId: Long,
        month: Int,
        billId: Long,
        templateId: Long?,
        name: String,
        amountKopecks: Long,
        note: String?,
        saveAsTemplate: Boolean,
        updateTemplateNote: Boolean = true,
    ): Long = db.withTransaction {
        val cleanName = name.trim()
        val cleanNote = note?.trim()?.ifBlank { null }
        require(cleanName.isNotBlank()) { "Укажите название услуги" }
        require(amountKopecks >= 0) { "Сумма не может быть отрицательной" }
        val savedBillId = save(
            UtilityBill(id = billId, apartmentId = apartmentId, month = month, title = cleanName, note = cleanNote),
            listOf(UtilityCharge(cleanName, amountKopecks)),
        )
        if (saveAsTemplate) {
            upsertTemplate(apartmentId, month, templateId, cleanName, cleanNote, updateTemplateNote)
        }
        savedBillId
    }

    /** Сохраняет распознанные голосом начисления и обновляет формат начислений квартиры. */
    suspend fun saveVoiceServices(
        apartmentId: Long,
        month: Int,
        services: List<UtilityServiceDraft>,
    ): List<Long> = db.withTransaction {
        require(validUtilityMonth(month)) { "Выберите месяц начисления" }
        require(services.isNotEmpty()) { "Не найдено ни одной услуги" }
        val existingBills = dao.getAll().filter { it.bill.apartmentId == apartmentId && it.bill.month == month }
        val templates = dao.getTemplates(apartmentId)
        val savedIds = mutableListOf<Long>()
        for (service in services) {
            val targetName = service.matchedTemplate?.trim()?.takeIf { it.isNotBlank() } ?: service.name.trim()
            val template = templates.firstOrNull { sameName(it.name, targetName) }
                ?: templates.firstOrNull { sameName(it.name, service.name) }
            val resolvedName = template?.name ?: targetName
            val resolvedNote = service.note?.trim()?.ifBlank { null } ?: template?.note
            require(existingBills.none { sameName(it.bill.title, resolvedName) && it.hasChargeDetails }) {
                "У начисления «$resolvedName» есть детализация. Измените его вручную."
            }
            val matchingBill = existingBills.firstOrNull {
                it.bill.expenseId == null && it.charges.size <= 1 && sameName(it.bill.title, resolvedName)
            }
            val id = saveService(
                apartmentId = apartmentId,
                month = month,
                billId = matchingBill?.bill?.id ?: 0L,
                templateId = template?.id,
                name = resolvedName,
                amountKopecks = service.amountKopecks,
                note = resolvedNote,
                saveAsTemplate = true,
                updateTemplateNote = service.note?.isNotBlank() == true,
            )
            savedIds += id
        }
        savedIds
    }

    suspend fun saveTemplate(template: UtilityTemplate): Long = db.withTransaction {
        val clean = template.copy(
            name = template.name.trim(),
            note = template.note?.trim()?.ifBlank { null },
        )
        validateUtilityTemplate(clean)
        if (clean.id == 0L) {
            val templates = dao.getTemplates(clean.apartmentId)
            val duplicate = templates.firstOrNull { sameName(it.name, clean.name) }
            if (duplicate != null) {
                val updated = duplicate.copy(
                    name = clean.name,
                    note = clean.note ?: duplicate.note,
                    fromMonth = mergeFromMonth(duplicate.fromMonth, clean.fromMonth),
                )
                dao.updateTemplate(updated)
                return@withTransaction duplicate.id
            }
            val nextPos = (templates.maxOfOrNull { it.position } ?: -1) + 1
            dao.insertTemplate(clean.copy(position = nextPos))
        } else {
            dao.updateTemplate(clean)
            clean.id
        }
    }

    suspend fun deleteTemplate(id: Long) = dao.deleteTemplate(id)

    suspend fun delete(id: Long) = dao.delete(id)

    suspend fun unlinkPayment(id: Long) = db.withTransaction {
        dao.update(requireBill(id).bill.copy(expenseId = null))
    }

    suspend fun availablePayments(id: Long): List<ExpenseWithCategory> = db.withTransaction {
        val details = requireBill(id)
        if (details.bill.expenseId != null || details.totalKopecks <= 0L) emptyList()
        else dao.availablePayments(details.totalKopecks)
    }

    suspend fun linkPayment(id: Long, expenseId: Long) = db.withTransaction {
        val details = requireBill(id)
        if (details.bill.expenseId == expenseId) return@withTransaction
        require(details.bill.expenseId == null) { "У квитанции уже есть оплата" }
        require(details.totalKopecks > 0 && dao.availablePayments(details.totalKopecks).any { it.expense.id == expenseId }) {
            "Эта трата уже связана с квитанцией или её сумма изменилась"
        }
        dao.update(details.bill.copy(expenseId = expenseId))
    }

    suspend fun recordPayment(id: Long, date: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Boolean = db.withTransaction {
        val details = requireBill(id)
        if (details.bill.expenseId != null) return@withTransaction false
        require(details.totalKopecks > 0) { "У квитанции нет суммы к оплате" }
        require(!date.isAfter(LocalDate.now(zone))) { "Дата оплаты ещё не наступила" }
        val category = categories.resolveForSave("Коммунальные услуги", "💡", null)
        val apartment = db.apartments().apartments().first { it.id == details.bill.apartmentId }
        val expenseId = db.expenses().insert(
            Expense(
                amountKopecks = details.totalKopecks,
                categoryId = category.categoryId,
                note = "${apartment.name} · ${details.bill.title}",
                timestamp = entryTimestamp(date, zone),
                source = ExpenseSource.MANUAL,
            )
        )
        dao.update(details.bill.copy(expenseId = expenseId))
        true
    }

    private suspend fun upsertTemplate(
        apartmentId: Long,
        month: Int,
        templateId: Long?,
        name: String,
        note: String?,
        updateNote: Boolean,
    ) {
        val templates = dao.getTemplates(apartmentId)
        val existing = templateId?.let { id -> templates.firstOrNull { it.id == id } }
            ?: templates.firstOrNull { sameName(it.name, name) }
        if (existing != null) {
            dao.updateTemplate(
                existing.copy(
                    name = name,
                    note = if (updateNote) note else (note ?: existing.note),
                    fromMonth = mergeFromMonth(existing.fromMonth, month),
                )
            )
        } else {
            val nextPos = (templates.maxOfOrNull { it.position } ?: -1) + 1
            dao.insertTemplate(
                UtilityTemplate(
                    apartmentId = apartmentId,
                    position = nextPos,
                    name = name,
                    note = note,
                    fromMonth = month,
                )
            )
        }
    }

    private fun mergeFromMonth(existing: Int, current: Int): Int = when {
        existing == 0 || current == 0 -> 0
        else -> minOf(existing, current)
    }

    private suspend fun requireBill(id: Long): UtilityBillDetails =
        dao.get(id) ?: throw IllegalArgumentException("Квитанция не найдена")
}
