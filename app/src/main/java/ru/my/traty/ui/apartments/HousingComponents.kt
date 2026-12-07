package ru.my.traty.ui.apartments

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apartment
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.my.traty.ui.designsystem.components.*
import ru.my.traty.ui.designsystem.theme.TratyTheme
import ru.my.traty.ui.formatMonth
import java.time.YearMonth

internal enum class HousingBadgeTone { POSITIVE, WARNING, NEUTRAL }

@Composable
internal fun HousingStatusBadge(
    text: String,
    tone: HousingBadgeTone,
    modifier: Modifier = Modifier,
) {
    val (bg, fg) = when (tone) {
        HousingBadgeTone.POSITIVE -> TratyTheme.colors.primaryContainer to TratyTheme.colors.primary
        HousingBadgeTone.WARNING -> TratyTheme.colors.expenseContainer to TratyTheme.colors.expense
        HousingBadgeTone.NEUTRAL -> TratyTheme.colors.surfaceContainer to TratyTheme.colors.onSurfaceVariant
    }
    Surface(
        modifier = modifier,
        shape = TratyTheme.shapes.small,
        color = bg,
    ) {
        Text(
            text = text,
            style = TratyTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = TratyTheme.spacing.sm, vertical = TratyTheme.spacing.xs),
        )
    }
}

@Composable
internal fun HousingMonthBar(
    month: YearMonth,
    onMonthChange: (YearMonth) -> Unit,
    statusText: String? = null,
    statusTone: HousingBadgeTone = HousingBadgeTone.NEUTRAL,
    pickerTitle: String = "Выберите месяц",
) {
    var picking by rememberSaveable { mutableStateOf(false) }
    TratyCard(modifier = Modifier.fillMaxWidth(), shape = TratyTheme.shapes.large) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = TratyTheme.spacing.sm, vertical = TratyTheme.spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            TratyIconButton(
                icon = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                contentDescription = "Предыдущий месяц",
                onClick = { onMonthChange(month.minusMonths(1)) },
                containerColor = TratyTheme.colors.surfaceContainer,
                modifier = Modifier.size(TratyTheme.spacing.huge),
            )
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(TratyTheme.spacing.xs),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(TratyTheme.shapes.small)
                        .clickable { picking = true }
                        .padding(horizontal = TratyTheme.spacing.sm, vertical = TratyTheme.spacing.xxs),
                ) {
                    Icon(
                        imageVector = Icons.Filled.CalendarMonth,
                        contentDescription = null,
                        tint = TratyTheme.colors.primary,
                        modifier = Modifier.size(TratyTheme.spacing.lg),
                    )
                    Spacer(Modifier.width(TratyTheme.spacing.xs))
                    Text(
                        text = formatMonth(month),
                        style = TratyTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = TratyTheme.colors.onSurface,
                    )
                    Icon(
                        imageVector = Icons.Filled.ArrowDropDown,
                        contentDescription = null,
                        tint = TratyTheme.colors.onSurfaceVariant,
                    )
                }
                if (!statusText.isNullOrBlank()) {
                    HousingStatusBadge(statusText, statusTone)
                }
            }
            TratyIconButton(
                icon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = "Следующий месяц",
                onClick = { onMonthChange(month.plusMonths(1)) },
                containerColor = TratyTheme.colors.surfaceContainer,
                modifier = Modifier.size(TratyTheme.spacing.huge),
            )
        }
    }
    if (picking) {
        SubmissionMonthPicker(
            initial = month,
            onPick = { onMonthChange(it); picking = false },
            onDismiss = { picking = false },
            title = pickerTitle,
        )
    }
}

@Composable
internal fun HousingPage(
    title: String,
    message: String?,
    onBack: (() -> Unit)? = null,
    subtitle: String? = null,
    onAdd: (() -> Unit)? = null,
    addDescription: String = "Добавить",
    actions: @Composable RowScope.() -> Unit = {},
    snackbarHost: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    content: LazyListScope.() -> Unit,
) {
    // Экраны уже находятся внутри TratyRoot, который обрабатывает системные отступы.
    Scaffold(
        containerColor = TratyTheme.colors.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = snackbarHost,
        topBar = {
            TratyHeaderCard(
                title = title,
                subtitle = subtitle,
                icon = Icons.Filled.Apartment,
                onBack = onBack,
                actions = actions,
            )
        },
        bottomBar = bottomBar,
        floatingActionButton = {
            if (onAdd != null) TratyFloatingActionButton(
                onClick = onAdd,
                containerColor = TratyTheme.colors.primary,
                contentColor = TratyTheme.colors.onPrimary,
            ) {
                Icon(Icons.Filled.Add, contentDescription = addDescription)
            }
        },
    ) { pad ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(pad).consumeWindowInsets(pad),
            contentPadding = PaddingValues(
                start = TratyTheme.spacing.lg,
                end = TratyTheme.spacing.lg,
                top = TratyTheme.spacing.sm,
                bottom = if (onAdd != null) 88.dp else TratyTheme.spacing.xxl,
            ),
            verticalArrangement = Arrangement.spacedBy(TratyTheme.spacing.sm),
        ) {
            if (message != null) item {
                TratyTonalCard(backgroundColor = TratyTheme.colors.expenseContainer) {
                    Text(
                        message,
                        modifier = Modifier.padding(TratyTheme.spacing.md),
                        style = TratyTheme.typography.bodyMedium,
                        color = TratyTheme.colors.expense,
                    )
                }
            }
            content()
        }
    }
}

@Composable
internal fun HousingSectionTitle(title: String) {
    Text(
        title,
        modifier = Modifier.padding(top = TratyTheme.spacing.sm),
        style = TratyTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = TratyTheme.colors.onSurfaceVariant,
    )
}

@Composable
internal fun HousingCard(
    title: String,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    TratyCard(modifier = Modifier.fillMaxWidth(), onClick = onClick) {
        Column(
            Modifier.padding(TratyTheme.spacing.md),
            verticalArrangement = Arrangement.spacedBy(TratyTheme.spacing.sm),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(TratyTheme.spacing.xs)) {
                    Text(
                        title,
                        style = TratyTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = TratyTheme.colors.onSurface,
                    )
                    if (!subtitle.isNullOrBlank()) Text(
                        subtitle,
                        style = TratyTheme.typography.bodySmall,
                        color = TratyTheme.colors.onSurfaceVariant,
                    )
                }
                if (onClick != null) Icon(
                    Icons.Filled.ChevronRight,
                    contentDescription = null,
                    tint = TratyTheme.colors.onSurfaceVariant,
                )
            }
            content()
        }
    }
}

@Composable
internal fun HousingField(
    value: String,
    label: String,
    trailingIcon: (@Composable () -> Unit)? = null,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        trailingIcon = trailingIcon,
        modifier = Modifier.fillMaxWidth(),
        shape = TratyTheme.shapes.medium,
        singleLine = true,
    )
}

@Composable
internal fun HousingDialog(title: String, error: String?, busy: Boolean, onDismiss: () -> Unit, onSave: () -> Unit, saveEnabled: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() }, title = { Text(title) },
        containerColor = TratyTheme.colors.surface,
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(TratyTheme.spacing.sm)) {
            content()
            if (error != null) Text(error, color = TratyTheme.colors.expense)
        } },
        confirmButton = { TratyTextButton(onClick = onSave, enabled = !busy && saveEnabled) { Text("Сохранить") } },
        dismissButton = { TratyTextButton(onClick = onDismiss, enabled = !busy) { Text("Отмена") } },
    )
}
