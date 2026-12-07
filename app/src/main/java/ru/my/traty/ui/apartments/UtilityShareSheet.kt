package ru.my.traty.ui.apartments

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import ru.my.traty.data.apartments.TenantShareConfig
import ru.my.traty.data.apartments.TenantShareItem
import ru.my.traty.data.apartments.UtilityBillDetails
import ru.my.traty.data.apartments.UtilityMeterReading
import ru.my.traty.data.apartments.buildTenantShareItems
import ru.my.traty.ui.designsystem.components.*
import ru.my.traty.ui.designsystem.theme.TratyTheme
import ru.my.traty.ui.formatMonth
import ru.my.traty.ui.formatRub
import ru.my.traty.ui.stats.ModeChip
import java.time.YearMonth

private val sharePresets = listOf(100, 70, 50, 30)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun UtilityShareSheet(
    apartmentName: String,
    month: YearMonth,
    meters: List<UtilityMeterReading>,
    bills: List<UtilityBillDetails>,
    initialConfig: TenantShareConfig,
    onConfigChange: (TenantShareConfig) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var config by remember(apartmentName) { mutableStateOf(initialConfig) }
    var expandedItemKey by rememberSaveable { mutableStateOf<String?>(null) }

    val updateConfig: (TenantShareConfig) -> Unit = { updated ->
        config = updated
        onConfigChange(updated)
    }

    val items = remember(bills, config) { buildTenantShareItems(bills, config) }
    val selectedTotal = remember(items) { items.filter { it.included }.sumOf { it.tenantAmountKopecks } }
    val reportText = remember(month, meters, items, config.includeMeters) {
        utilityShareText(month, meters, items, config.includeMeters)
    }
    val canShare = (config.includeMeters && meters.isNotEmpty()) || items.any { it.included }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = TratyTheme.colors.surface,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = TratyTheme.spacing.lg)
                .padding(bottom = TratyTheme.spacing.lg),
            verticalArrangement = Arrangement.spacedBy(TratyTheme.spacing.md),
        ) {
            ShareSheetHeader(apartmentName, month)
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(TratyTheme.spacing.sm),
            ) {
                if (meters.isNotEmpty()) {
                    ShareMetersToggleRow(
                        checked = config.includeMeters,
                        meterCount = meters.size,
                        onCheckedChange = { updateConfig(config.copy(includeMeters = it)) },
                    )
                }
                ShareItemsSection(
                    items = items,
                    expandedItemKey = expandedItemKey,
                    onToggleExpand = { key -> expandedItemKey = if (expandedItemKey == key) null else key },
                    onToggleInclude = { item, included ->
                        updateConfig(config.withServiceRule(item.title, included, item.percent))
                    },
                    onPercentChange = { item, percent ->
                        updateConfig(config.withServiceRule(item.title, included = true, percent = percent))
                    },
                    onSelectAll = { included ->
                        var next = config
                        items.forEach { next = next.withServiceRule(it.title, included, it.percent) }
                        updateConfig(next)
                    },
                )
                SharePreviewCard(
                    totalKopecks = selectedTotal,
                    selectedCount = items.count { it.included },
                    reportText = reportText,
                    onCopy = { copyText(context, reportText) },
                )
            }
            ShareSheetActions(
                canShare = canShare,
                onDismiss = onDismiss,
                onShare = { shareText(context, reportText) },
            )
        }
    }
}

@Composable
private fun ShareSheetHeader(apartmentName: String, month: YearMonth) {
    Column(verticalArrangement = Arrangement.spacedBy(TratyTheme.spacing.xxs)) {
        Text("Отчёт арендатору", style = TratyTheme.typography.headlineMedium)
        Text(
            "$apartmentName · ${formatMonth(month)}",
            style = TratyTheme.typography.bodySmall,
            color = TratyTheme.colors.onSurfaceVariant,
        )
    }
}

@Composable
private fun ShareMetersToggleRow(
    checked: Boolean,
    meterCount: Int,
    onCheckedChange: (Boolean) -> Unit,
) {
    TratyTonalCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = { onCheckedChange(!checked) },
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = TratyTheme.spacing.md, vertical = TratyTheme.spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = checked, onCheckedChange = null)
            Spacer(Modifier.width(TratyTheme.spacing.sm))
            Column(Modifier.weight(1f)) {
                Text("Показания счётчиков", style = TratyTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
                Text(
                    "Передано или замерено в этом месяце: $meterCount",
                    style = TratyTheme.typography.bodySmall,
                    color = TratyTheme.colors.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ShareItemsSection(
    items: List<TenantShareItem>,
    expandedItemKey: String?,
    onToggleExpand: (String) -> Unit,
    onToggleInclude: (TenantShareItem, Boolean) -> Unit,
    onPercentChange: (TenantShareItem, Int) -> Unit,
    onSelectAll: (Boolean) -> Unit,
) {
    if (items.isEmpty()) {
        HousingHint("За этот месяц начислений нет — можно отправить только показания счётчиков.")
        return
    }
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        HousingSectionTitle("Начисления")
        if (items.size > 1) {
            val allSelected = items.all { it.included }
            TratyTextButton(onClick = { onSelectAll(!allSelected) }) {
                Text(if (allSelected) "Снять все" else "Выбрать все")
            }
        }
    }
    items.forEach { item ->
        ShareItemCard(
            item = item,
            expanded = expandedItemKey == item.key,
            onToggleInclude = { onToggleInclude(item, !item.included) },
            onToggleExpand = { onToggleExpand(item.key) },
            onPercentChange = { onPercentChange(item, it) },
        )
    }
}

@Composable
private fun ShareItemCard(
    item: TenantShareItem,
    expanded: Boolean,
    onToggleInclude: () -> Unit,
    onToggleExpand: () -> Unit,
    onPercentChange: (Int) -> Unit,
) {
    TratyCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(TratyTheme.spacing.md), verticalArrangement = Arrangement.spacedBy(TratyTheme.spacing.sm)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    Modifier
                        .weight(1f)
                        .clip(TratyTheme.shapes.small)
                        .clickable(role = Role.Checkbox, onClick = onToggleInclude)
                        .padding(vertical = TratyTheme.spacing.xxs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = item.included, onCheckedChange = null)
                    Spacer(Modifier.width(TratyTheme.spacing.sm))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = item.title,
                            style = TratyTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = if (item.included) TratyTheme.colors.onSurface else TratyTheme.colors.onSurfaceVariant,
                        )
                        val amountText = when {
                            !item.included -> "Не включено · ${formatRub(item.fullAmountKopecks)}"
                            item.percent < 100 -> "${formatRub(item.tenantAmountKopecks)} из ${formatRub(item.fullAmountKopecks)}"
                            else -> formatRub(item.fullAmountKopecks)
                        }
                        Text(
                            text = amountText,
                            style = TratyTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                            color = if (item.included) TratyTheme.colors.primary else TratyTheme.colors.onSurfaceVariant,
                        )
                    }
                }
                if (item.included) {
                    Spacer(Modifier.width(TratyTheme.spacing.xs))
                    SharePercentBadge(percent = item.percent, selected = expanded, onClick = onToggleExpand)
                }
            }
            if (item.included && expanded) {
                SharePercentEditor(percent = item.percent, onPercentChange = onPercentChange)
            }
        }
    }
}

