package ru.my.traty.assistant

import ru.my.traty.data.ExpenseWithCategory
import ru.my.traty.data.PeriodComparison
import ru.my.traty.data.RecurringState
import ru.my.traty.data.insights.CategoryGrowth
import ru.my.traty.data.insights.Observations
import ru.my.traty.data.insights.StatsObservations
import ru.my.traty.data.isPurchaseGoalEntry
import ru.my.traty.data.period.BillingPeriod
import ru.my.traty.data.recurring.RecurringSummary
import ru.my.traty.data.recurring.period
import ru.my.traty.data.recurring.yearlyKopecks
import ru.my.traty.ui.formatRub
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Советы «где сэкономить» по правилам финансовых отчётов и сопоставимым окнам из статистики.
 * Не строит вывод о росте при неполной истории и отделяет разовые крупные покупки от повторяющихся трат.
 */
internal object AssistantAdvice {
    fun run(
        ctx: AssistantContext,
        spending: List<ExpenseWithCategory>,
        period: BillingPeriod,
        troubledPlans: List<Pair<String, Boolean>>,
    ): AssistantData {
        val adviceSpending = spending.filter { !it.expense.isPurchaseGoalEntry && it.expense.amountKopecks > 0 }
        val cur = adviceSpending.filter { day(it.expense.timestamp, ctx.zone).let { d -> d in period && !d.isAfter(ctx.today) } }
        val curSum = cur.sumOf { it.expense.amountKopecks }
        val previous = period.previous(ctx.startDay)
        val (wFrom, wTo) = PeriodComparison.comparableWindow(period, previous, ctx.today)
        val firstDay = adviceSpending.minOfOrNull { day(it.expense.timestamp, ctx.zone) }
        val passedDays = (ChronoUnit.DAYS.between(period.startDate, ctx.today) + 1).toInt()
        val subs = RecurringSummary.totals(ctx.recurring)

        var supportingIds: List<Long> = emptyList()
        var weeklyProposals: List<WeeklyTaskProposal> = emptyList()
        val facts = buildString {
            append(header(ctx))
            if (adviceSpending.isEmpty()) {
                appendLine("Текущий период: ${span(period.startDate, ctx.today)}, трат пока нет.")
                appendLine("Записей трат ещё нет, поэтому сравнивать периоды и оценивать рост категорий пока не с чем.")
            } else {
                appendLine("Текущий период: ${span(period.startDate, ctx.today)}, потрачено ${formatRub(curSum)}.")
                when {
                    firstDay != null && !firstDay.isBefore(period.startDate) -> {
                        appendLine("Записи начинаются с ${date(firstDay)} (${span(firstDay, ctx.today)}). Прошлого периода для сравнения ещё нет — вывод о росте делать рано.")
                        supportingIds = ids(cur)
                    }
                    firstDay != null && firstDay.isAfter(wFrom) -> {
                        appendLine("Записи начинаются с ${date(firstDay)}: для сопоставимого окна ${span(wFrom, wTo)} не хватает начала прошлого периода, поэтому рост по сравнению с прошлым периодом не оценивается.")
                        val prevKnown = adviceSpending.filter { day(it.expense.timestamp, ctx.zone) in previous }
                        if (prevKnown.isNotEmpty()) {
                            appendLine("Доступно для ориентира в прошлом периоде (${span(firstDay, previous.endDate)}): ${formatRub(prevKnown.sumOf { it.expense.amountKopecks })} (период неполный).")
                        }
                        supportingIds = ids(cur)
                    }
                    passedDays < Observations.MIN_DAYS_PASSED -> {
                        val prevFull = adviceSpending.filter { day(it.expense.timestamp, ctx.zone) in previous }
                        appendLine("С начала текущего периода прошло $passedDays ${daysWord(passedDays)} — для надёжного сравнения по категориям лучше дождаться хотя бы ${Observations.MIN_DAYS_PASSED} дней.")
                        appendLine("Для ориентира доступен полный прошлый период (${span(previous.startDate, previous.endDate)}): ${formatRub(prevFull.sumOf { it.expense.amountKopecks })}.")
                        supportingIds = ids(cur)
                    }
                    else -> {
                        val analysis = appendComparableAnalysis(ctx, adviceSpending, cur, period, wFrom, wTo)
                        supportingIds = analysis.first
                        weeklyProposals = analysis.second
                    }
                }
                if (cur.isNotEmpty()) {
                    appendLine("Категории сейчас:")
                    byCategory(cur).take(8).forEach { (name, s) -> appendLine("- $name: ${formatRub(s)} (${share(s, curSum)})") }
                }
            }

            if (subs.count > 0) {
                appendLine("Подписки: ${subs.count} шт., ${formatRub(subs.monthlyKopecks)} в месяц, ${formatRub(subs.yearlyKopecks)} в год.")
                ctx.recurring.filter { it.state == RecurringState.ACTIVE }
                    .sortedByDescending { it.period().monthlyKopecks(it.amountKopecks) }.take(3)
                    .forEach { r -> appendLine("- ${r.title}: ${formatRub(r.period().monthlyKopecks(r.amountKopecks))} в месяц, отмена сэкономит ${formatRub(r.yearlyKopecks)} в год") }
            }
            val troubled = troubledPlans.filter { it.second }
            if (troubled.isNotEmpty()) {
                appendLine("План трат под угрозой:")
                troubled.forEach { appendLine("- ${it.first}") }
            }
            weeklyProposals.firstOrNull()?.let { p ->
                appendLine("Предложена недельная задача по категории «${p.categoryName}»: не больше ${formatRub(p.targetKopecks)} (${p.basis}). Пользователь может создать её кнопкой под ответом.")
            }
        }
        return AssistantData(
            facts = facts,
            expenseIds = supportingIds,
            caption = "текущий период · ${span(period.startDate, ctx.today)}",
            weeklyTaskProposals = weeklyProposals,
        )
    }

