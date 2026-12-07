package ru.my.traty.ui.apartments

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ru.my.traty.data.ExpenseWithCategory
import ru.my.traty.data.apartments.*
import ru.my.traty.ui.designsystem.components.*
import ru.my.traty.ui.designsystem.theme.TratyTheme
import java.time.YearMonth

private enum class ApartmentDetailTab(val title: String) {
    METERS("Счётчики"),
    PAYMENTS("Платежи"),
    CONSUMPTION("Потребление"),
}

@Composable
fun ApartmentDetailScreen(
    apartmentId: Long,
    onBack: () -> Unit,
    onOpenMeter: (Long) -> Unit,
    onOpenResource: (ResourceType) -> Unit,
    month: YearMonth,
    monthAutoResolved: Boolean,
    onMonthChange: (YearMonth) -> Unit,
    vm: ApartmentDetailViewModel = viewModel(key = "apartment-$apartmentId"),
    billsVm: UtilityBillsViewModel = viewModel(key = "utility-$apartmentId"),
) {
    BackHandler(onBack = onBack)
    val s by vm.snapshot.collectAsStateWithLifecycle()
    val apartment = s.apartments.firstOrNull { it.id == apartmentId }
    val allBills by remember(apartmentId, billsVm) { billsVm.observe(apartmentId) }
        .collectAsStateWithLifecycle(initialValue = null)
    val templates by remember(apartmentId, billsVm) { billsVm.observeTemplates(apartmentId) }
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val tenantShareConfig by remember(apartmentId, billsVm) { billsVm.observeTenantShare(apartmentId) }
        .collectAsStateWithLifecycle(initialValue = TenantShareConfig())

    LaunchedEffect(apartmentId, monthAutoResolved, allBills != null, s.apartments.isNotEmpty()) {
        val loadedBills = allBills ?: return@LaunchedEffect
        if (!monthAutoResolved && s.apartments.any { it.id == apartmentId }) {
            onMonthChange(defaultApartmentDetailMonth(s, apartmentId, loadedBills, templates))
        }
    }

    val meters = s.meters.filter { it.apartmentId == apartmentId }
    val submissions = remember(s, apartmentId, month) { utilityMeterSummary(s, apartmentId, month.utilityKey()) }
    val submissionsByMeter = remember(submissions) { submissions.associateBy { it.meter.id } }
    val utilitySummary = remember(allBills, templates, month) {
        allBills?.let { buildUtilityMonthlySummary(it, templates, month.utilityKey()) }
    }

    var selectedTab by rememberSaveable(apartmentId) { mutableStateOf(ApartmentDetailTab.METERS) }
    var expandedMeterGroups by rememberSaveable(apartmentId) { mutableStateOf(emptyList<String>()) }
    var editingMeter by remember { mutableStateOf<Meter?>(null) }
    var editApartment by rememberSaveable(apartmentId) { mutableStateOf(false) }
    var serviceDraft by remember { mutableStateOf<UtilityServiceDraft?>(null) }
    var legacyDraft by remember { mutableStateOf<UtilityBillDraft?>(null) }
    var trendBillTitle by rememberSaveable(apartmentId) { mutableStateOf<String?>(null) }
    var trendChargeName by rememberSaveable(apartmentId) { mutableStateOf<String?>(null) }
    var payment by remember { mutableStateOf<Pair<UtilityBillDetails, List<ExpenseWithCategory>>?>(null) }
    var confirmation by remember { mutableStateOf<Pair<UtilityBillDetails, Boolean>?>(null) }
    var deletingTemplate by remember { mutableStateOf<UtilityTemplate?>(null) }
    var sharePreview by remember { mutableStateOf(false) }

    val snackbar = remember { SnackbarHostState() }
    UtilitySavedSnackbar(snackbar, billsVm, allBills, templates) { serviceDraft = it }

    editingMeter?.let { value ->
        MeterEditorScreen(value, s.registers.filter { it.meterId == value.id }.map { it.code }, vm) { editingMeter = null }
        return
    }
    if (editApartment && apartment != null) {
        ApartmentEditorScreen(apartment, viewModel<ApartmentsViewModel>(key = "edit-apartment-$apartmentId")) { editApartment = false }
        return
    }

    val historyTitle = trendBillTitle
    val historyCharge = trendChargeName
    if (historyTitle != null && historyCharge != null) {
        UtilityTrendScreen(apartmentId, UtilityTrendTarget(historyTitle, historyCharge), onBack = {
            trendBillTitle = null
            trendChargeName = null
        })
        return
    }

    val addMeter = { editingMeter = Meter(apartmentId = apartmentId, name = "", resource = "COLD_WATER") }
    val addService = { serviceDraft = UtilityServiceDraft(apartmentId = apartmentId, month = month.utilityKey()) }
    val readyBills = allBills != null && !billsVm.busy && !billsVm.voiceBusy
    val (monthStatus, monthTone) = apartmentDetailMonthStatus(selectedTab, month, submissions, utilitySummary)

    HousingPage(
        title = apartment?.name ?: "Квартира",
        message = vm.message ?: billsVm.message,
        onBack = onBack,
        subtitle = apartment?.address?.takeIf { it.isNotBlank() } ?: "Счётчики, платежи и расход",
        actions = {
            if (selectedTab != ApartmentDetailTab.CONSUMPTION) {
                TratyIconButton(
                    icon = Icons.Filled.Add,
                    contentDescription = if (selectedTab == ApartmentDetailTab.PAYMENTS) "Добавить начисление" else "Добавить счётчик",
                    onClick = if (selectedTab == ApartmentDetailTab.PAYMENTS) addService else addMeter,
                    enabled = apartment != null && (selectedTab != ApartmentDetailTab.PAYMENTS || readyBills),
                    tint = TratyTheme.colors.primary,
                    containerColor = TratyTheme.colors.primaryContainer,
                )
            }
            if (apartment != null) ApartmentActions(apartment, vm) { editApartment = true }
        },
        snackbarHost = { SnackbarHost(hostState = snackbar, snackbar = { TratySnackbar(it) }) },
        bottomBar = {
            if (selectedTab == ApartmentDetailTab.PAYMENTS && apartment != null) {
                UtilityCaptureBar(
                    busy = billsVm.voiceBusy || billsVm.busy,
                    error = billsVm.voiceError,
                    onVoiceText = { billsVm.processVoice(apartmentId, month.utilityKey(), it, templates) },
                    onError = { billsVm.voiceError = it },
                    onShare = { sharePreview = true },
                )
            }
        },
    ) {
        item(key = "detail-tabs") {
            ApartmentDetailTabBar(selected = selectedTab, onSelect = { selectedTab = it })
        }
        item(key = "shared-month-bar") {
            HousingMonthBar(month, onMonthChange, statusText = monthStatus, statusTone = monthTone, pickerTitle = "Выберите месяц")
        }
        when (selectedTab) {
            ApartmentDetailTab.METERS -> apartmentMetersTab(
                meters = meters,
                snapshot = s,
                submissionsByMeter = submissionsByMeter,
                month = month,
                vm = vm,
                hasApartment = apartment != null,
                expandedGroups = expandedMeterGroups.toSet(),
                onToggleGroup = { key ->
                    expandedMeterGroups = if (key in expandedMeterGroups) {
                        expandedMeterGroups - key
                    } else {
                        expandedMeterGroups + key
                    }
                },
                addMeter = addMeter,
                onOpenMeter = onOpenMeter,
                onEditMeter = { editingMeter = it },
            )
            ApartmentDetailTab.PAYMENTS -> utilityPaymentsTab(
                apartmentId = apartmentId,
                monthKey = month.utilityKey(),
                summary = utilitySummary,
                ready = readyBills,
                onAddService = addService,
                onEditService = { serviceDraft = it },
                onEditLegacyBill = { legacyDraft = it },
                onOpenTrend = {
                    trendBillTitle = it.billTitle
                    trendChargeName = it.chargeName
                },
                onPay = { bill -> billsVm.loadPayments(bill.bill.id) { payment = bill to it } },
                onUnlink = { bill -> confirmation = bill to false },
                onDeleteBill = { bill -> confirmation = bill to true },
                onDeleteTemplate = { tpl -> deletingTemplate = tpl },
            )
            ApartmentDetailTab.CONSUMPTION -> apartmentConsumptionTab(
                meters, s, month, { selectedTab = ApartmentDetailTab.METERS }, onOpenResource,
            )
        }
    }

    ApartmentDetailDialogs(
        apartmentId = apartmentId,
        apartmentName = apartment?.name,
        month = month,
        snapshot = s,
        templates = templates,
        tenantShareConfig = tenantShareConfig,
        currentBills = allBills.orEmpty().filter { it.bill.month == month.utilityKey() },
        billsVm = billsVm,
        serviceDraft = serviceDraft,
        onDismissService = { serviceDraft = null },
        legacyDraft = legacyDraft,
        onDismissLegacy = { legacyDraft = null },
        payment = payment,
        onDismissPayment = { payment = null },
        confirmation = confirmation,
        onDismissConfirmation = { confirmation = null },
        deletingTemplate = deletingTemplate,
        onDismissDeletingTemplate = { deletingTemplate = null },
        sharePreview = sharePreview,
        onDismissShare = { sharePreview = false },
    )
}

