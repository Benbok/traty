package ru.my.traty.ui.assistant

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import ru.my.traty.ui.capture.RecordState
import ru.my.traty.ui.designsystem.components.TratyIconButton
import ru.my.traty.ui.designsystem.theme.TratyTheme
import ru.my.traty.ui.stats.ModeChip

private val SUGGESTIONS = listOf(
    "Сколько я потратил в этом месяце?",
    "На что ушло больше всего?",
    "Сравни с прошлым месяцем",
    "Как менялись траты по месяцам?",
    "Когда я последний раз был в кафе?",
    "Топ-5 покупок за месяц",
    "Какие у меня подписки?",
    "Могу ли я потратить 10 000 ₽ до конца месяца?",
    "Как я иду по плану трат?",
    "Предложи план трат на месяц",
    "Сколько у меня денег на счёте?",
    "Где я могу сэкономить?",
    "Итог недели",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AssistantIntro(hasAi: Boolean, onPick: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = TratyTheme.spacing.lg, vertical = TratyTheme.spacing.md)) {
        Text(
            "Цифры считает приложение по вашим записям на телефоне. В ИИ уходят только итоговые суммы, названия категорий и мест, " +
                "а он объясняет их и подсказывает, что можно сделать.",
            style = TratyTheme.typography.bodySmall,
            color = TratyTheme.colors.onSurfaceVariant,
        )
        if (!hasAi) {
            Spacer(Modifier.height(TratyTheme.spacing.sm))
            Text(
                "Сейчас выбран разбор без ИИ: простые вопросы я понимаю по ключевым словам. Для свободных формулировок подключите DeepSeek в Настройках → «Разбор фраз и ИИ».",
                style = TratyTheme.typography.bodySmall,
                color = TratyTheme.colors.warning,
            )
        }
        Spacer(Modifier.height(TratyTheme.spacing.md))
        Text("Можно спросить", style = TratyTheme.typography.labelMedium, color = TratyTheme.colors.onSurfaceVariant)
        Spacer(Modifier.height(TratyTheme.spacing.xs))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(TratyTheme.spacing.xs),
            verticalArrangement = Arrangement.spacedBy(TratyTheme.spacing.xs),
        ) {
            SUGGESTIONS.forEach { s -> ModeChip(s, selected = false, onClick = { onPick(s) }) }
        }
    }
}

@Composable
internal fun AssistantUserBubble(text: String) {
    Box(Modifier.fillMaxWidth().padding(horizontal = TratyTheme.spacing.lg), contentAlignment = Alignment.CenterEnd) {
        Text(
            text,
            style = TratyTheme.typography.bodyMedium,
            color = TratyTheme.colors.onPrimaryContainer,
            modifier = Modifier
                .widthIn(max = 300.dp)
                .background(TratyTheme.colors.primaryContainer, TratyTheme.shapes.medium)
                .padding(horizontal = TratyTheme.spacing.md, vertical = TratyTheme.spacing.sm),
        )
    }
}

@Composable
internal fun AssistantThinking() {
    Row(
        Modifier.padding(horizontal = TratyTheme.spacing.lg, vertical = TratyTheme.spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TratyTheme.spacing.sm),
    ) {
        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = TratyTheme.colors.primary)
        Text("Считаю и думаю…", style = TratyTheme.typography.bodySmall, color = TratyTheme.colors.onSurfaceVariant)
    }
}

@Composable
internal fun AssistantInputBar(
    value: String,
    onValueChange: (String) -> Unit,
    recordState: RecordState,
    busy: Boolean,
    onSend: () -> Unit,
    onMic: () -> Unit,
) {
    val listening = recordState as? RecordState.Listening
    val recognizing = recordState is RecordState.Recognizing
    Column(Modifier.fillMaxWidth().background(TratyTheme.colors.surface)) {
        HorizontalDivider(color = TratyTheme.colors.borderSubtle)
        val hint = when {
            recognizing -> "Распознаю…"
            listening != null -> listening.partial.ifBlank { "Слушаю… нажмите ещё раз, когда закончите" }
            recordState is RecordState.Error -> recordState.message
            else -> null
        }
        if (hint != null) {
            Text(
                hint,
                style = TratyTheme.typography.bodySmall,
                color = TratyTheme.colors.onSurfaceVariant,
                modifier = Modifier.padding(start = TratyTheme.spacing.lg, end = TratyTheme.spacing.lg, top = TratyTheme.spacing.sm),
            )
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = TratyTheme.spacing.md, vertical = TratyTheme.spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TratyTheme.spacing.xs),
        ) {
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                placeholder = { Text("Спросите о тратах…") },
                modifier = Modifier.weight(1f),
                shape = TratyTheme.shapes.small,
                maxLines = 4,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { if (!busy && value.isNotBlank()) onSend() }),
            )
            if (value.isBlank()) {
                TratyIconButton(
                    icon = if (listening != null) Icons.Filled.Stop else Icons.Filled.Mic,
                    contentDescription = if (listening != null) "Закончить запись" else "Спросить голосом",
                    onClick = onMic,
                    enabled = !busy && !recognizing,
                    containerColor = TratyTheme.colors.primary,
                    tint = TratyTheme.colors.onPrimary,
                    modifier = Modifier.size(48.dp),
                )
            } else {
                TratyIconButton(
                    icon = Icons.AutoMirrored.Filled.Send,
                    contentDescription = "Отправить",
                    onClick = onSend,
                    enabled = !busy,
                    containerColor = TratyTheme.colors.primary,
                    tint = TratyTheme.colors.onPrimary,
                    modifier = Modifier.size(48.dp),
                )
            }
        }
    }
}
