package ru.my.traty.ui.home

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import ru.my.traty.data.ExpenseWithCategory
import ru.my.traty.ui.designsystem.components.AmountSize
import ru.my.traty.ui.designsystem.components.TratyAmountText
import ru.my.traty.ui.designsystem.theme.TratyTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ExpenseListSheet(
    title: String,
    rows: List<ExpenseWithCategory>,
    onOpenExpense: (ExpenseWithCategory) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false),
        containerColor = TratyTheme.colors.surface,
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = TratyTheme.spacing.lg)) {
            Text(title, style = TratyTheme.typography.titleMedium)
            TratyAmountText(amountKopecks = rows.sumOf { it.expense.amountKopecks }, size = AmountSize.LARGE)
            Text("Записей: ${rows.size}", style = TratyTheme.typography.bodySmall, color = TratyTheme.colors.onSurfaceVariant)
        }
        LazyColumn(Modifier.fillMaxWidth()) {
            items(rows, key = { it.expense.id }) { row -> ExpenseRow(row, onClick = { onOpenExpense(row) }) }
            item { Spacer(Modifier.height(TratyTheme.spacing.lg)) }
        }
    }
}