private fun apartmentDetailMonthStatus(
    tab: ApartmentDetailTab,
    month: YearMonth,
    submissions: List<UtilityMeterReading>,
    utilitySummary: UtilityMonthSummary?,
): Pair<String?, HousingBadgeTone> = when (tab) {
    ApartmentDetailTab.METERS -> {
        val status = meterSubmissionSummary(submissions, month)
        if (status == null) null to HousingBadgeTone.NEUTRAL
        else status.text to status.tone
    }
    ApartmentDetailTab.PAYMENTS -> when {
        utilitySummary == null -> null to HousingBadgeTone.NEUTRAL
        utilitySummary.totalAccruedKopecks == 0L && utilitySummary.pendingTemplateCount > 0 ->
            "Ждут ввода: ${utilitySummary.pendingTemplateCount}" to HousingBadgeTone.NEUTRAL
        utilitySummary.totalAccruedKopecks == 0L -> "Начислений нет" to HousingBadgeTone.NEUTRAL
        utilitySummary.unpaidCount == 0 && utilitySummary.pendingTemplateCount == 0 ->
            "Все оплачены" to HousingBadgeTone.POSITIVE
        utilitySummary.unpaidCount == 0 ->
            "Оплачены · ждут ввода: ${utilitySummary.pendingTemplateCount}" to HousingBadgeTone.NEUTRAL
        else -> "К оплате: ${utilitySummary.unpaidCount}" to HousingBadgeTone.WARNING
    }
    ApartmentDetailTab.CONSUMPTION -> "Расход ресурсов за месяц" to HousingBadgeTone.NEUTRAL
}

