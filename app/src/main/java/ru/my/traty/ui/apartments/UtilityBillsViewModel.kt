package ru.my.traty.ui.apartments

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.my.traty.TratyApp
import ru.my.traty.capture.utility.UtilityVoiceParser
import ru.my.traty.data.ExpenseWithCategory
import ru.my.traty.data.apartments.TenantShareConfig
import ru.my.traty.data.apartments.UtilityBill
import ru.my.traty.data.apartments.UtilityCharge
import ru.my.traty.data.apartments.UtilityTemplate
import ru.my.traty.ui.formatRub
import java.time.LocalDate

class UtilityBillsViewModel(app: Application) : HousingViewModel(app) {
    private val container = (app as TratyApp).container
    private val bills = container.utilityBills
    private val tenantShare = container.tenantShare

    var voiceBusy by mutableStateOf(false)
        private set
    var noteBusy by mutableStateOf(false)
        private set
    var snackbarMessage by mutableStateOf<String?>(null)
    var lastSavedBillId by mutableStateOf<Long?>(null)
    var voiceError by mutableStateOf<String?>(null)

    fun observe(apartmentId: Long) = bills.observe(apartmentId)

    fun observeTemplates(apartmentId: Long) = bills.observeTemplates(apartmentId)

    fun observeTenantShare(apartmentId: Long) = tenantShare.observe(apartmentId)

    fun saveTenantShare(apartmentId: Long, config: TenantShareConfig) {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { tenantShare.save(apartmentId, config) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Настройка доли не критична для сохранения начислений
            }
        }
    }

    fun save(bill: UtilityBill, charges: List<UtilityCharge>, onSaved: () -> Unit) =
        change(onSaved, "Не удалось сохранить квитанцию.") { bills.save(bill, charges) }

    fun saveService(
        apartmentId: Long,
        month: Int,
        billId: Long,
        templateId: Long?,
        name: String,
        amountKopecks: Long,
        note: String?,
        saveAsTemplate: Boolean,
        markPaidToday: Boolean = false,
        onSaved: () -> Unit,
    ) = change(onSaved, "Не удалось сохранить начисление.") {
        val savedId = bills.saveService(
            apartmentId = apartmentId,
            month = month,
            billId = billId,
            templateId = templateId,
            name = name,
            amountKopecks = amountKopecks,
            note = note,
            saveAsTemplate = saveAsTemplate,
            updateTemplateNote = true,
        )
        if (markPaidToday && amountKopecks > 0L && bills.recordPayment(savedId, LocalDate.now())) {
            container.quickEntry.notifyChanged()
        }
    }

    fun saveTemplate(template: UtilityTemplate, onSaved: () -> Unit) =
        change(onSaved, "Не удалось сохранить формат услуги.") { bills.saveTemplate(template) }

    fun deleteTemplate(id: Long, onSaved: () -> Unit = {}) =
        change(onSaved, "Не удалось убрать услугу из формата.") { bills.deleteTemplate(id) }

    fun delete(id: Long, onSaved: () -> Unit = {}) =
        change(onSaved, "Не удалось удалить начисление.") { bills.delete(id) }

    fun unlink(id: Long, onSaved: () -> Unit) =
        change(onSaved, "Не удалось отвязать оплату.") { bills.unlinkPayment(id) }

    fun recordPayment(id: Long, date: LocalDate, onSaved: () -> Unit) =
        change(onSaved, "Не удалось записать оплату.") {
            if (bills.recordPayment(id, date)) container.quickEntry.notifyChanged()
        }

    fun linkPayment(id: Long, expenseId: Long, onSaved: () -> Unit) =
        change(onSaved, "Не удалось привязать оплату.") { bills.linkPayment(id, expenseId) }

    fun loadPayments(id: Long, onLoaded: (List<ExpenseWithCategory>) -> Unit) {
        var available = emptyList<ExpenseWithCategory>()
        change({ onLoaded(available) }, "Не удалось загрузить траты.") { available = bills.availablePayments(id) }
    }

    fun processVoice(
        apartmentId: Long,
        month: Int,
        spokenText: String,
        templates: List<UtilityTemplate>,
        onSuccess: () -> Unit = {},
    ) {
        if (voiceBusy || busy) return
        voiceBusy = true
        voiceError = null
        viewModelScope.launch {
            try {
                val parsed = withContext(Dispatchers.IO) {
                    val settings = container.settings.current()
                    val llm = container.llm(settings)
                    UtilityVoiceParser.parse(spokenText, templates, llm)
                }
                val savedIds = withContext(Dispatchers.IO) {
                    bills.saveVoiceServices(apartmentId, month, parsed.items)
                }
                lastSavedBillId = savedIds.singleOrNull()
                val summary = if (parsed.items.size == 1) {
                    val item = parsed.items.single()
                    "Сохранено: ${item.name} · ${formatRub(item.amountKopecks)}"
                } else {
                    "Сохранено услуг: ${parsed.items.size}"
                }
                snackbarMessage = listOfNotNull(summary, parsed.notice).joinToString(" · ")
                onSuccess()
            } catch (e: CancellationException) {
                throw e
            } catch (e: IllegalArgumentException) {
                voiceError = e.message ?: "Не удалось разобрать фразу"
            } catch (_: Exception) {
                voiceError = "Не удалось сохранить начисление. Попробуйте ещё раз."
            } finally {
                voiceBusy = false
            }
        }
    }

    fun formatNoteVoice(
        spokenText: String,
        onFormatted: (String) -> Unit,
        onError: (String) -> Unit,
    ) {
        if (noteBusy) return
        noteBusy = true
        viewModelScope.launch {
            try {
                val formatted = withContext(Dispatchers.IO) {
                    val settings = container.settings.current()
                    val llm = container.llm(settings)
                    UtilityVoiceParser.formatNote(spokenText, llm)
                }
                onFormatted(formatted)
            } catch (e: CancellationException) {
                throw e
            } catch (e: IllegalArgumentException) {
                onError(e.message ?: "Не удалось распознать заметку")
            } catch (_: Exception) {
                onError("Не удалось обработать заметку")
            } finally {
                noteBusy = false
            }
        }
    }
}
