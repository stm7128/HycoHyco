package com.github.stm7128.hycohyco.ui.stats

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsDashboardData
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsGenreBreakdown
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsPeriodKind
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsPeriodSelection
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsRhythm
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsSummary
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsTagStat
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsVideoRankItem
import com.github.stm7128.hycohyco.ui.common.HycoAsyncImage
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText

/** スライド 1: 導入（「`<期間ラベル>` の あなたは…」フェードイン）。 */
@Composable
internal fun StoryIntroSlide(
    periodLabel: String,
    period: PlaybackStatsPeriodSelection,
    isActive: Boolean,
    isReducedMotion: Boolean,
) {
    val colors = HycoTheme.colors
    val alphaAnim = remember { Animatable(if (isReducedMotion) 1f else 0f) }
    LaunchedEffect(isActive, isReducedMotion) {
        if (isReducedMotion) alphaAnim.snapTo(1f)
        else if (isActive) {
            alphaAnim.snapTo(0f)
            alphaAnim.animateTo(1f, tween(durationMillis = 650, easing = FastOutSlowInEasing))
        }
    }
    val rangeText = if (period.kind == PlaybackStatsPeriodKind.ALL) {
        "記録開始: ${formatStatsDateFull(period.startDate)}"
    } else {
        "${formatStatsDateFull(period.startDate)} 〜 ${formatStatsDateFull(period.endDate)}"
    }
    StorySlideFrame {
        Column(
            modifier = Modifier.graphicsLayer {
                alpha = alphaAnim.value
                translationY = (1f - alphaAnim.value) * 28f
            },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            HycoText(periodLabel, style = HycoTheme.typography.titleLarge, color = colors.primary, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Spacer(modifier = Modifier.height(10.dp))
            HycoText("の あなたは…", style = HycoTheme.typography.headlineMedium, color = colors.onSurface, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Spacer(modifier = Modifier.height(18.dp))
            HycoText(rangeText, style = HycoTheme.typography.bodySmall, color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
        }
    }
}

/** スライド 2: 視聴時間＆リズム（カウントアップ・前期比・最長連続・時間帯タイプ）。 */
@Composable
internal fun StoryRhythmSlide(
    summary: PlaybackStatsSummary,
    rhythm: PlaybackStatsRhythm,
    isActive: Boolean,
    isReducedMotion: Boolean,
) {
    val colors = HycoTheme.colors
    val progress = remember { Animatable(if (isReducedMotion) 1f else 0f) }
    LaunchedEffect(isActive, isReducedMotion, summary.totalWatchDurationMs) {
        if (isReducedMotion) progress.snapTo(1f)
        else if (isActive) {
            progress.snapTo(0f)
            progress.animateTo(1f, tween(durationMillis = 900, easing = FastOutSlowInEasing))
        }
    }
    val displayedDuration = (summary.totalWatchDurationMs * progress.value.coerceIn(0f, 1f)).toLong()
    StorySlideFrame {
        HycoText("合計視聴時間", style = HycoTheme.typography.titleMedium, color = colors.onSurfaceVariant)
        Spacer(modifier = Modifier.height(8.dp))
        HycoText(formatStatsDuration(displayedDuration), style = HycoTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = colors.onSurface, textAlign = TextAlign.Center)
        summary.previousDurationChangePercent?.let { percent ->
            Spacer(modifier = Modifier.height(10.dp))
            StoryBadge(statsDeltaText(percent), highlighted = percent >= 0.0)
        }
        Spacer(modifier = Modifier.height(28.dp))
        StoryBadge("最長連続視聴 ${summary.longestStreakDays} 日", highlighted = false)
        if (rhythm.hasHourlyData && rhythm.chronotype != null) {
            Spacer(modifier = Modifier.height(12.dp))
            StoryBadge("${statsChronotypeLabel(rhythm.chronotype)}（${statsChronotypeRangeText(rhythm.chronotype)}中心）", highlighted = true)
        }
    }
}

/** スライド 3: 好み（1 位ジャンル・ドーナツ円弧アニメ・上位 3 タグチップ）。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StoryPreferenceSlide(
    genres: PlaybackStatsGenreBreakdown,
    topTags: List<PlaybackStatsTagStat>,
    totalDurationMs: Long,
    isActive: Boolean,
    isReducedMotion: Boolean,
) {
    val colors = HycoTheme.colors
    val progress = remember { Animatable(if (isReducedMotion) 1f else 0f) }
    LaunchedEffect(isActive, isReducedMotion) {
        if (isReducedMotion) progress.snapTo(1f)
        else if (isActive) {
            progress.snapTo(0f)
            progress.animateTo(1f, tween(durationMillis = 800, easing = FastOutSlowInEasing))
        }
    }
    val topGenre = genres.slices.firstOrNull { !it.isUnclassified && !it.isOther } ?: genres.slices.firstOrNull()
    val sliceColors = remember(genres.slices, colors.outline) {
        genres.slices.mapIndexed { idx, slice -> statsGenreColor(slice, idx, isDark = true, colors.outline) }
    }
    val topGenreIndex = topGenre?.let { genres.slices.indexOf(it) }?.takeIf { it >= 0 }
    StorySlideFrame {
        HycoText("あなたの好み", style = HycoTheme.typography.titleMedium, color = colors.onSurfaceVariant)
        Spacer(modifier = Modifier.height(8.dp))
        HycoText(topGenre?.name ?: "ジャンル集計中", style = HycoTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = colors.onSurface, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (genres.slices.isNotEmpty()) {
            Spacer(modifier = Modifier.height(18.dp))
            StatsDonutChart(genres.slices, sliceColors, topGenreIndex, progress.value, totalDurationMs, {})
        }
        val chips = topTags.take(3)
        if (chips.isNotEmpty()) {
            Spacer(modifier = Modifier.height(22.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                chips.forEach { tag -> StoryBadge("#${tag.label}", highlighted = false) }
            }
        }
    }
}

/** スライド 4: No.1 動画（大判サムネイル・タイトル・指標・「もう一度見る」ボタン）。 */
@Composable
internal fun StoryTopVideoSlide(topVideo: PlaybackStatsVideoRankItem?, onReplayVideo: (String) -> Unit) {
    val colors = HycoTheme.colors
    StorySlideFrame {
        HycoText("いちばん見た動画", style = HycoTheme.typography.titleMedium, color = colors.onSurfaceVariant)
        Spacer(modifier = Modifier.height(16.dp))
        if (topVideo == null) {
            HycoText("まだランキング対象の\n動画がありません", style = HycoTheme.typography.titleLarge, color = colors.onSurface, textAlign = TextAlign.Center)
        } else {
            HycoAsyncImage(
                url = topVideo.thumbnailUrl,
                contentDescription = topVideo.title,
                contentScale = ContentScale.Crop,
                targetMaxWidth = 720,
                targetMaxHeight = 405,
                modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(16.dp)).background(colors.surfaceContainer),
            )
            Spacer(modifier = Modifier.height(16.dp))
            HycoText(topVideo.title, style = HycoTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = colors.onSurface, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(modifier = Modifier.height(8.dp))
            val ownerSuffix = if (topVideo.ownerName.isNotBlank()) " ・ ${topVideo.ownerName}" else ""
            HycoText("${formatStatsDuration(topVideo.watchDurationMs)} ・ ${topVideo.playCount}回再生$ownerSuffix", style = HycoTheme.typography.bodyMedium, color = colors.onSurfaceVariant, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(modifier = Modifier.height(22.dp))
            HycoButton(text = "もう一度見る", onClick = { onReplayVideo(topVideo.videoId) })
        }
    }
}

/** スライド 5: 主要 6 指標の 2×3 まとめカード。 */
@Composable
internal fun StorySummarySlide(dashboard: PlaybackStatsDashboardData, onClose: () -> Unit) {
    val colors = HycoTheme.colors
    val summary = dashboard.summary
    val topGenre = dashboard.genres.slices.firstOrNull { !it.isUnclassified && !it.isOther }?.name
    val topVideo = dashboard.videoRanking.firstOrNull()?.title
    val cells = listOf(
        "合計時間" to formatStatsDuration(summary.totalWatchDurationMs),
        "再生回数" to "${summary.totalPlayCount}回",
        "視聴本数" to "${summary.uniqueVideoCount}本",
        "視聴日数" to "${summary.activeDays}日",
        "最長連続" to "${summary.longestStreakDays}日",
        (if (topGenre != null) "1位ジャンル" else "No.1動画") to (topGenre ?: topVideo ?: "-"),
    )
    StorySlideFrame {
        HycoText("${dashboard.period.label} のまとめ", style = HycoTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = colors.onSurface, textAlign = TextAlign.Center)
        Spacer(modifier = Modifier.height(20.dp))
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            cells.chunked(2).forEach { pair ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { (label, value) ->
                        Column(
                            modifier = Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(colors.onSurface.copy(alpha = 0.08f)).padding(horizontal = 12.dp, vertical = 14.dp),
                        ) {
                            HycoText(label, style = HycoTheme.typography.labelSmall, color = colors.onSurfaceVariant, maxLines = 1)
                            Spacer(modifier = Modifier.height(4.dp))
                            HycoText(value, style = HycoTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = colors.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(24.dp))
        HycoButton(text = "閉じる", onClick = onClose)
    }
}

@Composable
private fun StorySlideFrame(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 96.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) { content() }
}

@Composable
private fun StoryBadge(text: String, highlighted: Boolean) {
    val colors = HycoTheme.colors
    val bg = if (highlighted) colors.primary.copy(alpha = 0.24f) else colors.onSurface.copy(alpha = 0.12f)
    Box(modifier = Modifier.clip(RoundedCornerShape(20.dp)).background(bg).padding(horizontal = 14.dp, vertical = 7.dp)) {
        HycoText(text, style = HycoTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = if (highlighted) colors.primary else colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
