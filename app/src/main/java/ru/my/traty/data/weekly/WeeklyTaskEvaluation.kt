package ru.my.traty.data.weekly

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Итог или текущий срез одной недельной задачи: используется и в чате ассистента, и в вечерней сводке.
 * Считает число и сумму записанных трат, выполнение и разницу с сохранённой базой [WeeklyTask.usualKopecks].
 */
data class WeeklyTaskOutcome(
    val task: WeeklyTask,
    val weekStart: LocalDate,
    val weekEnd: LocalDate,
    val finished: Boolean,
    val hasEnoughData: Boolean,
    val expenseCount: Int,
    val spentKopecks: Long,
    /** spentKopecks - usualKopecks; отрицательное значение означает экономию относительно базы. */
    val diffFromUsualKopecks: Long?,
    val state: TaskState,
)

object WeeklyTaskEvaluation {
    private val RU: Locale = Locale.forLanguageTag("ru")
    private val dayFmt = DateTimeFormatter.ofPattern("d MMMM", RU)

    fun evaluate(
        task: WeeklyTask,
        spends: List<TaskSpend>,
        today: LocalDate,
        treatWeekEndAsFinished: Boolean = false,
    ): WeeklyTaskOutcome {
        val weekStart = LocalDate.ofEpochDay(task.weekStart)
        val weekEnd = weekStart.plusDays(6)
        val finished = today.isAfter(weekEnd) || (treatWeekEndAsFinished && !today.isBefore(weekEnd))
        val effectiveToday = if (treatWeekEndAsFinished && today == weekEnd) weekEnd.plusDays(1) else today
        val cutoff = minOf(weekEnd, today)
        val weekSpends = spends.filter { !it.date.isBefore(weekStart) && !it.date.isAfter(cutoff) }
        val mine = weekSpends.filter { it.categoryId == task.categoryId }
        val spent = mine.sumOf { it.amountKopecks }
        val isManual = task.type == WeeklyTaskType.REVIEW_SUBSCRIPTIONS.name
        val hasEnoughData = isManual || weekSpends.isNotEmpty()
        val progress = WeeklyProgress.of(task, spends, effectiveToday)
        val diff = if (hasEnoughData && !isManual && task.usualKopecks > 0) spent - task.usualKopecks else null
        return WeeklyTaskOutcome(
            task = task,
            weekStart = weekStart,
            weekEnd = weekEnd,
            finished = finished,
            hasEnoughData = hasEnoughData,
            expenseCount = mine.size,
            spentKopecks = spent,
            diffFromUsualKopecks = diff,
            state = progress.state,
        )
    }

    fun summarize(outcome: WeeklyTaskOutcome): String {
        val span = span(outcome.weekStart, outcome.weekEnd)
        if (!outcome.hasEnoughData) {
            return "${outcome.task.title} ($span): за неделю нет записанных трат — данных для вывода недостаточно."
        }
        if (outcome.task.type == WeeklyTaskType.REVIEW_SUBSCRIPTIONS.name) {
            val status = when (outcome.state) {
                TaskState.DONE -> "выполнена"
                TaskState.FAILED -> "не выполнена"
                TaskState.IN_PROGRESS -> "в процессе"
            }
            return "${outcome.task.title} ($span) — $status."
        }
        val status = when (outcome.state) {
            TaskState.DONE -> "выполнена"
            TaskState.FAILED -> "не выполнена"
            TaskState.IN_PROGRESS -> "в процессе"
        }
        val countText = "${outcome.expenseCount} ${recordsWord(outcome.expenseCount)} на ${WeeklyTaskGenerator.rub(outcome.spentKopecks)}"
        val baselineText = outcome.diffFromUsualKopecks?.let { diff ->
            val base = WeeklyTaskGenerator.rub(outcome.task.usualKopecks)
            when {
                diff < 0 -> "меньше сохранённой базы ($base) на ${WeeklyTaskGenerator.rub(-diff)}"
                diff > 0 -> "больше сохранённой базы ($base) на ${WeeklyTaskGenerator.rub(diff)}"
                else -> "ровно на уровне сохранённой базы ($base)"
            }
        }
        return listOfNotNull(
            "${outcome.task.title} ($span) — $status",
            "записано $countText",
            baselineText,
        ).joinToString("; ") + "."
    }

    private fun span(from: LocalDate, to: LocalDate): String =
        if (from.year == to.year && from.month == to.month) "${from.dayOfMonth}–${to.format(dayFmt)}"
        else "${from.format(dayFmt)} — ${to.format(dayFmt)}"

    private fun recordsWord(n: Int): String {
        val m100 = n % 100
        val m10 = n % 10
        return when {
            m100 in 11..14 -> "записей"
            m10 == 1 -> "запись"
            m10 in 2..4 -> "записи"
            else -> "записей"
        }
    }
}
