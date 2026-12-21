package com.github.stm7128.hycohyco.ui.guide

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.domain.model.PlayerGestureMode
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextButton
import kotlinx.coroutines.CancellationException

/**
 * 操作デモの状態・進捗を自動検証から観測するための非読み上げセマンティクス定義。
 * TalkBack はカスタム `SemanticsPropertyKey` を読み上げない。
 */
object GuideDemoSemantics {
    val Phase = SemanticsPropertyKey<GuideDemoPhase>("GuideDemoPhase")
    val Progress = SemanticsPropertyKey<Float>("GuideDemoProgress")
}

/**
 * 1 項目分の操作アニメーションを隔離して再生・描画するホスト。
 *
 * - 毎フレームの進捗更新はこのコンポーザブル内部に閉じ込め、一覧全体を再構成しない。
 * - 1 回の再生のみを行い、無限ループは使用しない。
 * - 実デモ描画領域（`demoFrame`）の座標のみを [boundsRegistry] へ登録し、
 *   見出し・説明文・停止ボタンだけの可視状態では自動再生を開始しない。
 * - 装飾・疑似ボタン領域は `clearAndSetSemantics {}` で TalkBack から除外し、
 *   操作可能な「停止」「もう一度見る」ボタンのみ読み上げ対象にする。
 */
@Composable
internal fun GuideDemoHost(
    spec: GuideItemSpec,
    gestureMode: PlayerGestureMode?,
    playbackState: GuideDemoPlaybackState,
    onStop: (GuideItemId) -> Unit,
    onReplay: (GuideItemId) -> Unit,
    onAnimationFinished: (GuideItemId, Long) -> Unit,
    modifier: Modifier = Modifier,
    boundsRegistry: GuideDemoBoundsRegistry? = null,
) {
    val colors = HycoTheme.colors
    val isReducedMotion = playbackState.isReducedMotion
    val isPlaying = playbackState.isPlaying(spec.id)
    val phaseForItem = playbackState.phaseFor(spec.id)
    val generation = playbackState.generation
    val sessionId = playbackState.expansionSessionId
    val resting = remember(spec.id) { GuideDemoConfig.restingProgress(spec.id) }
    val durationMs = remember(spec.id) { GuideDemoConfig.durationMs(spec.id) }
    val progressAnimatable = remember(spec.id) { Animatable(resting) }

    DisposableEffect(boundsRegistry, spec.id, sessionId) {
        onDispose {
            boundsRegistry?.clearDemo(spec.id, sessionId)
        }
    }

    LaunchedEffect(spec.id, isPlaying, generation, isReducedMotion) {
        if (isReducedMotion) {
            progressAnimatable.snapTo(resting)
            return@LaunchedEffect
        }
        if (isPlaying) {
            progressAnimatable.snapTo(0f)
            try {
                progressAnimatable.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = durationMs, easing = LinearEasing),
                )
                onAnimationFinished(spec.id, generation)
            } catch (e: CancellationException) {
                throw e
            }
        } else {
            progressAnimatable.snapTo(resting)
        }
    }

    val stateLabel = when {
        isReducedMotion -> "静止図（アニメーション無効）"
        isPlaying -> "再生中"
        phaseForItem == GuideDemoPhase.COMPLETED -> "再生終了"
        else -> "静止図"
    }
    val currentProgress = if (isPlaying) progressAnimatable.value else resting

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(colors.surfaceContainer)
            .border(1.dp, colors.outline.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
            .padding(12.dp)
            .semantics {
                this[GuideDemoSemantics.Phase] = phaseForItem
                this[GuideDemoSemantics.Progress] = currentProgress
            }
            .testTag(OperationGuideTags.demoSurface(spec.id)),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(colors.primary.copy(alpha = 0.14f))
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    HycoText(
                        text = "操作例",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.primary,
                    )
                }
                HycoText(
                    text = stateLabel,
                    fontSize = 11.sp,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.testTag(OperationGuideTags.demoStateLabel(spec.id)),
                )
            }

            if (!isReducedMotion) {
                HycoTextButton(
                    text = if (isPlaying) "停止" else "もう一度見る",
                    onClick = {
                        if (isPlaying) onStop(spec.id) else onReplay(spec.id)
                    },
                    modifier = Modifier.testTag(OperationGuideTags.demoControlButton(spec.id)),
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .onGloballyPositioned { coords ->
                    boundsRegistry?.updateDemo(spec.id, sessionId, coords)
                }
                // testTag は clearAndSetSemantics の前に置き、子要素の疑似 UI のみ TalkBack から除外する
                .testTag(OperationGuideTags.demoFrame(spec.id))
                .clearAndSetSemantics {},
        ) {
            when (spec.id) {
                GuideItemId.HOME_TABS -> GuideHomeTabDemo(progress = currentProgress)
                GuideItemId.LONG_PRESS -> GuideLongPressDemo(progress = currentProgress)
                GuideItemId.FULLSCREEN_GESTURE -> GuideFullscreenDemo(progress = currentProgress, gestureMode = gestureMode)
                GuideItemId.PLAYBACK_QUEUE -> GuideQueueDemo(progress = currentProgress)
                GuideItemId.OFFLINE_DOWNLOAD -> GuideOfflineDemo(progress = currentProgress)
                GuideItemId.SETTINGS_SEARCH -> GuideSettingsSearchDemo(progress = currentProgress)
            }
        }
    }
}
