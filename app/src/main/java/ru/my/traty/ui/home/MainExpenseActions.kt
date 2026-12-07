package ru.my.traty.ui.home

import android.app.Application
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.my.traty.AppContainer
import ru.my.traty.backup.CsvBackup
import ru.my.traty.data.Expense
import ru.my.traty.data.Places
import ru.my.traty.data.entryTimestamp
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToLong

internal suspend fun saveUpdatedExpense(
    c: AppContainer,
    original: Expense,
    fields: EditFields,
    zone: ZoneId,
    startDay: Int,
): String {
    val amount = fields.amountText.replace(',', '.').replace(" ", "").toDouble()
    val day = LocalDate.parse(fields.dateText.trim())
    val before = c.postSaveHints.snapshot(LocalDate.now(zone)) { startDay }
    val place = Places.canonical(fields.place, c.db.expenses().distinctPlaces())
    val ids = c.categories.resolveForSave(
        categoryName = fields.category,
        newCategoryEmoji = null,
        subcategoryName = fields.subcategory.ifBlank { null },
    )
    val updated = original.copy(
        amountKopecks = (amount * 100).roundToLong(),
        categoryId = ids.categoryId,
        subcategoryId = ids.subcategoryId,
        place = place,
        note = fields.note.trim().ifBlank { null },
        timestamp = entryTimestamp(day, zone),
    )
    c.db.expenses().update(updated)
    val hint = c.postSaveHints.checkAfterSave(before)
    c.quickEntry.notifyChanged()
    return listOfNotNull("Трата обновлена", hint).joinToString(". ")
}

internal suspend fun exportCsvToUri(
    app: Application,
    c: AppContainer,
    uri: Uri,
    zone: ZoneId,
): String {
    val all = c.db.expenses().getAllWithCategory()
    val incomes = c.db.incomes().getAll()
    withContext(Dispatchers.IO) {
        val out = app.contentResolver.openOutputStream(uri)
            ?: throw IllegalStateException("не удалось открыть файл")
        out.bufferedWriter(Charsets.UTF_8).use { w -> CsvBackup.write(all, incomes, zone, w) }
    }
    return "Экспортировано записей: ${all.size + incomes.size}"
}

internal suspend fun importCsvFromUri(
    app: Application,
    c: AppContainer,
    uri: Uri,
    zone: ZoneId,
): String {
    val text = withContext(Dispatchers.IO) {
        app.contentResolver.openInputStream(uri)?.use(CsvBackup::readLimited)
            ?.let(CsvBackup::decode)
    } ?: throw IllegalStateException("не удалось открыть файл")
    val r = c.importCsv(CsvBackup.parse(text, zone))
    return buildString {
        append("Импортировано: ${r.imported}, пропущено дублей: ${r.duplicates}")
        if (r.badLines.isNotEmpty()) {
            append(", строки с ошибками: ")
            append(r.badLines.take(10).joinToString())
            if (r.badLines.size > 10) append("…")
        }
    }
}
