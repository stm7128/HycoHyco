package com.github.stm7128.hycohyco.ui.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsPeriodKind
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsPeriodSelection
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoCard
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoFilterChip
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIconButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/** 4 モード期間切替チップ行（週・月・年・全期間）。 */
@Composable
internal fun StatsPeriodSelectorRow(
    selectedKind: PlaybackStatsPeriodKind,
    onSelectKind: (PlaybackStatsPeriodKind) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val kinds = listOf(
            PlaybackStatsPeriodKind.WEEK to "週",
            PlaybackStatsPeriodKind.MONTH to "月",
            PlaybackStatsPeriodKind.YEAR to "年",
            PlaybackStatsPeriodKind.ALL to "全期間",
        )
        kinds.forEach { (kind, label) ->
            HycoFilterChip(
                selected = selectedKind == kind,
                onClick = { onSelectKind(kind) },
                label = label,
            )
        }
    }
}

/** 期間ラベルと前後移動ボタン行（全期間時は矢印非表示）。 */
@Composable
internal fun StatsPeriodNavigatorHeader(
    period: PlaybackStatsPeriodSelection,
    onMovePrevious: () -> Unit,
    onMoveNext: () -> Unit,
) {
    val colors = HycoTheme.colors
    val isAll = period.kind == PlaybackStatsPeriodKind.ALL
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        if (!isAll) {
            HycoIconButton(onClick = onMovePrevious, enabled = period.canMovePrevious) {
                HycoIcon(
                    imageVector = HycoIcons.KeyboardArrowLeft,
                    contentDescription = "前の期間",
                    tint = if (period.canMovePrevious) colors.onSurface else colors.outline,
                )
            }
        } else {
            Spacer(modifier = Modifier.size(16.dp))
        }
        HycoText(
            text = period.label,
            style = HycoTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = colors.onSurface,
        )
        if (!isAll) {
            HycoIconButton(onClick = onMoveNext, enabled = period.canMoveNext) {
                HycoIcon(
                    imageVector = HycoIcons.KeyboardArrowRight,
                    contentDescription = "次の期間",
                    tint = if (period.canMoveNext) colors.onSurface else colors.outline,
                )
            }
        } else {
            Spacer(modifier = Modifier.size(16.dp))
        }
    }
}

/** 読み込み中スケルトン表示。 */
@Composable
internal fun StatsLoadingSkeleton(modifier: Modifier = Modifier) {
    val bg = HycoTheme.colors.surfaceContainer
    Column(
        modifier = modifier.fillMaxWidth().padding(top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        listOf(148.dp, 180.dp, 160.dp).forEach { blockHeight ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(blockHeight)
                    .clip(RoundedCornerShape(16.dp))
                    .background(bg),
            )
        }
    }
}

/** 読み込みエラー＋再試行表示。 */
@Composable
internal fun StatsErrorState(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        HycoText(
            text = message,
            style = HycoTheme.typography.bodyMedium,
            color = HycoTheme.colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(14.dp))
        HycoButton(text = "再試行", onClick = onRetry)
    }
}

/** 記録なし・選択期間データなし表示。 */
@Composable
internal fun StatsEmptyState(
    title: String,
    description: String,
    actionLabel: String?,
    onAction: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        HycoCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                HycoIcon(
                    imageVector = HycoIcons.BarChart,
                    contentDescription = null,
                    tint = HycoTheme.colors.primary,
                    modifier = Modifier.size(36.dp),
                )
                Spacer(modifier = Modifier.height(10.dp))
                HycoText(
                    text = title,
                    style = HycoTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = HycoTheme.colors.onSurface,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(6.dp))
                HycoText(
                    text = description,
                    style = HycoTheme.typography.bodySmall,
                    color = HycoTheme.colors.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                if (actionLabel != null && onAction != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    HycoButton(text = actionLabel, onClick = onAction)
                }
            }
        }
    }
}
