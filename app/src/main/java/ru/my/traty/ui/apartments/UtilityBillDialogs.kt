package ru.my.traty.ui.apartments

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import ru.my.traty.data.ExpenseWithCategory
import ru.my.traty.data.apartments.UtilityBill
import ru.my.traty.data.apartments.UtilityBillDetails
import ru.my.traty.data.apartments.UtilityCharge
import ru.my.traty.data.apartments.UtilityTemplate
import ru.my.traty.ui.AmountInput
import ru.my.traty.ui.designsystem.components.TratyAmountTextField
import ru.my.traty.ui.designsystem.components.TratyIconButton
import ru.my.traty.ui.designsystem.components.TratyTextButton
import ru.my.traty.ui.designsystem.theme.TratyTheme
import ru.my.traty.ui.formatRub
import ru.my.traty.ui.home.DatePickerModal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

internal data class UtilityBillDraft(val bill: UtilityBill, val charges: List<UtilityCharge> = emptyList())

@Composable
internal fun UtilityBillEditor(draft: UtilityBillDraft, vm: UtilityBillsViewModel, onDismiss: () -> Unit) {
    var title by rememberSaveable(draft) { mutableStateOf(draft.bill.title) }
    var names by rememberSaveable(draft) { mutableStateOf(draft.charges.map { it.name }.ifEmpty { listOf("") }) }
    var amounts by rememberSaveable(draft) {
        mutableStateOf(draft.charges.map { AmountInput.fromKopecks(it.amountKopecks) }.ifEmpty { listOf("") })
    }
    var attempted by rememberSaveable { mutableStateOf(false) }
    val parsed = amounts.map(AmountInput::parseKopecks)
    val localError = if (!attempted) null else when {
        title.isBlank() -> "Введите название квитанции"
        names.any { it.isBlank() } -> "Укажите название каждой услуги"
        parsed.any { it == null } -> "Укажите суммы в рублях, до двух знаков после запятой"
        else -> null
    }
    HousingDialog(
        title = if (draft.bill.id == 0L) "Добавить квитанцию" else "Изменить квитанцию",
        error = localError ?: vm.message.takeIf { attempted },
        busy = vm.busy, onDismiss = onDismiss,
        onSave = {
            attempted = true
            if (title.isNotBlank() && names.all { it.isNotBlank() } && parsed.all { it != null }) {
                vm.save(draft.bill.copy(title = title), names.zip(parsed.filterNotNull(), ::UtilityCharge), onDismiss)
            }
        },
    ) {
        HousingField(title, "Название квитанции") { title = it }
        names.indices.forEach { index ->
            HousingField(names[index], "Услуга") { value ->
                names = names.toMutableList().also { it[index] = value }
            }
            TratyAmountTextField(
                value = amounts[index],
                onValueChange = { value -> amounts = amounts.toMutableList().also { it[index] = value } },
                label = "Начислено",
                enabled = !vm.busy,
                modifier = Modifier.fillMaxWidth(),
            )
            if (names.size > 1) TratyTextButton(onClick = {
                names = names.toMutableList().also { it.removeAt(index) }
                amounts = amounts.toMutableList().also { it.removeAt(index) }
            }) { Text("Убрать строку") }
        }
        TratyTextButton(onClick = { names = names + ""; amounts = amounts + "" }) { Text("Добавить строку") }
    }
}

