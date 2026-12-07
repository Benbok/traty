package ru.my.traty.ui.stats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.my.traty.data.ExpenseWithCategory
import ru.my.traty.data.insights.StatsObservationReport
import ru.my.traty.data.insights.StatsObservations
import ru.my.traty.ui.designsystem.components.TratyCard
import ru.my.traty.ui.designsystem.components.TratyTextButton
import ru.my.traty.ui.designsystem.theme.TratyTheme
import ru.my.traty.ui.formatDate
import ru.my.traty.ui.formatDateNumeric
import ru.my.traty.ui.formatDateSpan
import ru.my.traty.ui.formatRub
import ru.my.traty.ui.formatShortDate
import ru.my.traty.ui.home.ExpenseListSheet
import java.time.LocalDate
import java.time.ZoneId

@Composable
internal fun rememberStatsObservations(
    current: List<ExpenseWithCategory>,
    previous: List<ExpenseWithCategory>,
    window: ClosedRange<LocalDate>,
    previousWindow: ClosedRange<LocalDate>,
): State<StatsObservationReport> {
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    return key(window, previousWindow, today, zone) {
        produceState(StatsObservationReport(), current, previous) {
            value = withContext(Dispatchers.Default) {
                StatsObservations.build(current, previous, window, previousWindow, today, zone)
            }
        }
    }
}

@Composable
internal fun StatsObservationCard(
    report: StatsObservationReport,
    onOpenExpense: (ExpenseWithCategory) -> Unit,
    onAskAssistant: ((String) -> Unit)?,
) {
    val day = report.concentratedDay
    val growth = report.categoryGrowth
    val selectedDay = report.selectedDay
    var detail by remember(report) { mutableStateOf<ObservationDetail?>(null) }

    TratyCard(
        modifier = Modifier.fillMaxWidth().padding(horizontal = TratyTheme.spacing.lg, vertical = TratyTheme.spacing.xs),
        backgroundColor = TratyTheme.colors.surfaceContainer,
    ) {
        Column(
            modifier = Modifier.padding(TratyTheme.spacing.lg),
            verticalArrangement = Arrangement.spacedBy(TratyTheme.spacing.sm),
        ) {
            Text("Что стоит посмотреть", style = TratyTheme.typography.titleMedium)
            if (selectedDay != null) {
                val largest = selectedDay.largest
                ObservationEntry(
                    title = if (selectedDay.rows.size == 1) "Единственная трата дня" else "Самая крупная трата дня",
                    text = "${largest.categoryName} · ${formatRub(largest.expense.amountKopecks)}",
                    action = if (selectedDay.rows.size == 1) "Показать запись" else "Показать записи",
                    onOpen = { detail = ObservationDetail(formatDate(selectedDay.date), selectedDay.rows) },
                    onAsk = onAskAssistant?.let { ask -> { ask(dayQuestion(selectedDay.date)) } },
                )
            }
            if (day != null) {
                val date = formatDate(day.date)
                ObservationEntry(
                    title = "На один день пришлось ${day.percent}% трат",
                    text = "$date записано ${formatRub(day.amount)} из ${formatRub(day.total)} за выбранный отрезок.",
                    action = "Записи за ${formatShortDate(day.date)}",
                    onOpen = { detail = ObservationDetail(date, day.rows) },
                    onAsk = onAskAssistant?.let { ask -> { ask(dayQuestion(day.date)) } },
                )
            }
            if (growth != null) {
                if (day != null) HorizontalDivider(color = TratyTheme.colors.borderSubtle)
                val current = growth.currentWindow
                val previous = growth.previousWindow
                val periods = "${formatDateSpan(current.start, current.endInclusive)} и ${formatDateSpan(previous.start, previous.endInclusive)}"
                val withoutLargest = growth.currentAmountWithoutLargest
                val explanation = if (withoutLargest != null) {
                    val largest = growth.currentAmount - withoutLargest
                    "Без самой крупной записи на ${formatRub(largest)} вышло бы ${formatRub(withoutLargest)} " +
                        "при ${formatRub(growth.previousAmount)} за прошлый отрезок."
                } else {
                    "Записей: ${growth.currentRows.size} и ${growth.previousCount}. В среднем на запись: " +
                        "${formatRub(growth.currentAverage)} и ${formatRub(growth.previousAverage)}."
                }
                ObservationEntry(
                    title = "«${growth.name}»: расходы выросли на ${formatRub(growth.difference)}",
                    text = "$periods. $explanation",
                    action = "Траты категории",
                    onOpen = { detail = ObservationDetail(growth.name, growth.currentRows) },
                    onAsk = onAskAssistant?.let { ask ->
                        {
                            ask(
                                "Сравни траты в категории «${growth.name}» " +
                                    "с ${formatDateNumeric(current.start)} по ${formatDateNumeric(current.endInclusive)} " +
                                    "и с ${formatDateNumeric(previous.start)} по ${formatDateNumeric(previous.endInclusive)}. " +
                                    "Какие записи сильнее всего повлияли на разницу?",
                            )
                        }
                    },
                )
            }
        }
    }

    detail?.let { selected ->
        ExpenseListSheet(
            title = selected.title,
            rows = selected.rows.sortedByDescending { it.expense.timestamp },
            onOpenExpense = {
                detail = null
                onOpenExpense(it)
            },
            onDismiss = { detail = null },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ObservationEntry(
    title: String,
    text: String,
    action: String,
    onOpen: () -> Unit,
    onAsk: (() -> Unit)?,
) {
    Column(verticalArrangement = Arrangement.spacedBy(TratyTheme.spacing.xs)) {
        Text(title, style = TratyTheme.typography.titleSmall)
        Text(text, style = TratyTheme.typography.bodySmall, color = TratyTheme.colors.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(TratyTheme.spacing.xs)) {
            TratyTextButton(onClick = onOpen) { Text(action) }
            if (onAsk != null) TratyTextButton(onClick = onAsk) { Text("Разобрать с ИИ") }
        }
    }
}

private fun dayQuestion(date: LocalDate): String =
    "Покажи самые крупные траты за ${formatDateNumeric(date)}. Из чего сложились расходы за этот день?"

private data class ObservationDetail(val title: String, val rows: List<ExpenseWithCategory>)
