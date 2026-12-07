package ru.my.traty.ui.apartments

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.style.TextOverflow
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import ru.my.traty.TratyApp
import ru.my.traty.data.AppSettings
import ru.my.traty.data.apartments.UtilityBillDetails
import ru.my.traty.data.apartments.UtilityMonthlyEntry
import ru.my.traty.data.apartments.UtilityTemplate
import ru.my.traty.speech.SpeechEngines
import ru.my.traty.ui.AmountInput
import ru.my.traty.ui.capture.ChimeRecordCues
import ru.my.traty.ui.capture.RecordController
import ru.my.traty.ui.capture.RecordState
import ru.my.traty.ui.designsystem.components.*
import ru.my.traty.ui.designsystem.theme.TratyTheme
import ru.my.traty.ui.formatRub
import ru.my.traty.ui.stats.ModeChip

internal data class UtilityServiceDraft(
    val apartmentId: Long,
    val month: Int,
    val billId: Long = 0L,
    val templateId: Long? = null,
    val name: String = "",
    val amountKopecks: Long? = null,
    val lastAmountKopecks: Long? = null,
    val note: String? = null,
    val templateOnly: Boolean = false,
    val isPaid: Boolean = false,
) {
    companion object {
        fun fromEntered(details: UtilityBillDetails, template: UtilityTemplate?): UtilityServiceDraft =
            UtilityServiceDraft(
                apartmentId = details.bill.apartmentId,
                month = details.bill.month,
                billId = details.bill.id,
                templateId = template?.id,
                name = details.bill.title,
                amountKopecks = details.totalKopecks,
                note = details.bill.note ?: template?.note,
                isPaid = details.payment != null,
            )

        fun fromTemplate(apartmentId: Long, month: Int, entry: UtilityMonthlyEntry.PendingTemplate): UtilityServiceDraft =
            UtilityServiceDraft(
                apartmentId = apartmentId,
                month = month,
                templateId = entry.template.id,
                name = entry.template.name,
                amountKopecks = null,
                lastAmountKopecks = entry.lastAmountKopecks,
                note = entry.template.note,
            )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun UtilityServiceEditorSheet(
    draft: UtilityServiceDraft,
    templates: List<UtilityTemplate>,
    vm: UtilityBillsViewModel,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable(draft) { mutableStateOf(draft.name) }
    var amountText by rememberSaveable(draft) {
        mutableStateOf(draft.amountKopecks?.let(AmountInput::fromKopecks).orEmpty())
    }
    var note by rememberSaveable(draft) { mutableStateOf(draft.note.orEmpty()) }
    var saveAsTemplate by rememberSaveable(draft) { mutableStateOf(true) }
    var markPaidToday by rememberSaveable(draft) { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var noteVoiceBusy by remember { mutableStateOf(false) }

    val parsedAmount = if (draft.templateOnly) 0L else AmountInput.parseKopecks(amountText)
    val canSave = !vm.busy && !vm.noteBusy && !noteVoiceBusy && name.isNotBlank() &&
        (draft.templateOnly || (parsedAmount != null && parsedAmount >= 0L))

    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { it != SheetValue.Hidden || (!vm.busy && !vm.noteBusy) },
    )
    ModalBottomSheet(
        onDismissRequest = { if (!vm.busy && !vm.noteBusy) onDismiss() },
        sheetState = sheetState,
        containerColor = TratyTheme.colors.surface,
    ) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.9f)) {
            Text(
                text = when {
                    draft.templateOnly -> "Формат услуги"
                    draft.billId == 0L -> "Новое начисление"
                    else -> "Редактировать начисление"
                },
                style = TratyTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = TratyTheme.spacing.lg)
                    .padding(bottom = TratyTheme.spacing.md),
            )
            UtilityServiceEditorFields(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                draft = draft,
                templates = templates,
                vm = vm,
                name = name,
                onNameChange = { name = it; error = null },
                amountText = amountText,
                onAmountChange = { amountText = it; error = null },
                note = note,
                onNoteChange = { note = it; error = null },
                saveAsTemplate = saveAsTemplate,
                onSaveAsTemplateChange = { saveAsTemplate = it },
                markPaidToday = markPaidToday,
                canMarkPaidToday = (parsedAmount ?: 0L) > 0L,
                onMarkPaidTodayChange = { markPaidToday = it },
                onError = { error = it },
                onNoteVoiceBusy = { noteVoiceBusy = it },
            )
            HorizontalDivider(color = TratyTheme.colors.borderSubtle)
            UtilityEditorActions(
                busy = vm.busy || vm.noteBusy,
                canSave = canSave,
                error = error ?: vm.message,
                onDismiss = onDismiss,
                onSave = {
                    val cleanName = name.trim()
                    if (cleanName.isBlank()) {
                        error = "Введите название услуги"
                        return@UtilityEditorActions
                    }
                    if (draft.templateOnly) {
                        val tpl = UtilityTemplate(
                            id = draft.templateId ?: 0L,
                            apartmentId = draft.apartmentId,
                            name = cleanName,
                            note = note.trim().ifBlank { null },
                            fromMonth = draft.month,
                        )
                        vm.saveTemplate(tpl, onDismiss)
                    } else {
                        val kopecks = parsedAmount
                        if (kopecks == null || kopecks < 0L) {
                            error = "Укажите сумму в рублях"
                            return@UtilityEditorActions
                        }
                        vm.saveService(
                            apartmentId = draft.apartmentId,
                            month = draft.month,
                            billId = draft.billId,
                            templateId = draft.templateId,
                            name = cleanName,
                            amountKopecks = kopecks,
                            note = note,
                            saveAsTemplate = saveAsTemplate,
                            markPaidToday = markPaidToday && !draft.isPaid && kopecks > 0L,
                            onSaved = onDismiss,
                        )
                    }
                },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UtilityServiceEditorFields(
    modifier: Modifier,
    draft: UtilityServiceDraft,
    templates: List<UtilityTemplate>,
    vm: UtilityBillsViewModel,
    name: String,
    onNameChange: (String) -> Unit,
    amountText: String,
    onAmountChange: (String) -> Unit,
    note: String,
    onNoteChange: (String) -> Unit,
    saveAsTemplate: Boolean,
    onSaveAsTemplateChange: (Boolean) -> Unit,
    markPaidToday: Boolean,
    canMarkPaidToday: Boolean,
    onMarkPaidTodayChange: (Boolean) -> Unit,
    onError: (String?) -> Unit,
    onNoteVoiceBusy: (Boolean) -> Unit,
) {
    Column(
        modifier.verticalScroll(rememberScrollState())
            .padding(horizontal = TratyTheme.spacing.lg)
            .padding(bottom = TratyTheme.spacing.md),
        verticalArrangement = Arrangement.spacedBy(TratyTheme.spacing.md),
    ) {
        OutlinedTextField(
            value = name,
            onValueChange = onNameChange,
            label = { Text("Название услуги") },
            placeholder = { Text("Например, Электроснабжение") },
            singleLine = true,
            shape = TratyTheme.shapes.small,
            modifier = Modifier.fillMaxWidth(),
        )
        if (draft.billId == 0L && !draft.templateOnly && templates.isNotEmpty() && name.isBlank()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(TratyTheme.spacing.xs),
                verticalArrangement = Arrangement.spacedBy(TratyTheme.spacing.xs),
            ) {
                templates.take(6).forEach { tpl ->
                    ModeChip(tpl.name, selected = false) {
                        onNameChange(tpl.name)
                        if (note.isBlank() && !tpl.note.isNullOrBlank()) onNoteChange(tpl.note)
                    }
                }
            }
        }
        if (!draft.templateOnly) {
            TratyAmountTextField(
                value = amountText,
                onValueChange = onAmountChange,
                label = "Начислено",
                enabled = !vm.busy,
                modifier = Modifier.fillMaxWidth(),
            )
            draft.lastAmountKopecks?.takeIf { it > 0L }?.let { prev ->
                ModeChip("Как в прошлом месяце · ${formatRub(prev)}", selected = false) {
                    onAmountChange(AmountInput.fromKopecks(prev))
                }
            }
        }
        OutlinedTextField(
            value = note,
            onValueChange = onNoteChange,
            label = { Text("Заметка (поставщик, л/с, детали)") },
            placeholder = { Text("Например, Мосэнергосбыт · л/с 45218-99") },
            minLines = 2,
            maxLines = 4,
            shape = TratyTheme.shapes.small,
            modifier = Modifier.fillMaxWidth(),
        )
        UtilityNoteVoiceInput(
            enabled = !vm.busy && !vm.noteBusy,
            aiFormatting = vm.noteBusy,
            onSpoken = { spoken ->
                vm.formatNoteVoice(
                    spokenText = spoken,
                    onFormatted = { formatted ->
                        onNoteChange(if (note.isBlank()) formatted else "$note · $formatted")
                    },
                    onError = onError,
                )
            },
            onError = onError,
            onBusy = onNoteVoiceBusy,
        )
        if (!draft.templateOnly) {
            TratyCard(Modifier.fillMaxWidth(), backgroundColor = TratyTheme.colors.surfaceContainer) {
                TratySwitchRow(
                    title = "Сохранить формат для следующих месяцев",
                    subtitle = "Услуга и заметка будут автоматически появляться каждый месяц",
                    checked = saveAsTemplate,
                    enabled = !vm.busy,
                    onCheckedChange = onSaveAsTemplateChange,
                )
            }
            if (!draft.isPaid) {
                TratyCard(Modifier.fillMaxWidth(), backgroundColor = TratyTheme.colors.surfaceContainer) {
                    TratySwitchRow(
                        title = "Отметить оплаченной сегодня",
                        subtitle = "Создаст запись в «Тратах» (Коммунальные услуги) и учтётся в статистике",
                        checked = markPaidToday && canMarkPaidToday,
                        enabled = !vm.busy && canMarkPaidToday,
                        onCheckedChange = onMarkPaidTodayChange,
                    )
                }
            }
        }
    }
}

@Composable
private fun UtilityEditorActions(
    busy: Boolean,
    canSave: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = TratyTheme.spacing.lg, vertical = TratyTheme.spacing.md),
        verticalArrangement = Arrangement.spacedBy(TratyTheme.spacing.sm),
    ) {
        if (error != null) Text(
            error, style = TratyTheme.typography.bodySmall, color = TratyTheme.colors.expense,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(TratyTheme.spacing.sm)) {
            TratyOutlinedButton(
                onClick = onDismiss,
                enabled = !busy,
                modifier = Modifier.weight(1f),
            ) { Text("Отмена") }
            TratyButton(
                onClick = onSave,
                enabled = canSave && !busy,
                modifier = Modifier.weight(1f),
            ) { Text(if (busy) "Сохранение…" else "Сохранить") }
        }
    }
}

