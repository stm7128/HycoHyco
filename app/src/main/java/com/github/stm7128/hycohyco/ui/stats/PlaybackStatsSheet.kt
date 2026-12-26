package com.github.stm7128.hycohyco.ui.stats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsPeriodKind
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoModalBottomSheet
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import org.koin.compose.viewmodel.koinViewModel

/**
 * 視聴統計ダッシュボードシート（常駐 `visible` 契約）。
 * [onOpenStory] は第 4 段階の振り返りストーリー接続用フックで、`null` の間はバナーを非表示にする。
 */
@Composable
fun PlaybackStatsSheet(
    visible: Boolean,
    onDismissRequest: () -> Unit,
    onPlayVideo: (String) -> Unit,
    onSearchTag: (String) -> Unit,
    onOpenUser: (Long) -> Unit,
    modifier: Modifier = Modifier,
    onDismissFinished: () -> Unit = {},
    onOpenStory: (() -> Unit)? = null,
    overlayTag: Any? = null,
    viewModel: PlaybackStatsViewModel = koinViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(visible) {
        if (visible) viewModel.openDashboard()
    }

    val dashboard = uiState.dashboardData
    val periodKey = dashboard?.period?.let { "${it.kind.name}:${it.startDate}" } ?: "none"
    val animationController = rememberStatsAnimationController(periodKey = periodKey, enabled = visible)

    HycoModalBottomSheet(
        visible = visible,
        onDismissRequest = onDismissRequest,
        onDismissFinished = onDismissFinished,
        title = "視聴統計",
        overlayTag = overlayTag,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.90f)
                .padding(horizontal = 16.dp),
        ) {
            StatsPeriodSelectorRow(
                selectedKind = uiState.selectedKind,
                onSelectKind = viewModel::selectPeriodKind,
            )

            dashboard?.period?.let { period ->
                Spacer(modifier = Modifier.height(6.dp))
                StatsPeriodNavigatorHeader(
                    period = period,
                    onMovePrevious = { viewModel.movePeriod(-1) },
                    onMoveNext = { viewModel.movePeriod(1) },
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            val isPeriodEmpty = dashboard != null &&
                dashboard.summary.totalWatchDurationMs == 0L &&
                dashboard.summary.totalPlayCount == 0

            when {
                uiState.isLoading && dashboard == null -> {
                    StatsLoadingSkeleton(modifier = Modifier.weight(1f))
                }

                uiState.errorMessage != null && !uiState.isLoading -> {
                    StatsErrorState(
                        message = uiState.errorMessage ?: "視聴統計の読み込みに失敗しました",
                        onRetry = viewModel::openDashboard,
                        modifier = Modifier.weight(1f),
                    )
                }

                !uiState.hasAnyRecord && !uiState.isLoading -> {
                    StatsEmptyState(
                        title = "まだ視聴記録がありません",
                        description = "動画を再生すると、視聴時間やジャンル・時間帯の傾向が端末内に集計されます。",
                        actionLabel = null,
                        onAction = null,
                        modifier = Modifier.weight(1f),
                    )
                }

                isPeriodEmpty && !uiState.isLoading -> {
                    StatsEmptyState(
                        title = "この期間の視聴記録はありません",
                        description = "別の期間を選ぶか、最新の期間へ戻って確認できます。",
                        actionLabel = if (dashboard.period.offset < 0) "最新の期間へ" else null,
                        onAction = if (dashboard.period.offset < 0) viewModel::jumpToLatestPeriod else null,
                        modifier = Modifier.weight(1f),
                    )
                }

                dashboard != null -> {
                    CompositionLocalProvider(LocalStatsAnimationController provides animationController) {
                        LazyColumn(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            item(key = "hero") {
                                PlaybackStatsHeroCard(
                                    periodLabel = dashboard.period.label,
                                    summary = dashboard.summary,
                                    modifier = Modifier.statsCardEntrance(0),
                                )
                            }
                            if (dashboard.canShowStory && onOpenStory != null) {
                                item(key = "story_banner") {
                                    PlaybackStatsStoryBanner(
                                        periodLabel = dashboard.period.label,
                                        onOpenStory = onOpenStory,
                                        modifier = Modifier.statsCardEntrance(1),
                                    )
                                }
                            }
                            item(key = "activity") {
                                PlaybackStatsActivityCard(
                                    period = dashboard.period,
                                    buckets = dashboard.activityBuckets,
                                    calendarDays = dashboard.calendarDays,
                                    modifier = Modifier.statsCardEntrance(2),
                                )
                            }
                            item(key = "rhythm") {
                                PlaybackStatsRhythmCard(
                                    periodKey = periodKey,
                                    rhythm = dashboard.rhythm,
                                    modifier = Modifier.statsCardEntrance(3),
                                )
                            }
                            item(key = "content_mix") {
                                PlaybackStatsContentMixCard(
                                    contentMix = dashboard.contentMix,
                                    modifier = Modifier.statsCardEntrance(4),
                                )
                            }
                            item(key = "genres") {
                                PlaybackStatsGenreCard(
                                    periodKey = periodKey,
                                    genres = dashboard.genres,
                                    totalDurationMs = dashboard.summary.totalWatchDurationMs,
                                    isEnrichingMetadata = uiState.isEnrichingMetadata,
                                    metadataEnrichmentFailed = uiState.metadataEnrichmentFailed,
                                    onRetryMetadata = viewModel::retryMetadataEnrichment,
                                    modifier = Modifier.statsCardEntrance(5),
                                )
                            }
                            item(key = "tags") {
                                PlaybackStatsTagCard(
                                    tags = dashboard.topTags,
                                    onSearchTag = onSearchTag,
                                    modifier = Modifier.statsCardEntrance(6),
                                )
                            }
                            item(key = "ranking") {
                                PlaybackStatsRankingCard(
                                    periodKey = periodKey,
                                    ranking = dashboard.videoRanking,
                                    sort = dashboard.rankingSort,
                                    onSelectSort = viewModel::selectRankingSort,
                                    onPlayVideo = onPlayVideo,
                                    modifier = Modifier.statsCardEntrance(7),
                                )
                            }
                            item(key = "owners") {
                                PlaybackStatsOwnerCard(
                                    owners = dashboard.topOwners,
                                    onOpenUser = onOpenUser,
                                    modifier = Modifier.statsCardEntrance(8),
                                )
                            }
                            if (dashboard.funFacts.isNotEmpty()) {
                                item(key = "fun_facts") {
                                    PlaybackStatsFunFacts(
                                        funFacts = dashboard.funFacts,
                                        modifier = Modifier.statsCardEntrance(9),
                                    )
                                }
                            }
                            item(key = "footer") {
                                val footerText = if (dashboard.period.kind == PlaybackStatsPeriodKind.ALL) {
                                    "記録開始日: ${formatStatsDateFull(dashboard.period.startDate)} ・ 端末内のみ集計"
                                } else {
                                    "集計対象: ${formatStatsDateFull(dashboard.period.startDate)}〜${formatStatsDateFull(dashboard.period.endDate)} ・ 端末内のみ集計"
                                }
                                HycoText(
                                    text = footerText,
                                    style = HycoTheme.typography.labelSmall,
                                    color = HycoTheme.colors.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
