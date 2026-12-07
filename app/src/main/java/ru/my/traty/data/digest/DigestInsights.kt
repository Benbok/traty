package ru.my.traty.data.digest

import ru.my.traty.data.ExpenseWithCategory
import ru.my.traty.data.insights.HintDeduplication
import ru.my.traty.data.insights.HintKey
import ru.my.traty.data.insights.Observation
import ru.my.traty.data.insights.ObservationKind
import ru.my.traty.data.insights.Observations
import ru.my.traty.data.isPurchaseGoalEntry
import ru.my.traty.data.period.BillingPeriod
import ru.my.traty.data.weekly.WeeklyTask
import ru.my.traty.data.weekly.WeeklyTaskEvaluation
import ru.my.traty.data.weekly.toTaskSpends
import java.time.LocalDate
import java.time.ZoneId

internal data class DigestInsightsResult(
    val lines: List<String>,
    val keysToMark: List<HintKey>,
)

/**
 * Дополняет вечерний «Итог дня» итогами недельных задач (через общий [WeeklyTaskEvaluation])
 * и повторяющимися закономерностями (через [Observations]), отсеивая повторы по правилу, объекту и периоду.
 */
internal object DigestInsights {
    private const val RECENT_FINISHED_DAYS = 7L
    private const val MAX_WEEKLY_LINES = 2
    private const val MAX_PATTERN_LINES = 1

    private data class Candidate(val key: HintKey, val line: String, val priority: Int)

    fun build(
        expenses: List<ExpenseWithCategory>,
        weeklyTasks: List<WeeklyTask>,
        today: LocalDate,
        startDay: Int,
        zone: ZoneId = ZoneId.systemDefault(),
        cancelledExpenseIds: Set<Long> = emptySet(),
        dismissedObservations: Set<String> = emptySet(),
        seenHints: Set<String> = emptySet(),
    ): DigestInsightsResult {
        val clean = expenses.filter {
            it.expense.id !in cancelledExpenseIds && !it.expense.isPurchaseGoalEntry
        }
        val spends = clean.toTaskSpends(zone)

        val weeklyCandidates = weeklyTasks
            .filter { it.active }
            .sortedByDescending { it.weekStart }
            .mapNotNull { task ->
                val start = LocalDate.ofEpochDay(task.weekStart)
                val end = start.plusDays(6)
                if (!today.isAfter(end) || today.isAfter(end.plusDays(RECENT_FINISHED_DAYS))) return@mapNotNull null
                val outcome = WeeklyTaskEvaluation.evaluate(task, spends, today)
                Candidate(
                    key = HintKey(rule = "digest_weekly_result", objectId = "w${task.id}", periodId = "${task.weekStart}"),
                    line = WeeklyTaskEvaluation.summarize(outcome),
                    priority = 1,
                )
            }
        val unseenWeekly = HintDeduplication.filterUnseen(weeklyCandidates, seenHints) { it.key }
            .take(MAX_WEEKLY_LINES)

        val period = BillingPeriod.containing(today, startDay)
        val patternCandidates = Observations.build(clean, today, startDay, zone)
            .filter { it.key !in dismissedObservations }
            .map { o ->
                Candidate(
                    key = observationHintKey(o, period),
                    line = "${o.emoji} ${o.title}: ${o.text}",
                    priority = patternPriority(o.kind),
                )
            }
            .sortedBy { it.priority }
        val unseenPatterns = HintDeduplication.filterUnseen(patternCandidates, seenHints) { it.key }
            .take(MAX_PATTERN_LINES)

        val chosen = unseenWeekly + unseenPatterns
        return DigestInsightsResult(
            lines = chosen.map { it.line },
            keysToMark = chosen.map { it.key },
        )
    }

    private fun observationHintKey(o: Observation, period: BillingPeriod): HintKey {
        val periodId = period.startDate.toString()
        return when (o.kind) {
            ObservationKind.WEEKDAY -> HintKey("digest_weekday", o.title.substringBefore(" —"), periodId)
            ObservationKind.CATEGORY_UP -> HintKey("digest_category_up", "c${o.key.substringAfter("up:").substringBefore(":")}", periodId)
            ObservationKind.CATEGORY_DOWN -> HintKey("digest_category_down", "c${o.key.substringAfter("down:").substringBefore(":")}", periodId)
            ObservationKind.FORECAST_HIGH -> HintKey("digest_forecast_high", "total", periodId)
            ObservationKind.FORECAST_LOW -> HintKey("digest_forecast_low", "total", periodId)
        }
    }

    private fun patternPriority(kind: ObservationKind): Int = when (kind) {
        ObservationKind.WEEKDAY -> 1
        ObservationKind.CATEGORY_UP -> 2
        ObservationKind.FORECAST_HIGH -> 3
        ObservationKind.CATEGORY_DOWN -> 4
        ObservationKind.FORECAST_LOW -> 5
    }
}
