package ru.my.traty.ui.apartments

import android.app.Application
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import ru.my.traty.R
import ru.my.traty.TratyApp
import ru.my.traty.data.apartments.UtilityCycle
import ru.my.traty.data.apartments.selectApartmentUtilitySummary
import ru.my.traty.data.apartments.utilityMeterSummary
import ru.my.traty.ui.designsystem.components.TratyCard
import ru.my.traty.ui.designsystem.components.TratyIllustrationBadge
import ru.my.traty.ui.designsystem.theme.TratyTheme
import ru.my.traty.ui.formatMonth
import ru.my.traty.ui.formatRub
import java.time.LocalDate
import java.time.YearMonth

internal data class ApartmentsHomeSummary(
    val activeCount: Int = 0,
    val singleName: String? = null,
    val missingMeters: Int = 0,
    val totalMeters: Int = 0,
    val metersEarlyWindow: Boolean = false,
    val unpaidKopecks: Long = 0L,
    val unpaidMonth: YearMonth? = null,
    val pendingServices: Int = 0,
    val pendingMonth: YearMonth? = null,
)

internal class ApartmentsHomeViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as TratyApp).container

    val summary = combine(
        container.apartments.observe(),
        container.utilityBills.observeAll(),
        container.utilityBills.observeAllTemplates(),
    ) { snapshot, allBills, allTemplates ->
        val active = snapshot.apartments.filterNot { it.archived }
        if (active.isEmpty()) return@combine ApartmentsHomeSummary()
        val today = LocalDate.now()
        val currentMonth = YearMonth.from(today)
        val month = currentMonth.utilityKey()
        val activeIds = active.map { it.id }.toSet()
        val meters = utilityMeterSummary(snapshot, month = month).filter { it.meter.apartmentId in activeIds }
        val billsByApt = allBills.groupBy { it.bill.apartmentId }
        val templatesByApt = allTemplates.groupBy { it.apartmentId }
        var unpaid = 0L
        var pending = 0
        val unpaidMonths = mutableSetOf<YearMonth>()
        val pendingMonths = mutableSetOf<YearMonth>()
        active.forEach { apt ->
            val selected = selectApartmentUtilitySummary(
                billsByApt[apt.id].orEmpty(),
                templatesByApt[apt.id].orEmpty(),
                today,
            )
            val aptUnpaid = (selected.summary.totalAccruedKopecks - selected.summary.totalPaidKopecks).coerceAtLeast(0L)
            if (aptUnpaid > 0L) {
                unpaid += aptUnpaid
                unpaidMonths += selected.month
            }
            if (selected.summary.pendingTemplateCount > 0) {
                pending += selected.summary.pendingTemplateCount
                pendingMonths += selected.month
            }
        }
        ApartmentsHomeSummary(
            activeCount = active.size,
            singleName = active.singleOrNull()?.name,
            missingMeters = meters.count { it.missingCodes.isNotEmpty() },
            totalMeters = meters.size,
            metersEarlyWindow = today.dayOfMonth < UtilityCycle.METER_REMINDER_START_DAY,
            unpaidKopecks = unpaid,
            unpaidMonth = unpaidMonths.singleOrNull()?.takeIf { it != currentMonth },
            pendingServices = pending,
            pendingMonth = pendingMonths.singleOrNull()?.takeIf { it != currentMonth },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ApartmentsHomeSummary())
}

@Composable
internal fun ApartmentsHomeCard(
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    vm: ApartmentsHomeViewModel = viewModel(),
) {
    val ui by vm.summary.collectAsStateWithLifecycle()
    if (ui.activeCount == 0) return

    val title = ui.singleName?.let { "Квартира · $it" } ?: "Квартиры · ${ui.activeCount}"
    val parts = buildList {
        if (ui.totalMeters > 0) {
            add(
                when {
                    ui.missingMeters == 0 -> "Показания переданы"
                    ui.metersEarlyWindow -> "Показания с ${UtilityCycle.METER_REMINDER_START_DAY} числа"
                    else -> "Передать показания: ${ui.missingMeters}"
                },
            )
        }
        if (ui.unpaidKopecks > 0L) {
            val suffix = ui.unpaidMonth?.let { " за ${formatMonth(it)}" }.orEmpty()
            add("К оплате$suffix: ${formatRub(ui.unpaidKopecks)}")
        } else if (ui.pendingServices > 0) {
            val suffix = ui.pendingMonth?.let { " за ${formatMonth(it)}" }.orEmpty()
            add("Ждут начислений$suffix: ${ui.pendingServices}")
        }
    }
    val hasAttention = (!ui.metersEarlyWindow && ui.missingMeters > 0) || ui.unpaidKopecks > 0L

    TratyCard(modifier.fillMaxWidth(), onClick = onOpen) {
        Row(
            Modifier.padding(TratyTheme.spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TratyIllustrationBadge(R.drawable.ic_category_home, size = 36.dp)
            Spacer(Modifier.width(TratyTheme.spacing.sm))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(TratyTheme.spacing.xxs)) {
                Text(title, style = TratyTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    parts.joinToString(" · ").ifBlank { "Счётчики, показания и платежи" },
                    style = TratyTheme.typography.bodySmall,
                    color = if (hasAttention) TratyTheme.colors.expense else TratyTheme.colors.onSurfaceVariant,
                )
            }
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = "Открыть квартиры",
                tint = TratyTheme.colors.onSurfaceVariant,
                modifier = Modifier.size(TratyTheme.spacing.xl),
            )
        }
    }
}
