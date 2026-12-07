package ru.my.traty.assistant

import ru.my.traty.data.Category
import ru.my.traty.data.weekly.TaskState
import ru.my.traty.data.weekly.WeeklyTask
import ru.my.traty.data.weekly.WeeklyTaskEvaluation
import ru.my.traty.data.weekly.WeeklyTaskGenerator
import ru.my.traty.data.weekly.WeeklyTaskTexts
import ru.my.traty.data.weekly.WeeklyTaskType
import ru.my.traty.data.weekly.Weeks
import ru.my.traty.data.weekly.toTaskSpends
import ru.my.traty.ui.formatRub
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.roundToLong

/** Предложенная недельная задача: создаётся в разделе «Задания на неделю» только по кнопке подтверждения. */
data class WeeklyTaskProposal(
    val weekStartEpochDay: Long,
    val type: WeeklyTaskType,
    val categoryId: Long,
    val categoryName: String,
    val categoryEmoji: String,
    val targetKopecks: Long,
    /** Сохранённая недельная база из истории до создания задачи; по ней считается итог недели. */
    val usualKopecks: Long,
    val basis: String,
    val expectedResult: String,
    val userSpecifiedTarget: Boolean = false,
    val title: String,
) {
    fun toWeeklyTask(): WeeklyTask = WeeklyTask(
        weekStart = weekStartEpochDay,
        type = type.name,
        categoryId = categoryId,
        title = title,
        target = targetKopecks,
        usual = usualKopecks,
        usualKopecks = usualKopecks,
        custom = true,
    )
}

/** Подбор, перепроверка и отчёт по недельным задачам из чата ассистента. */
internal object AssistantWeeklyTasks {
    private const val MIN_HISTORY_WEEKS = 2
    private const val MIN_WEEKLY_AVERAGE_KOPECKS = 20_000L

    fun proposalForCategory(
        categoryId: Long,
        ctx: AssistantContext,
        targetOverrideKopecks: Long? = null,
    ): WeeklyTaskProposal? {
        val cat = ctx.categories.firstOrNull { it.category.id == categoryId }?.category ?: return null
        val weekStart = Weeks.monday(ctx.today)
        val alreadyExists = ctx.weeklyTasks.any {
            it.active && it.weekStart == weekStart.toEpochDay() &&
                it.type == WeeklyTaskType.CATEGORY_LIMIT.name && it.categoryId == categoryId
        }
        if (alreadyExists) return null

        val stats = weeklyStats(categoryId, ctx, weekStart)
        val userTarget = targetOverrideKopecks?.takeIf { it > 0 }
        val target: Long
        val basis: String
        if (userTarget != null) {
            target = userTarget
            basis = if (stats.usualKopecks > 0) {
                "выбранный лимит · обычно ${formatRub(stats.usualKopecks)} в неделю за ${stats.weeks} ${WeeklyTaskTexts.weeksWord(stats.weeks)}"
            } else {
                "выбранный лимит на неделю"
            }
        } else {
            if (stats.weeks < MIN_HISTORY_WEEKS || stats.usualKopecks < MIN_WEEKLY_AVERAGE_KOPECKS) return null
            val raw = ((stats.usualKopecks * WeeklyTaskGenerator.LIMIT_FACTOR).toLong() / 10_000 * 10_000).coerceAtLeast(10_000)
            target = if (raw >= stats.usualKopecks) (stats.usualKopecks - 10_000).coerceAtLeast(10_000) else raw
            basis = "обычно ${formatRub(stats.usualKopecks)} в неделю за ${stats.weeks} ${WeeklyTaskTexts.weeksWord(stats.weeks)} · цель −20%"
        }
        val expected = if (stats.usualKopecks > target) {
            "При соблюдении лимита экономия составит около ${formatRub(stats.usualKopecks - target)} за неделю."
        } else {
            "Поможет удержать расходы в рамках ${formatRub(target)} за неделю."
        }
        val title = if (stats.usualKopecks > 0) {
            "«${cat.name}» — не больше ${WeeklyTaskGenerator.rub(target)} (обычно ${WeeklyTaskGenerator.rub(stats.usualKopecks)})"
        } else {
            "«${cat.name}» — не больше ${WeeklyTaskGenerator.rub(target)}"
        }
        return WeeklyTaskProposal(
            weekStartEpochDay = weekStart.toEpochDay(),
            type = WeeklyTaskType.CATEGORY_LIMIT,
            categoryId = cat.id,
            categoryName = cat.name,
            categoryEmoji = cat.emoji,
            targetKopecks = target,
            usualKopecks = stats.usualKopecks,
            basis = basis,
            expectedResult = expected,
            userSpecifiedTarget = userTarget != null,
            title = title,
        )
    }

