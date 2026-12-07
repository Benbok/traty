package ru.my.traty.ui.apartments

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import ru.my.traty.ui.designsystem.theme.TratyTheme
import kotlin.math.abs

internal data class HousingTrendSample(val x: Long, val value: Double, val connectsToPrevious: Boolean)

@Composable
internal fun HousingTrendPlot(
    samples: List<HousingTrendSample>,
    range: LongRange,
    selected: Long,
    description: String,
    label: (Double) -> String,
    onSelect: (Long) -> Unit,
    minimumScale: Double = 0.0,
    previousAction: String = "Предыдущий интервал",
    nextAction: String = "Следующий интервал",
) {
    val select by rememberUpdatedState(onSelect)
    val lower = minOf(0.0, samples.minOf { it.value })
    val upper = maxOf(minimumScale, samples.maxOf { it.value }).takeIf { it > lower } ?: 1.0
    val index = samples.indexOfFirst { it.x == selected }
    val accent = TratyTheme.colors.primary
    val grid = TratyTheme.colors.borderSubtle
    val labelColor = TratyTheme.colors.onSurfaceVariant
    val inset = TratyTheme.spacing.sm
    val measurer = rememberTextMeasurer()
    val labelStyle = TratyTheme.typography.labelSmall
    val labels = (0..3).map { step -> measurer.measure(label(upper - (upper - lower) * step / 3), labelStyle) }
    val labelWidth = labels.maxOf { it.size.width }
    val labelHeight = labels.maxOf { it.size.height }

    fun fraction(value: Long): Float =
        if (range.first == range.last) 0.5f else ((value - range.first).toDouble() / (range.last - range.first)).toFloat()

    Canvas(
        Modifier.fillMaxWidth().height(TratyTheme.spacing.xxxl * 4)
            .semantics {
                contentDescription = description
                customActions = buildList {
                    samples.getOrNull(index - 1)?.let { previous ->
                        add(CustomAccessibilityAction(previousAction) { onSelect(previous.x); true })
                    }
                    samples.getOrNull(index + 1)?.let { next ->
                        add(CustomAccessibilityAction(nextAction) { onSelect(next.x); true })
                    }
                }
            }
            .pointerInput(samples, range, inset, labelWidth) {
                detectTapGestures { tap ->
                    val padding = inset.toPx()
                    val start = labelWidth + padding
                    val width = (size.width - start - padding).coerceAtLeast(0f)
                    select(samples.minBy { abs(start + width * fraction(it.x) - tap.x) }.x)
                }
            },
    ) {
        val padding = inset.toPx()
        val start = labelWidth + padding
        val width = (size.width - start - padding).coerceAtLeast(0f)
        val top = maxOf(padding, labelHeight / 2f)
        val height = (size.height - 2 * top).coerceAtLeast(0f)

        fun position(sample: HousingTrendSample) = Offset(
            start + width * fraction(sample.x),
            top + height * ((upper - sample.value) / (upper - lower)).toFloat(),
        )

        labels.forEachIndexed { step, tick ->
            val y = top + height * step / labels.lastIndex
            drawText(tick, color = labelColor, topLeft = Offset((labelWidth - tick.size.width).toFloat(), y - tick.size.height / 2f))
            drawLine(grid, Offset(start, y), Offset(start + width, y), padding / 8)
        }
        samples.getOrNull(index)?.let {
            val x = position(it).x
            drawLine(accent.copy(alpha = 0.35f), Offset(x, top), Offset(x, top + height), padding / 8)
        }
        samples.zipWithNext().forEach { (a, b) ->
            if (b.connectsToPrevious) drawLine(accent, position(a), position(b), padding / 3)
        }
        samples.forEach { sample ->
            drawCircle(accent, padding / if (sample.x == selected) 1.5f else 3f, position(sample))
        }
    }
}