@Composable
private fun SharePercentBadge(percent: Int, selected: Boolean, onClick: () -> Unit) {
    val custom = percent < 100
    Surface(
        onClick = onClick,
        shape = TratyTheme.shapes.small,
        color = when {
            selected || custom -> TratyTheme.colors.primaryContainer
            else -> TratyTheme.colors.surfaceContainer
        },
    ) {
        Text(
            text = "$percent%",
            style = TratyTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.SemiBold,
            color = if (selected || custom) TratyTheme.colors.primary else TratyTheme.colors.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = TratyTheme.spacing.sm, vertical = TratyTheme.spacing.xs),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SharePercentEditor(percent: Int, onPercentChange: (Int) -> Unit) {
    var customText by remember(percent) { mutableStateOf(percent.toString()) }
    Column(verticalArrangement = Arrangement.spacedBy(TratyTheme.spacing.xs)) {
        HorizontalDivider(color = TratyTheme.colors.borderSubtle)
        Text(
            "Доля оплаты арендатора",
            style = TratyTheme.typography.labelMedium,
            color = TratyTheme.colors.onSurfaceVariant,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(TratyTheme.spacing.xs),
            verticalArrangement = Arrangement.spacedBy(TratyTheme.spacing.xs),
        ) {
            sharePresets.forEach { preset ->
                ModeChip(
                    title = "$preset%",
                    selected = percent == preset,
                    onClick = {
                        customText = preset.toString()
                        onPercentChange(preset)
                    },
                )
            }
        }
        OutlinedTextField(
            value = customText,
            onValueChange = { raw ->
                val digits = raw.filter { it.isDigit() }.take(3)
                customText = digits
                val parsed = digits.toIntOrNull()
                if (parsed != null && parsed in 1..100) {
                    onPercentChange(parsed)
                }
            },
            label = { Text("Свой процент (1–100)") },
            suffix = { Text("%") },
            singleLine = true,
            shape = TratyTheme.shapes.small,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun SharePreviewCard(
    totalKopecks: Long,
    selectedCount: Int,
    reportText: String,
    onCopy: () -> Unit,
) {
    TratyTonalCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(TratyTheme.spacing.md), verticalArrangement = Arrangement.spacedBy(TratyTheme.spacing.sm)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        if (selectedCount > 0) "Итого для арендатора" else "Предпросмотр отчёта",
                        style = TratyTheme.typography.labelMedium,
                        color = TratyTheme.colors.onSurfaceVariant,
                    )
                    if (selectedCount > 0) {
                        Text(
                            formatRub(totalKopecks),
                            style = TratyTheme.typography.largeAmount.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.SemiBold,
                            color = TratyTheme.colors.primary,
                        )
                    }
                }
                TratyIconButton(
                    icon = Icons.Filled.ContentCopy,
                    contentDescription = "Скопировать текст отчёта",
                    onClick = onCopy,
                    tint = TratyTheme.colors.primary,
                    containerColor = TratyTheme.colors.surface,
                )
            }
            HorizontalDivider(color = TratyTheme.colors.borderSubtle)
            Text(
                text = reportText,
                style = TratyTheme.typography.bodySmall,
                color = TratyTheme.colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ShareSheetActions(canShare: Boolean, onDismiss: () -> Unit, onShare: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(TratyTheme.spacing.sm)) {
        TratyTextButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("Закрыть") }
        TratyButton(onClick = onShare, enabled = canShare, modifier = Modifier.weight(1f)) {
            Icon(Icons.Filled.Share, null)
            Spacer(Modifier.width(TratyTheme.spacing.xs))
            Text("Поделиться")
        }
    }
}

private fun shareText(context: Context, text: String) {
    val intent = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    try {
        context.startActivity(Intent.createChooser(intent, null))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "Нет приложения для отправки", Toast.LENGTH_SHORT).show()
    }
}

private fun copyText(context: Context, text: String) {
    val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText("Отчёт арендатору", text))
    Toast.makeText(context, "Текст скопирован", Toast.LENGTH_SHORT).show()
}
