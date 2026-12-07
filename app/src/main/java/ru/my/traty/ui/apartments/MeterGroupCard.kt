package ru.my.traty.ui.apartments

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import ru.my.traty.data.apartments.ApartmentSnapshot
import ru.my.traty.data.apartments.Meter
import ru.my.traty.data.apartments.ResourceType
import ru.my.traty.data.apartments.UtilityMeterReading
import ru.my.traty.ui.designsystem.components.TratyCard
import ru.my.traty.ui.designsystem.components.TratyIllustrationBadge
import ru.my.traty.ui.designsystem.components.TratyTonalCard
import ru.my.traty.ui.designsystem.theme.TratyTheme
import ru.my.traty.ui.pluralRu
import java.time.LocalDate
import java.time.YearMonth

internal data class MeterGroupHeaderState(
    val countText: String,
    val statusText: String?,
    val tone: HousingBadgeTone,
)

internal fun meterGroupHeaderState(
    meters: List<Meter>,
    submissionsByMeter: Map<Long, UtilityMeterReading>,
    month: YearMonth,
    archived: Boolean,
    today: LocalDate = LocalDate.now(),
): MeterGroupHeaderState {
    val countText = "${meters.size} ${pluralRu(meters.size.toLong(), "счётчик", "счётчика", "счётчиков")}"
    if (archived) {
        return MeterGroupHeaderState(countText = countText, statusText = null, tone = HousingBadgeTone.NEUTRAL)
    }
    val groupSubmissions = meters.mapNotNull { submissionsByMeter[it.id] }
    val status = meterSubmissionSummary(groupSubmissions, month, today)
    return MeterGroupHeaderState(
        countText = countText,
        statusText = status?.text,
        tone = status?.tone ?: HousingBadgeTone.NEUTRAL,
    )
}

@Composable
internal fun MeterGroupCard(
    title: String,
    resource: ResourceType?,
    meters: List<Meter>,
    snapshot: ApartmentSnapshot,
    submissionsByMeter: Map<Long, UtilityMeterReading>,
    month: YearMonth,
    expanded: Boolean,
    onToggle: () -> Unit,
    onOpenMeter: (Long) -> Unit,
    meterActions: @Composable (Meter) -> Unit,
) {
    val archived = resource == null
    val header = remember(meters, submissionsByMeter, month, archived) {
        meterGroupHeaderState(meters, submissionsByMeter, month, archived)
    }
    val subtitle = listOfNotNull(header.countText, header.statusText).joinToString(" · ")
    val subtitleColor = when (header.tone) {
        HousingBadgeTone.POSITIVE -> TratyTheme.colors.primary
        HousingBadgeTone.WARNING -> TratyTheme.colors.expense
        HousingBadgeTone.NEUTRAL -> TratyTheme.colors.onSurfaceVariant
    }

    TratyCard(modifier = Modifier.fillMaxWidth()) {
        Column {
            MeterGroupHeaderRow(
                title = title,
                subtitle = subtitle,
                subtitleColor = subtitleColor,
                resource = resource,
                expanded = expanded,
                onToggle = onToggle,
            )
            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier.padding(
                        start = TratyTheme.spacing.md,
                        end = TratyTheme.spacing.md,
                        bottom = TratyTheme.spacing.md,
                    ),
                    verticalArrangement = Arrangement.spacedBy(TratyTheme.spacing.sm),
                ) {
                    HorizontalDivider(color = TratyTheme.colors.borderSubtle)
                    meters.forEach { meter ->
                        TratyTonalCard(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { onOpenMeter(meter.id) },
                        ) {
                            MeterSummaryBody(
                                value = meter,
                                snapshot = snapshot,
                                submission = submissionsByMeter[meter.id],
                                month = month,
                                showResourceIcon = archived,
                                actions = { meterActions(meter) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MeterGroupHeaderRow(
    title: String,
    subtitle: String,
    subtitleColor: androidx.compose.ui.graphics.Color,
    resource: ResourceType?,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val badgeSize = TratyTheme.spacing.xxxl + TratyTheme.spacing.sm
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { stateDescription = if (expanded) "Развёрнуто" else "Свёрнуто" }
            .clickable(role = Role.Button, onClick = onToggle)
            .padding(TratyTheme.spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (resource != null) {
            TratyIllustrationBadge(resource.illustration, size = badgeSize)
        } else {
            Surface(
                modifier = Modifier.size(badgeSize),
                shape = TratyTheme.shapes.medium,
                color = TratyTheme.colors.surfaceContainer,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.Archive,
                        contentDescription = null,
                        tint = TratyTheme.colors.onSurfaceVariant,
                    )
                }
            }
        }
        Spacer(Modifier.width(TratyTheme.spacing.md))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(TratyTheme.spacing.xxs),
        ) {
            Text(
                text = title,
                style = TratyTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = TratyTheme.colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = TratyTheme.typography.bodySmall,
                color = subtitleColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(TratyTheme.spacing.sm))
        Icon(
            imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
            contentDescription = if (expanded) "Свернуть" else "Раскрыть",
            tint = TratyTheme.colors.onSurfaceVariant,
        )
    }
}
