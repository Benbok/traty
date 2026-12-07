package ru.my.traty.ui.designsystem.tokens

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 4dp базовая сетка отступов Traty.
 */
@Immutable
data class TratySpacing(
    val none: Dp = 0.dp,
    val xxs: Dp = 2.dp,
    val xs: Dp = 4.dp,
    val sm: Dp = 8.dp,
    val md: Dp = 12.dp,
    val lg: Dp = 16.dp,
    val xl: Dp = 20.dp,
    val xxl: Dp = 24.dp,
    val xxxl: Dp = 32.dp,
    val huge: Dp = 48.dp,
)

/** Максимальная ширина колонки для экранов с преимущественно текстовым содержимым. */
val TratyReadingWidth = 680.dp

val LocalTratySpacing = staticCompositionLocalOf { TratySpacing() }