    fun propose(q: AssistantQuery, ctx: AssistantContext): AssistantData {
        val weekStart = Weeks.monday(ctx.today)
        val weekEnd = weekStart.plusDays(6)
        val requestedName = q.categories.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }
        if (requestedName == null) {
            val candidates = ctx.categories.mapNotNull { proposalForCategory(it.category.id, ctx) }
                .sortedByDescending { it.usualKopecks }
                .take(5)
            val facts = buildString {
                append(header(ctx))
                appendLine("Назовите категорию, в которой хотите сократить расходы.")
                if (candidates.isNotEmpty()) {
                    appendLine("По истории можно поставить недельную задачу для: ${candidates.joinToString(", ") { it.categoryName }}.")
                    appendLine("Например: «Сократить траты на ${candidates.first().categoryName}».")
                } else {
                    appendLine("Пока мало недельной истории для автоматической цели, но можно задать свой лимит: «Задача на Кафе 2000».")
                }
            }
            return AssistantData(facts)
        }

        val cat = resolveCategory(requestedName, ctx)
        if (cat == null) {
            val known = ctx.categories.joinToString(", ") { it.category.name }
            return AssistantData(header(ctx) + "Категории «$requestedName» не нашлось. Доступные категории: $known.")
        }

        val existing = ctx.weeklyTasks.firstOrNull {
            it.active && it.weekStart == weekStart.toEpochDay() &&
                it.type == WeeklyTaskType.CATEGORY_LIMIT.name && it.categoryId == cat.id
        }
        if (existing != null) {
            val spends = ctx.expenses.toTaskSpends(ctx.zone, ctx.cancelledExpenseIds)
            val outcome = WeeklyTaskEvaluation.evaluate(existing, spends, ctx.today)
            val facts = buildString {
                append(header(ctx))
                appendLine("На эту неделю (${span(weekStart, weekEnd)}) уже действует задача для категории «${cat.name}»:")
                appendLine(WeeklyTaskEvaluation.summarize(outcome))
            }
            return AssistantData(facts, formatRub(outcome.spentKopecks), "задача «${cat.name}» · ${span(weekStart, weekEnd)}")
        }

        val amountOverride = ((q.amount ?: 0.0) * 100).roundToLong().takeIf { it > 0 }
        val proposal = proposalForCategory(cat.id, ctx, amountOverride)
        if (proposal == null) {
            val spends = ctx.expenses.toTaskSpends(ctx.zone, ctx.cancelledExpenseIds)
            val recentSum = spends.filter { it.categoryId == cat.id && !it.date.isAfter(ctx.today) }.sumOf { it.amountKopecks }
            val facts = buildString {
                append(header(ctx))
                appendLine("Для категории «${cat.name}» пока недостаточно полной недельной истории, чтобы предложить автоматическую цель (нужны траты минимум за 2 полные недели до текущей).")
                if (recentSum > 0) appendLine("Известные траты в «${cat.name}»: ${formatRub(recentSum)}.")
                appendLine("Можно указать желаемый недельный лимит вручную, например: «Задача на ${cat.name} 1500».")
            }
            return AssistantData(facts)
        }

