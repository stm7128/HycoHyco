package com.github.stm7128.hycohyco.ui.stats

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import com.github.stm7128.hycohyco.ui.guide.isReducedMotionScale
import com.github.stm7128.hycohyco.ui.guide.rememberSystemAnimatorDurationScale
import kotlinx.coroutines.delay

/** 視聴統計ダッシュボードのアニメーション標準時間定数（ms）。 */
internal object StatsAnimationDurations {
    const val CARD_ENTRANCE_MS = 300
    const val CARD_STAGGER_MS = 40L
    const val COUNT_UP_MS = 900
    const val BAR_GROWTH_MS = 600
    const val DONUT_SWEEP_MS = 800
    const val PODIUM_SPRING_MS = 500
    const val CARD_ENTRANCE_OFFSET_PX = 28f
}

/**
 * 期間キーごとに各演出を 1 回だけ再生するコントローラー。
 * スクロール復帰で Composable が再生成されても再生済みキーは再発火しない。
 */
@Stable
internal class StatsAnimationController(
    val periodKey: String,
    val isReducedMotion: Boolean,
) {
    private val playedKeys = HashSet<String>()

    fun hasPlayed(sectionKey: String): Boolean = isReducedMotion || sectionKey in playedKeys

    fun markPlayed(sectionKey: String) {
        playedKeys.add(sectionKey)
    }
}

internal val LocalStatsAnimationController = staticCompositionLocalOf {
    StatsAnimationController(periodKey = "", isReducedMotion = true)
}

/**
 * システムのアニメーション倍率（M73 共通ヘルパー）に連動したコントローラーを返す。
 * [periodKey] が切り替わったときのみ再生済みセットを初期化する。
 */
@Composable
internal fun rememberStatsAnimationController(
    periodKey: String,
    enabled: Boolean,
): StatsAnimationController {
    val scale = rememberSystemAnimatorDurationScale(enabled = enabled)
    val isReducedMotion = isReducedMotionScale(scale)
    return remember(periodKey, isReducedMotion) {
        StatsAnimationController(
            periodKey = periodKey,
            isReducedMotion = isReducedMotion,
        )
    }
}

/**
 * 期間キー単位で 1 回だけ 0f -> 1f に進むアニメーション進捗を返す。
 * アニメ無効時や再生済みキーは初回フレームから 1f を返す。
 */
@Composable
internal fun rememberStatsOneShotProgress(
    sectionKey: String,
    durationMs: Int,
    delayMs: Long = 0L,
    useSpring: Boolean = false,
): Float {
    val controller = LocalStatsAnimationController.current
    val fullKey = "${controller.periodKey}:$sectionKey"
    val alreadyPlayed = controller.hasPlayed(fullKey)
    val animatable = remember(fullKey) {
        Animatable(if (alreadyPlayed) 1f else 0f)
    }
    LaunchedEffect(fullKey, controller.isReducedMotion) {
        if (controller.isReducedMotion || controller.hasPlayed(fullKey)) {
            animatable.snapTo(1f)
            return@LaunchedEffect
        }
        if (delayMs > 0L) delay(delayMs)
        if (useSpring) {
            animatable.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            )
        } else {
            animatable.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = durationMs,
                    easing = FastOutSlowInEasing,
                ),
            )
        }
        controller.markPlayed(fullKey)
    }
    return animatable.value
}

/** カード登場演出（300ms / 40ms ずらし）。 */
@Composable
internal fun Modifier.statsCardEntrance(index: Int): Modifier {
    val controller = LocalStatsAnimationController.current
    if (controller.isReducedMotion) return this
    val progress = rememberStatsOneShotProgress(
        sectionKey = "card:$index",
        durationMs = StatsAnimationDurations.CARD_ENTRANCE_MS,
        delayMs = (index.coerceAtLeast(0).coerceAtMost(10)) * StatsAnimationDurations.CARD_STAGGER_MS,
    )
    return this.graphicsLayer {
        alpha = progress.coerceIn(0f, 1f)
        translationY = (1f - progress) * StatsAnimationDurations.CARD_ENTRANCE_OFFSET_PX
    }
}

/** 数値カウントアップ進捗（900ms）。 */
@Composable
internal fun rememberStatsCountUp(targetValue: Long, sectionKey: String = "hero_count"): Long {
    val progress = rememberStatsOneShotProgress(
        sectionKey = "$sectionKey:$targetValue",
        durationMs = StatsAnimationDurations.COUNT_UP_MS,
    )
    return (targetValue * progress.coerceIn(0f, 1f)).toLong()
}

/** 棒グラフ成長進捗（600ms）。 */
@Composable
internal fun rememberStatsBarProgress(sectionKey: String): Float =
    rememberStatsOneShotProgress(
        sectionKey = "bar:$sectionKey",
        durationMs = StatsAnimationDurations.BAR_GROWTH_MS,
    )

/** ドーナツグラフ一周進捗（800ms）。 */
@Composable
internal fun rememberStatsDonutProgress(sectionKey: String = "genre_donut"): Float =
    rememberStatsOneShotProgress(
        sectionKey = "donut:$sectionKey",
        durationMs = StatsAnimationDurations.DONUT_SWEEP_MS,
    )

/** 表彰台スプリング進捗（500ms 相当）。 */
@Composable
internal fun rememberStatsPodiumProgress(sectionKey: String = "ranking_podium"): Float =
    rememberStatsOneShotProgress(
        sectionKey = "podium:$sectionKey",
        durationMs = StatsAnimationDurations.PODIUM_SPRING_MS,
        useSpring = true,
    )
