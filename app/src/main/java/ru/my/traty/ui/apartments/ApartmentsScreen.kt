package ru.my.traty.ui.apartments

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apartment
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ru.my.traty.data.apartments.*
import ru.my.traty.ui.designsystem.components.TratyEmptyState
import ru.my.traty.ui.designsystem.components.TratyIconButton
import ru.my.traty.ui.designsystem.components.TratyTextButton
import ru.my.traty.ui.designsystem.theme.TratyTheme
import ru.my.traty.ui.stats.ModeChip
import java.time.YearMonth

@Composable
fun ApartmentsRoute(onBack: () -> Unit) {
    var apartment by rememberSaveable { mutableStateOf<Long?>(null) }
    var meter by rememberSaveable { mutableStateOf<Long?>(null) }
    var resource by rememberSaveable { mutableStateOf<String?>(null) }
    var monthApartmentId by rememberSaveable { mutableStateOf<Long?>(null) }
    var selectedMonth by rememberSaveable { mutableStateOf(YearMonth.now().toString()) }
    val month = YearMonth.parse(selectedMonth)
    val changeMonth: (Long, YearMonth) -> Unit = { aptId, newMonth ->
        monthApartmentId = aptId
        selectedMonth = newMonth.toString()
    }
    val apartmentId = apartment
    val meterId = meter
    val resourceName = resource
    when {
        meterId != null -> MeterDetailScreen(meterId, { meter = null })
        apartmentId != null && resourceName != null -> ResourceDetailScreen(apartmentId, ResourceType.valueOf(resourceName), { resource = null }, onOpenMeter = { meter = it })
        apartmentId != null -> ApartmentDetailScreen(
            apartmentId = apartmentId,
            onBack = {
                apartment = null
                monthApartmentId = null
            },
            onOpenMeter = { meter = it },
            onOpenResource = { resource = it.name },
            month = month,
            monthAutoResolved = monthApartmentId == apartmentId,
            onMonthChange = { changeMonth(apartmentId, it) },
        )
        else -> ApartmentsScreen({ apartment = it }, onBack)
    }
}

@Composable
fun ApartmentsScreen(
    onOpenApartment: (Long) -> Unit,
    onBack: () -> Unit,
    vm: ApartmentsViewModel = viewModel(),
) {
    BackHandler(onBack = onBack)
    val snapshot by vm.snapshot.collectAsStateWithLifecycle()
    val utilityByApartment by vm.utilityByApartment.collectAsStateWithLifecycle()
    var archived by rememberSaveable { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Apartment?>(null) }
    val active = snapshot.apartments.filterNot { it.archived }
    val archivedApartments = snapshot.apartments.filter { it.archived }
    val visible = if (archived) archivedApartments else active
    val currentMonthKey = remember { YearMonth.now().utilityKey() }
    val submissionsByApartment = remember(snapshot, currentMonthKey) {
        utilityMeterSummary(snapshot, month = currentMonthKey).groupBy { it.meter.apartmentId }
    }
    editing?.let {
        ApartmentEditorScreen(it, vm) { editing = null }
        return
    }
    HousingPage(
        title = "Квартиры",
        message = vm.message,
        subtitle = "Счётчики, показания и платежи",
        onBack = onBack,
        actions = {
            TratyIconButton(
                icon = Icons.Filled.Add,
                contentDescription = "Добавить квартиру",
                onClick = { editing = Apartment(name = "") },
                tint = TratyTheme.colors.primary,
                containerColor = TratyTheme.colors.primaryContainer,
            )
        },
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(TratyTheme.spacing.xs)) {
                ModeChip("Активные (${active.size})", selected = !archived) { archived = false }
                ModeChip("Архив (${archivedApartments.size})", selected = archived) { archived = true }
            }
        }
        if (visible.isEmpty()) item {
            TratyEmptyState(
                icon = Icons.Filled.Apartment,
                title = if (archived) "Архив пуст" else "Добавьте первую квартиру",
                description = if (archived) "Здесь появятся квартиры, перенесённые в архив"
                else "Храните показания счётчиков, начисления ЖКУ и следите за потреблением",
                action = if (archived) null else {
                    { TratyTextButton(onClick = { editing = Apartment(name = "") }) { Text("Добавить квартиру") } }
                },
            )
        }
        items(visible, key = { it.id }) { a ->
            val meters = snapshot.meters.filter { it.apartmentId == a.id && !it.archived }
            ApartmentSummaryCard(
                value = a,
                meterCount = meters.size,
                resources = ResourceType.entries.filter { r -> meters.any { it.resource == r.name } },
                submissions = submissionsByApartment[a.id].orEmpty(),
                utility = utilityByApartment[a.id],
                onOpen = { onOpenApartment(a.id) },
            ) { ApartmentActions(a, vm) { editing = a } }
        }
    }
}
