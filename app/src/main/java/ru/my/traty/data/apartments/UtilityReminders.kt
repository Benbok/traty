package ru.my.traty.data.apartments

import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

const val DEFAULT_UTILITY_METERS_DEADLINE_DAY = 25
const val DEFAULT_UTILITY_PAYMENT_DEADLINE_DAY = 10
const val DEFAULT_UTILITY_DAYS_BEFORE = 3
const val MIN_UTILITY_DEADLINE_DAY = 1
const val MAX_UTILITY_DEADLINE_DAY = 28
const val MIN_UTILITY_DAYS_BEFORE = 0
const val MAX_UTILITY_DAYS_BEFORE = 7

enum class UtilityReminderKind { METERS, PAYMENTS }

data class UtilityReminderConfig(
    val enabled: Boolean = true,
    val deadlineDay: Int,
    val daysBefore: Int = DEFAULT_UTILITY_DAYS_BEFORE,
) {
    fun normalized(): UtilityReminderConfig = copy(
        deadlineDay = deadlineDay.coerceIn(MIN_UTILITY_DEADLINE_DAY, MAX_UTILITY_DEADLINE_DAY),
        daysBefore = daysBefore.coerceIn(MIN_UTILITY_DAYS_BEFORE, MAX_UTILITY_DAYS_BEFORE),
    )
}

data class UtilityReminderSettings(
    val meters: UtilityReminderConfig = UtilityReminderConfig(
        enabled = true,
        deadlineDay = DEFAULT_UTILITY_METERS_DEADLINE_DAY,
        daysBefore = DEFAULT_UTILITY_DAYS_BEFORE,
    ),
    val payments: UtilityReminderConfig = UtilityReminderConfig(
        enabled = true,
        deadlineDay = DEFAULT_UTILITY_PAYMENT_DEADLINE_DAY,
        daysBefore = DEFAULT_UTILITY_DAYS_BEFORE,
    ),
)

internal data class UtilityReminderMessage(
    val kind: UtilityReminderKind,
    val title: String,
    val body: String,
    val daysLeft: Long,
)

internal fun nextMonthlyDeadline(today: LocalDate, deadlineDay: Int): LocalDate {
    val safeDay = deadlineDay.coerceIn(MIN_UTILITY_DEADLINE_DAY, MAX_UTILITY_DEADLINE_DAY)
    val currentMonth = YearMonth.from(today)
    val currentDeadline = currentMonth.atDay(safeDay.coerceAtMost(currentMonth.lengthOfMonth()))
    if (!today.isAfter(currentDeadline)) return currentDeadline
    val nextMonth = currentMonth.plusMonths(1)
    return nextMonth.atDay(safeDay.coerceAtMost(nextMonth.lengthOfMonth()))
}

internal fun describeUtilityReminderWindow(config: UtilityReminderConfig): String {
    val safe = config.normalized()
    if (!safe.enabled) return "Отключено"
    if (safe.daysBefore == 0) return "Напоминать ${safe.deadlineDay} числа"
    val startDay = safe.deadlineDay - safe.daysBefore
    return if (startDay >= 1) {
        "Каждый день с $startDay по ${safe.deadlineDay} число"
    } else {
        "Каждый день за ${safe.daysBefore} ${daysWord(safe.daysBefore)} до ${safe.deadlineDay} числа"
    }
}

internal fun buildUtilityReminders(
    snapshot: ApartmentSnapshot,
    allBills: List<UtilityBillDetails>,
    templates: List<UtilityTemplate>,
    settings: UtilityReminderSettings,
    today: LocalDate = LocalDate.now(),
    lastMetersSentEpochDay: Long = -1L,
    lastPaymentSentEpochDay: Long = -1L,
): List<UtilityReminderMessage> {
    val active = snapshot.apartments.filterNot { it.archived }
    if (active.isEmpty()) return emptyList()

    val result = mutableListOf<UtilityReminderMessage>()
    buildMetersReminder(active, snapshot, settings.meters, today, lastMetersSentEpochDay)?.let { result += it }
    buildPaymentReminder(active, allBills, templates, settings.payments, today, lastPaymentSentEpochDay)?.let { result += it }
    return result
}

