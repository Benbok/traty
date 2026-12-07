package ru.my.traty.ui.settings

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ru.my.traty.data.recurring.canNotify
import ru.my.traty.data.utilityReminders
import ru.my.traty.ui.designsystem.components.TratyCard
import ru.my.traty.ui.designsystem.components.TratyHeaderCard
import ru.my.traty.ui.designsystem.components.TratyOutlinedButton
import ru.my.traty.ui.designsystem.components.TratySwitchRow
import ru.my.traty.ui.designsystem.theme.TratyTheme

@Composable
fun NotificationsSettingsScreen(
    onBack: () -> Unit,
    vm: NotificationsSettingsViewModel = viewModel(),
) {
    BackHandler(onBack = onBack)
    val saved by vm.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var hasPermission by remember { mutableStateOf(context.canNotify()) }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) hasPermission = context.canNotify()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        hasPermission = context.canNotify()
    }
    val requestIfNeeded = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !context.canNotify()) {
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    val toggleWithPermission: (Boolean, (Boolean) -> Unit) -> Unit = { enabled, apply ->
        apply(enabled)
        if (enabled) requestIfNeeded()
    }
    val anyEnabled = saved.utilityMetersNotifyEnabled ||
        saved.utilityPaymentNotifyEnabled ||
        saved.dailyDigestEnabled ||
        saved.budgetAlertsEnabled ||
        saved.weeklyTasksNotify

    Scaffold(
        containerColor = TratyTheme.colors.background,
        topBar = {
            TratyHeaderCard(
                modifier = Modifier.statusBarsPadding(),
                title = "Уведомления",
                subtitle = "Напоминания о ЖКУ, итогах дня и планах",
                onBack = onBack,
            )
        },
    ) { pad ->
        LazyColumn(
            Modifier
                .padding(pad)
                .consumeWindowInsets(pad)
                .fillMaxSize(),
            contentPadding = PaddingValues(
                start = TratyTheme.spacing.lg,
                end = TratyTheme.spacing.lg,
                bottom = TratyTheme.spacing.xxl,
            ),
            verticalArrangement = Arrangement.spacedBy(TratyTheme.spacing.md),
        ) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasPermission && anyEnabled) {
                item { NotificationPermissionCard(onRequest = requestIfNeeded) }
            }
            vm.errorMessage?.let { msg ->
                item {
                    Text(
                        msg,
                        color = TratyTheme.colors.expense,
                        style = TratyTheme.typography.bodySmall,
                    )
                }
            }
            item {
                UtilityReminderSettingsCard(
                    reminders = saved.utilityReminders(),
                    onMetersEnabled = { toggleWithPermission(it, vm::setUtilityMetersEnabled) },
                    onMetersDeadlineDay = vm::setUtilityMetersDeadlineDay,
                    onMetersDaysBefore = vm::setUtilityMetersDaysBefore,
                    onPaymentEnabled = { toggleWithPermission(it, vm::setUtilityPaymentEnabled) },
                    onPaymentDeadlineDay = vm::setUtilityPaymentDeadlineDay,
                    onPaymentDaysBefore = vm::setUtilityPaymentDaysBefore,
                )
            }
            item {
                DailyDigestSettingsCard(
                    enabled = saved.dailyDigestEnabled,
                    time = saved.dailyDigestTime,
                    onEnabledChange = { toggleWithPermission(it, vm::setDailyDigestEnabled) },
                    onTimeChange = vm::setDailyDigestTime,
                )
            }
            item {
                ToggleNotificationCard(
                    title = "Уведомлять о плане",
                    subtitle = "Когда потрачено 80 % плана категории или общего лимита и когда план выбран.",
                    checked = saved.budgetAlertsEnabled,
                    onCheckedChange = { toggleWithPermission(it, vm::setBudgetAlertsEnabled) },
                )
            }
            item {
                ToggleNotificationCard(
                    title = "Напоминать о заданиях",
                    subtitle = "Новые задания в понедельник утром, итог в воскресенье вечером.",
                    checked = saved.weeklyTasksNotify,
                    onCheckedChange = { toggleWithPermission(it, vm::setWeeklyTasksNotify) },
                )
            }
        }
    }
}

@Composable
private fun NotificationPermissionCard(onRequest: () -> Unit) {
    TratyCard(
        modifier = Modifier.fillMaxWidth(),
        backgroundColor = TratyTheme.colors.surfaceContainer,
    ) {
        Column(Modifier.padding(TratyTheme.spacing.lg)) {
            Text("Уведомления отключены в системе", style = TratyTheme.typography.titleSmall)
            Spacer(Modifier.height(TratyTheme.spacing.xs))
            Text(
                "Разрешите приложению отправлять уведомления, чтобы не пропустить сроки передачи показаний и оплаты.",
                style = TratyTheme.typography.bodySmall,
                color = TratyTheme.colors.onSurfaceVariant,
            )
            Spacer(Modifier.height(TratyTheme.spacing.md))
            TratyOutlinedButton(onClick = onRequest) { Text("Разрешить уведомления") }
        }
    }
}

@Composable
private fun ToggleNotificationCard(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    TratyCard(modifier = Modifier.fillMaxWidth(), backgroundColor = TratyTheme.colors.surface) {
        TratySwitchRow(
            title = title,
            subtitle = subtitle,
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}