        val facts = buildString {
            append(header(ctx))
            appendLine("Предложена недельная задача на ${span(weekStart, weekEnd)} для категории «${proposal.categoryName}»:")
            appendLine("- Цель: не больше ${formatRub(proposal.targetKopecks)} за неделю")
            if (proposal.usualKopecks > 0) {
                appendLine("- Сохранённая база для сравнения: ${formatRub(proposal.usualKopecks)} (${proposal.basis})")
            }
            appendLine("- Ожидаемый результат: ${proposal.expectedResult}")
            appendLine("Пока ничего не создано: задача появится в разделе «Задания на неделю» после нажатия кнопки подтверждения.")
        }
        return AssistantData(
            facts = facts,
            headline = formatRub(proposal.targetKopecks),
            caption = "недельная задача · «${proposal.categoryName}» · ${span(weekStart, weekEnd)}",
            weeklyTaskProposals = listOf(proposal),
        )
    }

    fun result(q: AssistantQuery, ctx: AssistantContext): AssistantData {
        val active = ctx.weeklyTasks.filter { it.active }
        val filtered = if (q.categories.isEmpty()) active else {
            val catIds = q.categories.mapNotNull { resolveCategory(it, ctx)?.id }.toSet()
            if (catIds.isEmpty()) emptyList() else active.filter { it.categoryId in catIds }
        }
        if (filtered.isEmpty()) {
            val scope = q.categories.firstOrNull()?.let { " для «$it»" }.orEmpty()
            return AssistantData(header(ctx) + "Недельных задач$scope пока нет. Можно попросить: «Сократить траты на Кафе».")
        }

        val currentMonday = Weeks.monday(ctx.today).toEpochDay()
        val picked = if (q.from != null || q.to != null) {
            val (from, to) = range(q.from, q.to, LocalDate.ofEpochDay(currentMonday), ctx.today)
            filtered.filter { t ->
                val start = LocalDate.ofEpochDay(t.weekStart)
                val end = start.plusDays(6)
                !end.isBefore(from) && !start.isAfter(to)
            }
        } else {
            val current = filtered.filter { it.weekStart == currentMonday }
            val latestFinishedWeek = filtered.filter { it.weekStart < currentMonday }.maxOfOrNull { it.weekStart }
            val finished = latestFinishedWeek?.let { w -> filtered.filter { it.weekStart == w } }.orEmpty()
            (current + finished).ifEmpty { filtered.take(3) }
        }

        if (picked.isEmpty()) {
            return AssistantData(header(ctx) + "За выбранный срок недельных задач не найдено.")
        }

        val spends = ctx.expenses.toTaskSpends(ctx.zone, ctx.cancelledExpenseIds)
        val outcomes = picked.map { WeeklyTaskEvaluation.evaluate(it, spends, ctx.today) }
        val matchingExpenseIds = ctx.expenses.filter { r ->
            val d = day(r.expense.timestamp, ctx.zone)
            outcomes.any { o -> o.task.categoryId == r.expense.categoryId && !d.isBefore(o.weekStart) && !d.isAfter(o.weekEnd) }
        }.let(::ids)

        val facts = buildString {
            append(header(ctx))
            appendLine("Итог недельных задач:")
            outcomes.forEach { o -> appendLine("- ${WeeklyTaskEvaluation.summarize(o)}") }
        }
        val headline = if (outcomes.size == 1) {
            val o = outcomes.single()
            when {
                !o.hasEnoughData -> "Недостаточно данных"
                o.state == TaskState.DONE -> "Выполнена"
                o.state == TaskState.FAILED -> "Не выполнена"
                else -> formatRub(o.spentKopecks)
            }
        } else {
            val verifiable = outcomes.filter { it.hasEnoughData }
            if (verifiable.isEmpty()) "Недостаточно данных"
            else "${verifiable.count { it.state == TaskState.DONE }} из ${verifiable.size}"
        }
        val caption = if (outcomes.size == 1) {
            val o = outcomes.single()
            "задача · ${span(o.weekStart, o.weekEnd)}"
        } else "недельные задачи"

        return AssistantData(
            facts = facts,
            headline = headline,
            caption = caption,
            expenseIds = matchingExpenseIds,
        )
    }

    private class WeeklyStats(val weeks: Int, val usualKopecks: Long)

    private fun weeklyStats(categoryId: Long, ctx: AssistantContext, weekStart: LocalDate): WeeklyStats {
        val spends = ctx.expenses.toTaskSpends(ctx.zone, ctx.cancelledExpenseIds)
        val from = weekStart.minusWeeks(WeeklyTaskGenerator.HISTORY_WEEKS.toLong())
        val beforeWeek = spends.filter { it.date.isBefore(weekStart) }
        val first = beforeWeek.minOfOrNull { it.date } ?: return WeeklyStats(0, 0L)
        val weeks = minOf(
            WeeklyTaskGenerator.HISTORY_WEEKS.toLong(),
            ChronoUnit.WEEKS.between(Weeks.monday(first), weekStart),
        ).toInt()
        if (weeks <= 0) return WeeklyStats(0, 0L)
        val rows = beforeWeek.filter { it.categoryId == categoryId && !it.date.isBefore(from) }
        if (rows.isEmpty()) return WeeklyStats(weeks, 0L)
        val avg = rows.sumOf { it.amountKopecks } / weeks
        return WeeklyStats(weeks, avg)
    }

    private fun resolveCategory(name: String, ctx: AssistantContext): Category? {
        val wanted = fold(name)
        if (wanted.isEmpty()) return null
        val byName = LinkedHashMap<String, Category>()
        ctx.categories.forEach { c ->
            byName[fold(c.category.name)] = c.category
            c.subs.forEach { s -> byName.putIfAbsent(fold(s.name), c.category) }
        }
        return byName[wanted]
            ?: byName.entries.firstOrNull { (k, _) -> k.startsWith(wanted) || wanted.startsWith(k) }?.value
            ?: closest(wanted, byName.keys)?.let { byName[it] }
    }
}
