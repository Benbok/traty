package ru.my.traty.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import ru.my.traty.data.AppSettings
import ru.my.traty.ui.designsystem.components.TratyCard
import ru.my.traty.ui.designsystem.components.TratyOutlinedButton
import ru.my.traty.ui.designsystem.theme.TratyTheme

@Composable
internal fun NotificationsSettingsCard(
    settings: AppSettings,
    onOpen: () -> Unit,
) {
    val active = listOf(
        settings.utilityMetersNotifyEnabled to "показания до ${settings.utilityMetersDeadlineDay}-го",
        settings.utilityPaymentNotifyEnabled to "оплата ЖКУ до ${settings.utilityPaymentDeadlineDay}-го",
        settings.dailyDigestEnabled to "итог дня",
        settings.budgetAlertsEnabled to "план трат",
        settings.weeklyTasksNotify to "задания",
    ).filter { it.first }.map { it.second }

    val summary = if (active.isEmpty()) {
        "Все настраиваемые уведомления отключены."
    } else {
        "Включены: ${active.joinToString(", ")}."
    }

    TratyCard(
        modifier = Modifier.fillMaxWidth(),
        backgroundColor = TratyTheme.colors.surface,
    ) {
        Column(Modifier.padding(TratyTheme.spacing.lg)) {
            Text("Уведомления", style = TratyTheme.typography.titleMedium)
            Spacer(Modifier.height(TratyTheme.spacing.xs))
            Text(
                summary,
                style = TratyTheme.typography.bodySmall,
                color = TratyTheme.colors.onSurfaceVariant,
            )
            Spacer(Modifier.height(TratyTheme.spacing.md))
            TratyOutlinedButton(onClick = onOpen) { Text("Настроить уведомления") }
        }
    }
}
