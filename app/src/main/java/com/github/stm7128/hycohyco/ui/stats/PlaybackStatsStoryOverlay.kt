package com.github.stm7128.hycohyco.ui.stats

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsDashboardData
import com.github.stm7128.hycohyco.ui.designsystem.HycoDarkThemeScope
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIconButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons
import com.github.stm7128.hycohyco.ui.guide.isReducedMotionScale
import com.github.stm7128.hycohyco.ui.guide.rememberSystemAnimatorDurationScale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel

internal const val STORY_SLIDE_COUNT = 5
private const val STORY_SLIDE_DURATION_MS = 5_000
private const val STORY_PREV_TAP_FRACTION = 0.30f

/**
 * 視聴統計「振り返りストーリー」全画面ダークオーバーレイ（常駐 `visible` 契約）。
 * [PlaybackStatsViewModel] を統計シートと共有し、最新ダッシュボード内容を 5 枚スライドで再生する。
 */
@Composable
fun PlaybackStatsStoryOverlay(
    visible: Boolean,
    onDismissRequest: () -> Unit,
    onReplayVideo: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PlaybackStatsViewModel = koinViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val dashboard = uiState.dashboardData
    val isReducedMotion = isReducedMotionScale(rememberSystemAnimatorDurationScale(enabled = visible))

    BackHandler(enabled = visible) { onDismissRequest() }

    AnimatedVisibility(
        visible = visible && dashboard != null,
        enter = if (isReducedMotion) fadeIn(tween(0)) else fadeIn(tween(220)),
        exit = if (isReducedMotion) fadeOut(tween(0)) else fadeOut(tween(180)),
        modifier = modifier.fillMaxSize(),
    ) {
        if (dashboard != null) {
            HycoDarkThemeScope(enabled = true) {
                PlaybackStatsStoryContent(
                    dashboard = dashboard,
                    isReducedMotion = isReducedMotion,
                    onDismissRequest = onDismissRequest,
                    onReplayVideo = onReplayVideo,
                )
            }
        }
    }
}

@Composable
private fun PlaybackStatsStoryContent(
    dashboard: PlaybackStatsDashboardData,
    isReducedMotion: Boolean,
    onDismissRequest: () -> Unit,
    onReplayVideo: (String) -> Unit,
) {
    val colors = HycoTheme.colors
    val pagerState = rememberPagerState(initialPage = 0) { STORY_SLIDE_COUNT }
    val coroutineScope = rememberCoroutineScope()
    val latestDismiss by rememberUpdatedState(onDismissRequest)

    var isPressed by remember { mutableStateOf(false) }
    val slideProgress = remember { Animatable(if (isReducedMotion) 1f else 0f) }
    var progressOwnerPage by remember { mutableIntStateOf(-1) }
    val currentPage = pagerState.currentPage

    LaunchedEffect(currentPage, isPressed, isReducedMotion) {
        if (isReducedMotion) {
            progressOwnerPage = currentPage
            slideProgress.snapTo(1f)
            return@LaunchedEffect
        }
        if (progressOwnerPage != currentPage) {
            progressOwnerPage = currentPage
            slideProgress.snapTo(0f)
        }
        if (isPressed || slideProgress.value >= 1f) return@LaunchedEffect
        val remainingMs = ((1f - slideProgress.value) * STORY_SLIDE_DURATION_MS).toInt().coerceAtLeast(1)
        try {
            slideProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = remainingMs, easing = LinearEasing),
            )
            if (currentPage < STORY_SLIDE_COUNT - 1) {
                pagerState.animateScrollToPage(currentPage + 1)
            } else {
                latestDismiss()
            }
        } catch (e: CancellationException) {
            throw e
        }
    }

    val movePrevious: () -> Unit = {
        if (currentPage > 0) {
            coroutineScope.launch {
                if (isReducedMotion) pagerState.scrollToPage(currentPage - 1)
                else pagerState.animateScrollToPage(currentPage - 1)
            }
        }
    }
    val moveNextOrClose: () -> Unit = {
        if (currentPage < STORY_SLIDE_COUNT - 1) {
            coroutineScope.launch {
                if (isReducedMotion) pagerState.scrollToPage(currentPage + 1)
                else pagerState.animateScrollToPage(currentPage + 1)
            }
        } else {
            latestDismiss()
        }
    }

    val bgBrush = remember(colors.background, colors.surfaceContainer, colors.primary) {
        Brush.verticalGradient(
            listOf(colors.background, colors.surfaceContainer, colors.primary.copy(alpha = 0.22f)),
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgBrush)
            .pointerInput(currentPage, isReducedMotion) {
                detectTapGestures(
                    onPress = {
                        isPressed = true
                        try {
                            tryAwaitRelease()
                        } finally {
                            isPressed = false
                        }
                    },
                    onTap = { offset ->
                        if (offset.x < size.width * STORY_PREV_TAP_FRACTION) movePrevious() else moveNextOrClose()
                    },
                )
            },
    ) {
        HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
            val isActive = page == currentPage
            when (page) {
                0 -> StoryIntroSlide(dashboard.period.label, dashboard.period, isActive, isReducedMotion)
                1 -> StoryRhythmSlide(dashboard.summary, dashboard.rhythm, isActive, isReducedMotion)
                2 -> StoryPreferenceSlide(
                    genres = dashboard.genres,
                    topTags = dashboard.topTags,
                    totalDurationMs = dashboard.summary.totalWatchDurationMs,
                    isActive = isActive,
                    isReducedMotion = isReducedMotion,
                )
                3 -> StoryTopVideoSlide(dashboard.videoRanking.firstOrNull(), onReplayVideo)
                else -> StorySummarySlide(dashboard, latestDismiss)
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            StoryProgressBarRow(
                currentPage = currentPage,
                currentProgress = if (isReducedMotion) 1f else slideProgress.value,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                HycoText(
                    text = "${dashboard.period.label}の振り返り",
                    style = HycoTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                HycoIconButton(onClick = latestDismiss) {
                    HycoIcon(
                        imageVector = HycoIcons.Close,
                        contentDescription = "振り返りを閉じる",
                        tint = colors.onSurface,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }

        HycoText(
            text = when {
                isReducedMotion -> "左右タップまたはスワイプで移動"
                isPressed -> "一時停止中"
                else -> "左タップで戻る・右タップで次へ・長押しで停止"
            },
            style = HycoTheme.typography.labelSmall,
            color = colors.onSurfaceVariant,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 14.dp),
        )
    }
}

@Composable
private fun StoryProgressBarRow(currentPage: Int, currentProgress: Float) {
    val colors = HycoTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        repeat(STORY_SLIDE_COUNT) { index ->
            val fill = when {
                index < currentPage -> 1f
                index == currentPage -> currentProgress.coerceIn(0f, 1f)
                else -> 0f
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(colors.onSurface.copy(alpha = 0.25f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(fill)
                        .clip(RoundedCornerShape(2.dp))
                        .background(colors.onSurface),
                )
            }
        }
    }
}