@Composable
private fun UtilityNoteVoiceInput(
    enabled: Boolean,
    aiFormatting: Boolean,
    onSpoken: (String) -> Unit,
    onError: (String) -> Unit,
    onBusy: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val spokenCallback by rememberUpdatedState(onSpoken)
    val errorCallback by rememberUpdatedState(onError)
    val busyCallback by rememberUpdatedState(onBusy)
    val enabledNow by rememberUpdatedState(enabled)
    val settings by produceState<AppSettings?>(null) {
        try { value = (context.applicationContext as TratyApp).container.settings.current() }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { errorCallback("Не удалось загрузить настройки записи") }
    }
    val settingsNow by rememberUpdatedState(settings)
    val recorder = remember {
        RecordController(
            { SpeechEngines.create(context, requireNotNull(settingsNow)) },
            ChimeRecordCues(),
        ) { spokenCallback(it) }
    }
    val state by recorder.state.collectAsStateWithLifecycle()
    DisposableEffect(recorder) { onDispose { recorder.cancel() } }
    LaunchedEffect(state) {
        onBusy(state is RecordState.Listening || state is RecordState.Recognizing)
        (state as? RecordState.Error)?.let { errorCallback(it.message) }
    }
    fun toggle() {
        try {
            focus.clearFocus()
            keyboard?.hide()
            recorder.toggle()
            busyCallback(recorder.state.value is RecordState.Listening || recorder.state.value is RecordState.Recognizing)
        } catch (_: Exception) {
            recorder.cancel()
            busyCallback(false)
            errorCallback("Не удалось включить микрофон")
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted && enabledNow && settingsNow != null) toggle()
        else if (!granted) errorCallback("Для голосового ввода нужен доступ к микрофону")
    }
    TratyTonalButton(
        modifier = Modifier.fillMaxWidth(),
        enabled = enabled && settings != null && state !is RecordState.Recognizing && !aiFormatting,
        onClick = {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                toggle()
            } else {
                permission.launch(Manifest.permission.RECORD_AUDIO)
            }
        },
    ) {
        Icon(if (state is RecordState.Listening) Icons.Filled.Stop else Icons.Filled.Mic, contentDescription = null)
        Spacer(Modifier.width(TratyTheme.spacing.xs))
        Text(
            when {
                aiFormatting -> "Оформляю заметку…"
                state is RecordState.Listening -> "Закончить диктовку заметки"
                state is RecordState.Recognizing -> "Распознаю…"
                else -> "Надиктовать заметку (л/с, поставщик)"
            },
        )
    }
}