    private fun StringBuilder.appendComparableAnalysis(
        ctx: AssistantContext,
        adviceSpending: List<ExpenseWithCategory>,
        cur: List<ExpenseWithCategory>,
        period: BillingPeriod,
        wFrom: LocalDate,
        wTo: LocalDate,
    ): Pair<List<Long>, List<WeeklyTaskProposal>> {
        val matchedDays = minOf(
            ChronoUnit.DAYS.between(period.startDate, ctx.today),
            ChronoUnit.DAYS.between(wFrom, wTo),
        )
        val curWindow = period.startDate..period.startDate.plusDays(matchedDays)
        val prevWindow = wFrom..wFrom.plusDays(matchedDays)
        val curMatched = cur.filter { day(it.expense.timestamp, ctx.zone) in curWindow }
        val prevMatched = adviceSpending.filter { day(it.expense.timestamp, ctx.zone) in prevWindow }
        val curMatchedSum = curMatched.sumOf { it.expense.amountKopecks }
        val prevMatchedSum = prevMatched.sumOf { it.expense.amountKopecks }

        if (curWindow.endInclusive == ctx.today) {
            appendLine("За тот же срок прошлого периода (${span(prevWindow.start, prevWindow.endInclusive)}): ${formatRub(prevMatchedSum)}.")
        } else {
            appendLine("За сопоставимое окно ${span(curWindow.start, curWindow.endInclusive)} против ${span(prevWindow.start, prevWindow.endInclusive)}: ${formatRub(curMatchedSum)} против ${formatRub(prevMatchedSum)}.")
        }

        val report = StatsObservations.build(cur, prevMatched, period.startDate..ctx.today, prevWindow, ctx.today, ctx.zone)
        val growths = StatsObservations.categoryGrowths(cur, prevMatched, curWindow, prevWindow, ctx.zone)
        val repeated = growths.filter { it.currentAmountWithoutLargest == null }
        val oneOff = growths.filter { it.currentAmountWithoutLargest != null }

        if (repeated.isNotEmpty()) {
            appendLine("Выросло сильнее всего:")
            repeated.take(3).forEach { g ->
                appendLine("- ${g.name}: ${formatRub(g.currentAmount)} против ${formatRub(g.previousAmount)} (${signed(g.difference)}, записей: ${g.currentRows.size} и ${g.previousCount}, в среднем ${formatRub(g.currentAverage)} против ${formatRub(g.previousAverage)})")
            }
        }
        oneOff.take(2).forEach { g -> appendOneOffExplanation(ctx, g) }

        val overallDiff = curMatchedSum - prevMatchedSum
        if (growths.isEmpty() && overallDiff >= Observations.CATEGORY_MIN_KOPECKS && curMatched.isNotEmpty()) {
            val largestRow = curMatched.maxBy { it.expense.amountKopecks }
            val largest = largestRow.expense.amountKopecks
            if (largest >= overallDiff) {
                appendLine("Общая сумма выше на ${formatRub(overallDiff)}, но разница объясняется одной крупной покупкой: ${describe(largestRow, ctx.zone, withNote = false)}. Без неё вышло бы ${formatRub(curMatchedSum - largest)} при ${formatRub(prevMatchedSum)} в прошлом периоде.")
            }
        }

        report.concentratedDay?.let { d ->
            appendLine("На один день (${date(d.date)}) пришлось ${d.percent}% трат за отрезок (${formatRub(d.amount)} из ${formatRub(d.total)}).")
        }

        val proposal = repeated.firstOrNull()?.let { AssistantWeeklyTasks.proposalForCategory(it.categoryId, ctx) }
        val idsOut = when {
            repeated.isNotEmpty() -> ids(repeated.first().currentRows)
            oneOff.isNotEmpty() -> ids(oneOff.first().currentRows)
            report.concentratedDay != null -> ids(report.concentratedDay.rows)
            else -> ids(cur)
        }
        return idsOut to listOfNotNull(proposal)
    }

    private fun StringBuilder.appendOneOffExplanation(ctx: AssistantContext, g: CategoryGrowth) {
        val withoutLargest = g.currentAmountWithoutLargest ?: return
        val largestRow = g.currentRows.maxBy { it.expense.amountKopecks }
        val largest = g.currentAmount - withoutLargest
        appendLine("В категории «${g.name}» сумма выросла на ${formatRub(g.difference)}, но разница объясняется одной крупной покупкой (${describe(largestRow, ctx.zone, withNote = false)}, ${formatRub(largest)}). Без неё вышло бы ${formatRub(withoutLargest)} при ${formatRub(g.previousAmount)} за прошлый отрезок — повторяющиеся траты не выросли.")
    }
}