private fun buildMetersReminder(
    activeApartments: List<Apartment>,
    snapshot: ApartmentSnapshot,
    rawConfig: UtilityReminderConfig,
    today: LocalDate,
    lastSentEpochDay: Long,
): UtilityReminderMessage? {
    val config = rawConfig.normalized()
    if (!config.enabled || lastSentEpochDay == today.toEpochDay()) return null
    val deadlineDate = nextMonthlyDeadline(today, config.deadlineDay)
    val daysLeft = ChronoUnit.DAYS.between(today, deadlineDate)
    if (daysLeft !in 0L..config.daysBefore.toLong()) return null

    val targetMonth = if (deadlineDate.dayOfMonth < 15) {
        YearMonth.from(deadlineDate).minusMonths(1)
    } else {
        YearMonth.from(deadlineDate)
    }
    val activeIds = activeApartments.map { it.id }.toSet()
    val missing = utilityMeterSummary(snapshot, month = targetMonth.toKey())
        .filter { it.meter.apartmentId in activeIds && !it.meter.archived && it.missingCodes.isNotEmpty() }
    if (missing.isEmpty()) return null

    val affectedApartments = activeApartments.filter { apt -> missing.any { it.meter.apartmentId == apt.id } }
    val title = when (daysLeft) {
        0L -> "Сегодня последний день передачи показаний"
        1L -> "Завтра последний день передачи показаний"
        else -> "Передайте показания до ${deadlineDate.dayOfMonth} числа"
    }
    val countText = "${missing.size} ${metersWord(missing.size)}"
    val body = if (affectedApartments.size == 1) {
        "${affectedApartments.first().name}: осталось передать $countText"
    } else {
        "Осталось передать $countText (${affectedApartments.joinToString(", ") { it.name }})"
    }
    return UtilityReminderMessage(UtilityReminderKind.METERS, title, body, daysLeft)
}

private data class ApartmentDue(val apartment: Apartment, val unpaidKopecks: Long, val pendingCount: Int)

private fun buildPaymentReminder(
    activeApartments: List<Apartment>,
    allBills: List<UtilityBillDetails>,
    templates: List<UtilityTemplate>,
    rawConfig: UtilityReminderConfig,
    today: LocalDate,
    lastSentEpochDay: Long,
): UtilityReminderMessage? {
    val config = rawConfig.normalized()
    if (!config.enabled || lastSentEpochDay == today.toEpochDay()) return null
    val deadlineDate = nextMonthlyDeadline(today, config.deadlineDay)
    val daysLeft = ChronoUnit.DAYS.between(today, deadlineDate)
    if (daysLeft !in 0L..config.daysBefore.toLong()) return null

    val targetMonth = if (deadlineDate.dayOfMonth <= 15) {
        YearMonth.from(deadlineDate).minusMonths(1)
    } else {
        YearMonth.from(deadlineDate)
    }
    val monthKey = targetMonth.toKey()
    val billsByApt = allBills.groupBy { it.bill.apartmentId }
    val templatesByApt = templates.groupBy { it.apartmentId }

    val dueApartments = activeApartments.mapNotNull { apt ->
        val summary = buildUtilityMonthlySummary(billsByApt[apt.id].orEmpty(), templatesByApt[apt.id].orEmpty(), monthKey)
        val unpaid = (summary.totalAccruedKopecks - summary.totalPaidKopecks).coerceAtLeast(0L)
        if (unpaid > 0L || summary.pendingTemplateCount > 0) {
            ApartmentDue(apt, unpaid, summary.pendingTemplateCount)
        } else {
            null
        }
    }
    if (dueApartments.isEmpty()) return null

    val totalUnpaid = dueApartments.sumOf { it.unpaidKopecks }
    val totalPending = dueApartments.sumOf { it.pendingCount }
    val title = when (daysLeft) {
        0L -> "Сегодня последний день оплаты ЖКУ"
        1L -> "Завтра последний день оплаты ЖКУ"
        else -> "Оплатите ЖКУ до ${deadlineDate.dayOfMonth} числа"
    }
    val monthName = targetMonth.month.getDisplayName(TextStyle.FULL_STANDALONE, RU_LOCALE).lowercase()
    val parts = buildList {
        if (totalUnpaid > 0L) add("к оплате ${formatRubPure(totalUnpaid)}")
        if (totalPending > 0) add("ждут ввода: $totalPending")
    }
    val prefix = if (dueApartments.size == 1) {
        "${dueApartments.first().apartment.name}, за $monthName:"
    } else {
        "За $monthName (${dueApartments.size} кв.):"
    }
    return UtilityReminderMessage(
        kind = UtilityReminderKind.PAYMENTS,
        title = title,
        body = "$prefix ${parts.joinToString(" · ")}",
        daysLeft = daysLeft,
    )
}

private val RU_LOCALE: Locale = Locale.forLanguageTag("ru")

private fun YearMonth.toKey(): Int = year * 100 + monthValue

private fun formatRubPure(kopecks: Long): String {
    val rub = kopecks / 100.0
    return if (kopecks % 100 == 0L) String.format(RU_LOCALE, "%,d ₽", kopecks / 100)
    else String.format(RU_LOCALE, "%,.2f ₽", rub)
}

private fun metersWord(count: Int): String = pluralWord(count, "счётчик", "счётчика", "счётчиков")

private fun daysWord(count: Int): String = pluralWord(count, "день", "дня", "дней")

private fun pluralWord(n: Int, one: String, few: String, many: String): String {
    val abs = kotlin.math.abs(n)
    val lastTwo = abs % 100
    val last = abs % 10
    return when {
        lastTwo in 11..14 -> many
        last == 1 -> one
        last in 2..4 -> few
        else -> many
    }
}