@Composable
internal fun UtilityPaymentDialog(
    bill: UtilityBillDetails,
    candidates: List<ExpenseWithCategory>,
    vm: UtilityBillsViewModel,
    onDismiss: () -> Unit,
) {
    val today = LocalDate.now()
    var dateText by rememberSaveable { mutableStateOf(HousingDates.format(today)) }
    var dateError by rememberSaveable { mutableStateOf<String?>(null) }
    var choosingDate by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { if (!vm.busy) onDismiss() },
        containerColor = TratyTheme.colors.surface,
        title = { Text("Оплата · ${formatRub(bill.totalKopecks)}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(TratyTheme.spacing.sm)) {
                Text(
                    "Оплата запишется в «Траты» в категорию «Коммунальные услуги» и учтётся в статистике.",
                    style = TratyTheme.typography.bodySmall,
                    color = TratyTheme.colors.onSurfaceVariant,
                )
                HousingField(
                    value = dateText,
                    label = "Дата оплаты (дд.мм.гггг)",
                    trailingIcon = {
                        TratyIconButton(
                            icon = Icons.Filled.DateRange,
                            contentDescription = "Выбрать дату оплаты",
                            onClick = { choosingDate = true },
                            enabled = !vm.busy,
                        )
                    },
                ) {
                    dateText = it
                    dateError = null
                }
                if (candidates.isNotEmpty()) {
                    Text("Или выберите уже записанную трату на эту сумму")
                    candidates.forEach { candidate ->
                        val expense = candidate.expense
                        val date = Instant.ofEpochMilli(expense.timestamp).atZone(ZoneId.systemDefault()).toLocalDate()
                        val label = listOfNotNull(HousingDates.format(date), candidate.categoryName, expense.note, expense.place)
                            .joinToString(" · ")
                        TratyTextButton(onClick = { vm.linkPayment(bill.bill.id, expense.id, onDismiss) }, enabled = !vm.busy) {
                            Text(label)
                        }
                    }
                }
                (dateError ?: vm.message)?.let { Text(it, color = TratyTheme.colors.expense) }
            }
        },
        confirmButton = {
            TratyTextButton(enabled = !vm.busy, onClick = {
                val date = runCatching { HousingDates.parse(dateText) }.getOrNull()
                if (date == null) dateError = "Введите дату в формате дд.мм.гггг"
                else vm.recordPayment(bill.bill.id, date, onDismiss)
            }) { Text("Записать оплату") }
        },
        dismissButton = { TratyTextButton(onClick = onDismiss, enabled = !vm.busy) { Text("Отмена") } },
    )
    if (choosingDate) {
        DatePickerModal(
            initialDate = runCatching { HousingDates.parse(dateText) }.getOrNull(),
            latestDate = today,
            onDateSelected = {
                dateText = HousingDates.format(it)
                dateError = null
            },
            onDismiss = { choosingDate = false },
        )
    }
}

@Composable
internal fun UtilityBillConfirmation(
    bill: UtilityBillDetails,
    delete: Boolean,
    vm: UtilityBillsViewModel,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val action = if (delete) "Удалить квитанцию" else "Отвязать оплату"
    val defaultText = if (delete) {
        "Начисление «${bill.bill.title}» будет удалено. Если оно было оплачено, сама трата сохранится в «Тратах»."
    } else {
        "${utilityPaymentLabel(bill)}.\nЗапись об оплате сохранится в «Тратах»."
    }
    AlertDialog(
        onDismissRequest = { if (!vm.busy) onDismiss() },
        containerColor = TratyTheme.colors.surface,
        title = { Text("$action?") },
        text = { Text(vm.message ?: defaultText) },
        confirmButton = {
            TratyTextButton(
                onClick = onConfirm,
                enabled = !vm.busy,
                contentColor = if (delete) TratyTheme.colors.expense else TratyTheme.colors.primary,
            ) { Text(action) }
        },
        dismissButton = { TratyTextButton(onClick = onDismiss, enabled = !vm.busy) { Text("Отмена") } },
    )
}

@Composable
internal fun UtilityTemplateDeleteDialog(
    template: UtilityTemplate,
    vm: UtilityBillsViewModel,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = { if (!vm.busy) onDismiss() },
        containerColor = TratyTheme.colors.surface,
        title = { Text("Убрать из формата квартиры?") },
        text = {
            Text(
                vm.message
                    ?: "Услуга «${template.name}» больше не будет предлагаться в новых месяцах. Уже записанные начисления сохранятся.",
            )
        },
        confirmButton = {
            TratyTextButton(
                onClick = onConfirm,
                enabled = !vm.busy,
                contentColor = TratyTheme.colors.expense,
            ) { Text("Убрать") }
        },
        dismissButton = { TratyTextButton(onClick = onDismiss, enabled = !vm.busy) { Text("Отмена") } },
    )
}
