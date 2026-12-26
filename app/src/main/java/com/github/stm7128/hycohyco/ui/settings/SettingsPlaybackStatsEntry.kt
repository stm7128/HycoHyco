package com.github.stm7128.hycohyco.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsAnalyticsBuilder
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsEntrySummary
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoCard
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons
import com.github.stm7128.hycohyco.ui.stats.PlaybackStatsViewModel
import com.github.stm7128.hycohyco.ui.stats.StatsMiniBarChart
import org.koin.compose.viewmodel.koinViewModel

/**
 * 設定画面先頭（アカウントカード直下）に配置する視聴統計入口カード。
 * 今月の合計視聴時間・視聴本数と直近 14 日間の静止ミニ棒グラフを表示する。
 */
@Composable
fun SettingsPlaybackStatsEntry(
    onOpenStats: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PlaybackStatsViewModel = koinViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.loadEntrySummary()
    }

    SettingsPlaybackStatsEntryContent(
        summary = uiState.entrySummary,
        isLoading = uiState.isEntryLoading,
        onOpenStats = onOpenStats,
        modifier = modifier,
    )
}

/**
 * 視聴統計入口カードのステートレス本体（AndroidTest での Koin 非依存描画に対応）。
 */
@Composable
fun SettingsPlaybackStatsEntryContent(
    summary: PlaybackStatsEntrySummary,
    isLoading: Boolean,
    onOpenStats: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = HycoTheme.colors

    HycoCard(
        onClick = onOpenStats,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HycoIcon(
                    imageVector = HycoIcons.BarChart,
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                HycoText(
                    text = "視聴統計・振り返り",
                    style = HycoTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface,
                    modifier = Modifier.weight(1f),
                )
                HycoIcon(
                    imageVector = HycoIcons.ArrowForwardIos,
                    contentDescription = "視聴統計を開く",
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (!summary.hasAnyRecord && !isLoading) {
                HycoText(
                    text = "動画を再生すると視聴時間や好みがここに集計されます",
                    style = HycoTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        HycoText(
                            text = "今月の視聴",
                            style = HycoTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                        )
                        HycoText(
                            text = PlaybackStatsAnalyticsBuilder.formatWatchDuration(summary.monthWatchDurationMs),
                            style = HycoTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        HycoText(
                            text = "${summary.monthVideoCount}本視聴",
                            style = HycoTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    StatsMiniBarChart(
                        values = summary.recent14DaysDurationMs,
                        contentDescriptionText = "直近14日間の視聴時間推移",
                        modifier = Modifier
                            .width(120.dp)
                            .height(40.dp),
                    )
                }
            }
        }
    }
}
