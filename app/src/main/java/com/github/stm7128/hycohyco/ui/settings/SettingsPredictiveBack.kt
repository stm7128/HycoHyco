package com.github.stm7128.hycohyco.ui.settings

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.rememberHycoReducedMotion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

private const val MAX_SUBPAGE_SCALE_REDUCTION = 0.10f
private const val MAX_SUBPAGE_TRANSLATE_FRACTION = 0.14f
private const val GESTURE_EXIT_SLIDE_FRACTION = 0.25f
private const val MAX_SUBPAGE_CORNER_DP = 28f
private const val MAX_SUBPAGE_ELEVATION_DP = 12f
private const val ROOT_BACKDROP_SCALE_MIN = 0.96f
private const val ROOT_BACKDROP_SCRIM_MAX_ALPHA = 0.24f
private const val ENTER_DURATION_MS = 220
private const val EXIT_DURATION_MS = 180

/**
 * 設定画面の 2 階層サブ画面向け Predictive Back（予測型戻る）状態。
 *
 * システム戻るスワイプの進行度とスワイプ端（左／右）を保持し、
 * 前面サブ画面の縮小・角丸・スライドと背面トップ画面の復帰演出を連動させる。
 */
internal class SettingsPredictiveBackState {
    val progress = Animatable(0f)
    var swipeEdge by mutableIntStateOf(BackEventCompat.EDGE_LEFT)
        private set

    val isGesturing: Boolean
        get() = progress.value > 0.001f

    suspend fun update(value: Float, edge: Int) {
        swipeEdge = edge
        progress.snapTo(value.coerceIn(0f, 1f))
    }

    suspend fun reset() {
        progress.animateTo(0f, spring())
    }

    suspend fun snapReset() {
        progress.snapTo(0f)
    }
}

@Composable
internal fun rememberSettingsPredictiveBackState(): SettingsPredictiveBackState =
    remember { SettingsPredictiveBackState() }

/**
 * 設定サブ画面用の Predictive Back ハンドラー。
 * スワイプ確定時は現在の変形状態から退出アニメーションへ直結させ、
 * キャンセル時はスプリング復帰した上で `CancellationException` を再送出する。
 */
@Composable
internal fun SettingsPredictiveBackHandler(
    enabled: Boolean,
    state: SettingsPredictiveBackState,
    onComplete: () -> Unit,
) {
    PredictiveBackHandler(enabled = enabled) { progressFlow: Flow<BackEventCompat> ->
        try {
            progressFlow.collect { backEvent ->
                state.update(backEvent.progress, backEvent.swipeEdge)
            }
            onComplete()
        } catch (e: CancellationException) {
            withContext(NonCancellable) {
                state.reset()
            }
            throw e
        }
    }
}

/**
 * 設定画面のトップ一覧（背面）とサブ画面（前面）を重ね合わせ、
 * Predictive Back の指追従アニメーションと通常の 2 階層スライド遷移を統合描画するコンテナ。
 */
@Composable
internal fun SettingsHierarchyContainer(
    activeGroup: SettingsGroupId?,
    predictiveBackState: SettingsPredictiveBackState,
    modifier: Modifier = Modifier,
    rootContent: @Composable () -> Unit,
    subPageContent: @Composable (SettingsGroupId) -> Unit,
) {
    val isReducedMotion = rememberHycoReducedMotion()
    val isSubPageVisible = activeGroup != null
    val visibilityState = remember { MutableTransitionState(isSubPageVisible) }
    visibilityState.targetState = isSubPageVisible

    var displayedGroup by remember { mutableStateOf(activeGroup) }
    if (activeGroup != null && displayedGroup != activeGroup) {
        displayedGroup = activeGroup
    }

    LaunchedEffect(activeGroup) {
        if (activeGroup != null) {
            predictiveBackState.snapReset()
        }
    }
    LaunchedEffect(visibilityState.isIdle, visibilityState.currentState, visibilityState.targetState) {
        if (visibilityState.isIdle && !visibilityState.currentState && !visibilityState.targetState) {
            displayedGroup = null
            predictiveBackState.snapReset()
        }
    }

    val backProgress = predictiveBackState.progress.value
    val isGestureExit = predictiveBackState.isGesturing
    val swipeDirection = if (predictiveBackState.swipeEdge == BackEventCompat.EDGE_RIGHT) -1 else 1
    val backdropBlockModifier = if (isSubPageVisible) {
        Modifier
            .focusProperties { canFocus = false }
            .semantics { hideFromAccessibility() }
    } else {
        Modifier
    }

    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(backdropBlockModifier)
                .graphicsLayer {
                    if (isSubPageVisible) {
                        val scale = ROOT_BACKDROP_SCALE_MIN + (1f - ROOT_BACKDROP_SCALE_MIN) * backProgress
                        scaleX = scale
                        scaleY = scale
                    }
                },
        ) {
            rootContent()
            if (isSubPageVisible) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = ROOT_BACKDROP_SCRIM_MAX_ALPHA * (1f - backProgress)))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {},
                        ),
                )
            }
        }

        val enterTransition = if (isReducedMotion) {
            EnterTransition.None
        } else {
            slideInHorizontally(tween(ENTER_DURATION_MS)) { it / 3 } + fadeIn(tween(ENTER_DURATION_MS))
        }
        val exitTransition = when {
            isReducedMotion -> ExitTransition.None
            isGestureExit -> slideOutHorizontally(tween(EXIT_DURATION_MS)) {
                (it * GESTURE_EXIT_SLIDE_FRACTION * swipeDirection).toInt()
            } + fadeOut(tween(EXIT_DURATION_MS))
            else -> slideOutHorizontally(tween(EXIT_DURATION_MS)) { it / 3 } + fadeOut(tween(EXIT_DURATION_MS))
        }

        AnimatedVisibility(
            visibleState = visibilityState,
            enter = enterTransition,
            exit = exitTransition,
            modifier = Modifier.fillMaxSize(),
        ) {
            val group = displayedGroup
            if (group != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val p = predictiveBackState.progress.value
                            val scale = 1f - (p * MAX_SUBPAGE_SCALE_REDUCTION)
                            scaleX = scale
                            scaleY = scale
                            translationX = p * size.width * MAX_SUBPAGE_TRANSLATE_FRACTION * swipeDirection
                            val cornerDp = p * MAX_SUBPAGE_CORNER_DP
                            shadowElevation = (p * MAX_SUBPAGE_ELEVATION_DP).dp.toPx()
                            clip = cornerDp > 0.5f
                            if (cornerDp > 0.5f) {
                                shape = RoundedCornerShape(cornerDp.dp)
                            }
                        }
                        .background(HycoTheme.colors.background)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {},
                        ),
                ) {
                    subPageContent(group)
                }
            }
        }
    }
}
