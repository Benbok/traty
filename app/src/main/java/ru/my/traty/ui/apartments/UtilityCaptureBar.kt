package ru.my.traty.ui.apartments

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import ru.my.traty.TratyApp
import ru.my.traty.data.AppSettings
import ru.my.traty.speech.SpeechEngines
import ru.my.traty.ui.capture.ChimeRecordCues
import ru.my.traty.ui.capture.MicButton
import ru.my.traty.ui.capture.RecordController
import ru.my.traty.ui.capture.RecordState
import ru.my.traty.ui.designsystem.components.TratyIconButton
import ru.my.traty.ui.designsystem.theme.TratyTheme

@Composable
internal fun UtilityCaptureBar(
    busy: Boolean,
    error: String?,
    onVoiceText: (String) -> Unit,
    onError: (String) -> Unit,
    onShare: () -> Unit,
) {
    val context = LocalContext.current
    val textCallback by rememberUpdatedState(onVoiceText)
    val errorCallback by rememberUpdatedState(onError)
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
        ) { textCallback(it) }
    }
    val recordState by recorder.state.collectAsStateWithLifecycle()
    DisposableEffect(recorder) { onDispose { recorder.cancel() } }
    LaunchedEffect(recordState) {
        (recordState as? RecordState.Error)?.let { errorCallback(it.message) }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted && settingsNow != null) recorder.toggle()
        else if (!granted) errorCallback("Для голосового ввода нужен доступ к микрофону")
    }
    var typing by rememberSaveable { mutableStateOf(false) }
    var draftText by rememberSaveable { mutableStateOf("") }

    Surface(
        color = TratyTheme.colors.surface,
        tonalElevation = TratyTheme.spacing.xs,
    ) {
        Column(Modifier.fillMaxWidth().imePadding()) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = TratyTheme.spacing.lg, vertical = TratyTheme.spacing.xs),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (!error.isNullOrBlank()) {
                    Text(
                        text = error,
                        style = TratyTheme.typography.bodySmall,
                        color = TratyTheme.colors.expense,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(bottom = TratyTheme.spacing.xs),
                    )
                }
                if (typing) {
                    UtilityQuickTextRow(
                        text = draftText,
                        busy = busy,
                        onTextChange = { draftText = it },
                        onSubmit = {
                            val text = draftText
                            draftText = ""
                            typing = false
                            onVoiceText(text)
                        },
                    )
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        TratyIconButton(
                            icon = Icons.Filled.Share,
                            contentDescription = "Поделиться сводкой",
                            onClick = onShare,
                            enabled = recordState is RecordState.Idle && !busy,
                            containerColor = TratyTheme.colors.surfaceContainer,
                            tint = TratyTheme.colors.onSurfaceVariant,
                        )
                    }
                    MicButton(
                        modifier = Modifier.width(84.dp),
                        state = recordState,
                        busy = busy,
                        compact = true,
                        onClick = {
                            if (settingsNow == null) return@MicButton
                            if (recordState is RecordState.Listening ||
                                ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                            ) {
                                recorder.toggle()
                            } else {
                                permission.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        },
                    )
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                        TratyIconButton(
                            icon = Icons.Filled.Edit,
                            contentDescription = "Ввести текстом",
                            onClick = { typing = !typing },
                            enabled = recordState is RecordState.Idle && !busy,
                            containerColor = if (typing) TratyTheme.colors.primaryContainer else TratyTheme.colors.surfaceContainer,
                            tint = if (typing) TratyTheme.colors.primary else TratyTheme.colors.onSurfaceVariant,
                        )
                    }
                }
                val hint = when (val s = recordState) {
                    is RecordState.Listening -> s.partial.ifBlank { "Слушаю…" }
                    is RecordState.Recognizing -> "Распознаю…"
                    else -> if (busy) "Сохраняю…" else null
                }
                if (hint != null) {
                    Text(
                        text = hint,
                        style = TratyTheme.typography.bodySmall,
                        color = TratyTheme.colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            HorizontalDivider(color = TratyTheme.colors.borderSubtle)
        }
    }
}

@Composable
private fun UtilityQuickTextRow(
    text: String,
    busy: Boolean,
    onTextChange: (String) -> Unit,
    onSubmit: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(bottom = TratyTheme.spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TratyTheme.spacing.xs),
    ) {
        OutlinedTextField(
            value = text,
            onValueChange = onTextChange,
            placeholder = { Text("Например: Электроснабжение 1800, л/с 123") },
            singleLine = true,
            shape = TratyTheme.shapes.small,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = {
                if (text.isNotBlank() && !busy) onSubmit()
            }),
            modifier = Modifier.weight(1f),
        )
        TratyIconButton(
            icon = Icons.AutoMirrored.Filled.Send,
            contentDescription = "Добавить запись",
            enabled = text.isNotBlank() && !busy,
            tint = TratyTheme.colors.primary,
            containerColor = TratyTheme.colors.primaryContainer,
            onClick = onSubmit,
        )
    }
}
