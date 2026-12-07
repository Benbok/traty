package ru.my.traty.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import ru.my.traty.data.apartments.MAX_UTILITY_DAYS_BEFORE
import ru.my.traty.data.apartments.MAX_UTILITY_DEADLINE_DAY
import ru.my.traty.data.apartments.MIN_UTILITY_DAYS_BEFORE
import ru.my.traty.data.apartments.MIN_UTILITY_DEADLINE_DAY
import ru.my.traty.data.apartments.UtilityReminderConfig
import ru.my.traty.data.apartments.UtilityReminderSettings
import ru.my.traty.data.apartments.describeUtilityReminderWindow
import ru.my.traty.ui.designsystem.components.TratyCard
import ru.my.traty.ui.designsystem.components.TratyOptionSheet
import ru.my.traty.ui.designsystem.components.TratyPickRow
import ru.my.traty.ui.designsystem.components.TratyRowDivider
import ru.my.traty.ui.designsystem.components.TratySwitchRow
import ru.my.traty.ui.designsystem.theme.TratyTheme
import ru.my.traty.ui.pluralRu

private enum class UtilityPicker {
    METERS_DAY,
    METERS_BEFORE,
    PAYMENT_DAY,
    PAYMENT_BEFORE,
}

@Composable
internal fun UtilityReminderSettingsCard(
    reminders: UtilityReminderSettings,
    onMetersEnabled: (Boolean) -> Unit,
    onMetersDeadlineDay: (Int) -> Unit,
    onMetersDaysBefore: (Int) -> Unit,
    onPaymentEnabled: (Boolean) -> Unit,
    onPaymentDeadlineDay: (Int) -> Unit,
    onPaymentDaysBefore: (Int) -> Unit,
) {
    var activePicker by rememberSaveable { mutableStateOf<UtilityPicker?>(null) }

    TratyCard(modifier = Modifier.fillMaxWidth(), backgroundColor = TratyTheme.colors.surface) {
        Column {
            Text(
                "Квартиры и ЖКУ",
                style = TratyTheme.typography.titleMedium,
                modifier = Modifier.padding(
                    start = TratyTheme.spacing.lg,
                    end = TratyTheme.spacing.lg,
                    top = TratyTheme.spacing.lg,
                    bottom = TratyTheme.spacing.xs,
                ),
            )
            UtilityReminderBlock(
                title = "Передача показаний",
                conditionHint = "если показания не переданы",
                deadlineLabel = "Срок сдачи",
                config = reminders.meters,
                onToggle = onMetersEnabled,
                onPickDeadline = { activePicker = UtilityPicker.METERS_DAY },
                onPickDaysBefore = { activePicker = UtilityPicker.METERS_BEFORE },
            )
            TratyRowDivider()
            UtilityReminderBlock(
                title = "Оплата ЖКУ",
                conditionHint = "если есть неоплаченные начисления",
                deadlineLabel = "Срок оплаты",
                config = reminders.payments,
                onToggle = onPaymentEnabled,
                onPickDeadline = { activePicker = UtilityPicker.PAYMENT_DAY },
                onPickDaysBefore = { activePicker = UtilityPicker.PAYMENT_BEFORE },
            )
        }
    }

    UtilityReminderPickerSheet(
        picker = activePicker,
        reminders = reminders,
        onDismiss = { activePicker = null },
        onMetersDeadlineDay = onMetersDeadlineDay,
        onMetersDaysBefore = onMetersDaysBefore,
        onPaymentDeadlineDay = onPaymentDeadlineDay,
        onPaymentDaysBefore = onPaymentDaysBefore,
    )
}

@Composable
private fun UtilityReminderBlock(
    title: String,
    conditionHint: String,
    deadlineLabel: String,
    config: UtilityReminderConfig,
    onToggle: (Boolean) -> Unit,
    onPickDeadline: () -> Unit,
    onPickDaysBefore: () -> Unit,
) {
    val subtitle = if (config.enabled) {
        "${describeUtilityReminderWindow(config)} · $conditionHint"
    } else {
        "Напоминания отключены"
    }
    TratySwitchRow(
        title = title,
        subtitle = subtitle,
        checked = config.enabled,
        onCheckedChange = onToggle,
    )
    if (config.enabled) {
        TratyPickRow(
            label = deadlineLabel,
            value = "до ${config.deadlineDay} числа",
            onClick = onPickDeadline,
        )
        TratyPickRow(
            label = "Начинать за",
            value = formatDaysBefore(config.daysBefore),
            onClick = onPickDaysBefore,
        )
    }
}

@Composable
private fun UtilityReminderPickerSheet(
    picker: UtilityPicker?,
    reminders: UtilityReminderSettings,
    onDismiss: () -> Unit,
    onMetersDeadlineDay: (Int) -> Unit,
    onMetersDaysBefore: (Int) -> Unit,
    onPaymentDeadlineDay: (Int) -> Unit,
    onPaymentDaysBefore: (Int) -> Unit,
) {
    val current = picker ?: return
    val dayOptions = (MIN_UTILITY_DEADLINE_DAY..MAX_UTILITY_DEADLINE_DAY).map { day ->
        "$day число" to day.toString()
    }
    val beforeOptions = (MIN_UTILITY_DAYS_BEFORE..MAX_UTILITY_DAYS_BEFORE).map { days ->
        formatDaysBefore(days) to days.toString()
    }
    val (title, options, selected) = when (current) {
        UtilityPicker.METERS_DAY -> Triple("Срок сдачи показаний", dayOptions, reminders.meters.deadlineDay.toString())
        UtilityPicker.METERS_BEFORE -> Triple("За сколько дней напоминать", beforeOptions, reminders.meters.daysBefore.toString())
        UtilityPicker.PAYMENT_DAY -> Triple("Срок оплаты ЖКУ", dayOptions, reminders.payments.deadlineDay.toString())
        UtilityPicker.PAYMENT_BEFORE -> Triple("За сколько дней напоминать", beforeOptions, reminders.payments.daysBefore.toString())
    }
    TratyOptionSheet(
        title = title,
        options = options,
        selected = selected,
        onDismiss = onDismiss,
        onPick = { raw ->
            val value = raw.toIntOrNull() ?: return@TratyOptionSheet
            when (current) {
                UtilityPicker.METERS_DAY -> onMetersDeadlineDay(value)
                UtilityPicker.METERS_BEFORE -> onMetersDaysBefore(value)
                UtilityPicker.PAYMENT_DAY -> onPaymentDeadlineDay(value)
                UtilityPicker.PAYMENT_BEFORE -> onPaymentDaysBefore(value)
            }
            onDismiss()
        },
    )
}

private fun formatDaysBefore(days: Int): String = if (days == 0) {
    "Только в день срока"
} else {
    "За $days ${pluralRu(days.toLong(), "день", "дня", "дней")}"
}
