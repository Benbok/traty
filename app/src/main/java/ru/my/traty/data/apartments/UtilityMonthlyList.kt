package ru.my.traty.data.apartments

import ru.my.traty.data.sameName

internal sealed interface UtilityMonthlyEntry {
    data class Entered(
        val details: UtilityBillDetails,
        val template: UtilityTemplate?,
    ) : UtilityMonthlyEntry

    data class PendingTemplate(
        val template: UtilityTemplate,
        val lastAmountKopecks: Long?,
    ) : UtilityMonthlyEntry
}

internal data class UtilityMonthSummary(
    val entries: List<UtilityMonthlyEntry>,
    val totalAccruedKopecks: Long,
    val totalPaidKopecks: Long,
    val unpaidCount: Int,
    val pendingTemplateCount: Int,
)

internal fun buildUtilityMonthlySummary(
    allBills: List<UtilityBillDetails>,
    templates: List<UtilityTemplate>,
    month: Int,
): UtilityMonthSummary {
    val monthBills = allBills.filter { it.bill.month == month }
    val matchedTemplateIds = mutableSetOf<Long>()
    val entered = monthBills.map { details ->
        val matched = templates.firstOrNull { sameName(it.name, details.bill.title) }
        if (matched != null) matchedTemplateIds += matched.id
        UtilityMonthlyEntry.Entered(details, matched)
    }

    val pending = templates
        .filter { t ->
            t.id !in matchedTemplateIds &&
                (t.fromMonth == 0 || month >= t.fromMonth) &&
                monthBills.none { sameName(it.bill.title, t.name) }
        }
        .map { template ->
            val previousAmount = allBills
                .asSequence()
                .filter { it.bill.month < month && sameName(it.bill.title, template.name) }
                .maxByOrNull { it.bill.month }
                ?.totalKopecks
            UtilityMonthlyEntry.PendingTemplate(template, previousAmount)
        }

    val accrued = monthBills.sumOf { it.totalKopecks }
    val paid = monthBills.sumOf { it.payment?.amountKopecks ?: 0L }
    val unpaid = monthBills.count { it.payment == null && it.totalKopecks > 0L }
    return UtilityMonthSummary(
        entries = entered + pending,
        totalAccruedKopecks = accrued,
        totalPaidKopecks = paid,
        unpaidCount = unpaid,
        pendingTemplateCount = pending.size,
    )
}