@Composable
private fun ApartmentDetailTabBar(selected: ApartmentDetailTab, onSelect: (ApartmentDetailTab) -> Unit) {
    TratyTonalCard(modifier = Modifier.fillMaxWidth(), shape = TratyTheme.shapes.medium) {
        Row(
            Modifier.fillMaxWidth().padding(TratyTheme.spacing.xs),
            horizontalArrangement = Arrangement.spacedBy(TratyTheme.spacing.xs),
        ) {
            ApartmentDetailTab.entries.forEach { tab ->
                val isSelected = selected == tab
                Surface(
                    modifier = Modifier.weight(1f).minimumInteractiveComponentSize().clip(TratyTheme.shapes.small),
                    shape = TratyTheme.shapes.small,
                    color = if (isSelected) TratyTheme.colors.surface else TratyTheme.colors.surfaceContainer,
                    onClick = { onSelect(tab) },
                ) {
                    Box(Modifier.fillMaxWidth().padding(vertical = TratyTheme.spacing.sm), contentAlignment = Alignment.Center) {
                        Text(
                            text = tab.title,
                            style = TratyTheme.typography.labelLarge,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (isSelected) TratyTheme.colors.primary else TratyTheme.colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

private fun LazyListScope.apartmentMetersTab(
    meters: List<Meter>,
    snapshot: ApartmentSnapshot,
    submissionsByMeter: Map<Long, UtilityMeterReading>,
    month: YearMonth,
    vm: ApartmentDetailViewModel,
    hasApartment: Boolean,
    expandedGroups: Set<String>,
    onToggleGroup: (String) -> Unit,
    addMeter: () -> Unit,
    onOpenMeter: (Long) -> Unit,
    onEditMeter: (Meter) -> Unit,
) {
    if (meters.isEmpty()) item(key = "meters-empty") {
        TratyEmptyState(
            icon = Icons.Filled.Speed,
            title = "Пока нет счётчиков",
            description = "Добавьте прибор и первое показание, чтобы начать отслеживать потребление",
            action = { TratyTextButton(onClick = addMeter, enabled = hasApartment) { Text("Добавить счётчик") } },
        )
    }
    ResourceType.entries.forEach { resource ->
        val group = meters.filter { it.resource == resource.name && !it.archived }
        if (group.isNotEmpty()) {
            val key = resource.name
            item(key = "res-group-$key") {
                MeterGroupCard(
                    title = resource.title,
                    resource = resource,
                    meters = group,
                    snapshot = snapshot,
                    submissionsByMeter = submissionsByMeter,
                    month = month,
                    expanded = key in expandedGroups,
                    onToggle = { onToggleGroup(key) },
                    onOpenMeter = onOpenMeter,
                ) { meter ->
                    MeterActions(meter, vm) { onEditMeter(meter) }
                }
            }
        }
    }
    val archived = meters.filter { it.archived }
    if (archived.isNotEmpty()) {
        val archivedKey = "ARCHIVED"
        item(key = "res-group-$archivedKey") {
            MeterGroupCard(
                title = "Архивные приборы",
                resource = null,
                meters = archived,
                snapshot = snapshot,
                submissionsByMeter = submissionsByMeter,
                month = month,
                expanded = archivedKey in expandedGroups,
                onToggle = { onToggleGroup(archivedKey) },
                onOpenMeter = onOpenMeter,
            ) { meter ->
                MeterActions(meter, vm) { onEditMeter(meter) }
            }
        }
    }
}

private fun LazyListScope.apartmentConsumptionTab(
    meters: List<Meter>,
    snapshot: ApartmentSnapshot,
    month: YearMonth,
    onGoToMeters: () -> Unit,
    onOpenResource: (ResourceType) -> Unit,
) {
    if (meters.isEmpty()) {
        item(key = "consumption-empty") {
            TratyEmptyState(
                icon = Icons.Filled.Speed,
                title = "Нет приборов для расчёта",
                description = "Добавьте счётчики на вкладке «Счётчики», чтобы видеть расход по ресурсам",
                action = { TratyTextButton(onClick = onGoToMeters) { Text("Перейти к счётчикам") } },
            )
        }
        return
    }
    item(key = "consumption-hint") {
        HousingHint("Сводка по ресурсам за выбранный месяц. Откройте ресурс для графика и расчёта за произвольный период.")
    }
    items(ResourceType.entries.filter { r -> meters.any { it.resource == r.name } }, key = { it.name }) { resource ->
        ResourceSummaryCard(resource, meters.filter { it.resource == resource.name }, snapshot, month) {
            onOpenResource(resource)
        }
    }
}

@Composable
private fun ApartmentDetailDialogs(
    apartmentId: Long,
    apartmentName: String?,
    month: YearMonth,
    snapshot: ApartmentSnapshot,
    templates: List<UtilityTemplate>,
    tenantShareConfig: TenantShareConfig,
    currentBills: List<UtilityBillDetails>,
    billsVm: UtilityBillsViewModel,
    serviceDraft: UtilityServiceDraft?,
    onDismissService: () -> Unit,
    legacyDraft: UtilityBillDraft?,
    onDismissLegacy: () -> Unit,
    payment: Pair<UtilityBillDetails, List<ExpenseWithCategory>>?,
    onDismissPayment: () -> Unit,
    confirmation: Pair<UtilityBillDetails, Boolean>?,
    onDismissConfirmation: () -> Unit,
    deletingTemplate: UtilityTemplate?,
    onDismissDeletingTemplate: () -> Unit,
    sharePreview: Boolean,
    onDismissShare: () -> Unit,
) {
    serviceDraft?.let { UtilityServiceEditorSheet(it, templates, billsVm, onDismissService) }
    legacyDraft?.let { UtilityBillEditor(it, billsVm, onDismissLegacy) }
    payment?.let { (item, candidates) -> UtilityPaymentDialog(item, candidates, billsVm, onDismissPayment) }
    confirmation?.let { (bill, delete) ->
        UtilityBillConfirmation(bill, delete, billsVm, onDismiss = onDismissConfirmation) {
            if (delete) billsVm.delete(bill.bill.id, onDismissConfirmation)
            else billsVm.unlink(bill.bill.id, onDismissConfirmation)
        }
    }
    deletingTemplate?.let { tpl ->
        UtilityTemplateDeleteDialog(tpl, billsVm, onDismiss = onDismissDeletingTemplate) {
            billsVm.deleteTemplate(tpl.id, onDismissDeletingTemplate)
        }
    }
    if (sharePreview && apartmentName != null) {
        val shareMeters = remember(snapshot, apartmentId, month) {
            monthMeterReadingsForShare(snapshot, apartmentId, month)
        }
        UtilityShareSheet(
            apartmentName = apartmentName,
            month = month,
            meters = shareMeters,
            bills = currentBills,
            initialConfig = tenantShareConfig,
            onConfigChange = { billsVm.saveTenantShare(apartmentId, it) },
            onDismiss = onDismissShare,
        )
    }
}
