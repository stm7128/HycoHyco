package com.github.stm7128.hycohyco.ui.player

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIconButton
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

private val TopButtonSize = 48.dp
private val CenterSkipButtonSize = 48.dp
private val CenterSkipIconSize = 32.dp
private val CenterPlayButtonSize = 64.dp
private val CenterPlayIconSize = 48.dp
private val CenterControlSpacing = 28.dp

/** 映像オーバーレイの上部操作列。 */
@Composable
internal fun PlayerOverlayTopBar(
    isFullscreen: Boolean,
    isAutoplayEnabled: Boolean,
    isDanmakuEnabled: Boolean,
    isSidePanelOpen: Boolean,
    isOverviewPanelActive: Boolean,
    queueCount: Int,
    topStartPadding: Dp,
    topEndPadding: Dp,
    topVerticalPadding: Dp,
    backWidth: Dp,
    actionWidth: Dp,
    actionStripWidth: Dp,
    actionCount: Int,
    onToggleFullscreen: () -> Unit,
    onMinimize: () -> Unit,
    onOpenOverviewPanel: () -> Unit,
    onToggleAutoplay: () -> Unit,
    onOpenQueueSheet: () -> Unit,
    onOpenSettings: () -> Unit,
    onEnterPip: () -> Unit,
    onToggleDanmaku: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val actionModifier = Modifier.size(actionWidth, TopButtonSize)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = topStartPadding, end = topEndPadding, top = topVerticalPadding, bottom = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HycoIconButton(
            onClick = if (isFullscreen) onToggleFullscreen else onMinimize,
            modifier = Modifier.size(backWidth, TopButtonSize),
        ) {
            HycoIcon(
                imageVector = HycoIcons.KeyboardArrowDown,
                contentDescription = if (isFullscreen) "全画面解除" else "プレイヤーを最小化",
                tint = Color.White,
                modifier = Modifier.size(32.dp),
            )
        }

        Row(
            modifier = Modifier.horizontalScroll(
                rememberScrollState(),
                enabled = actionWidth * actionCount > actionStripWidth,
            ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isFullscreen) {
                HycoIconButton(onClick = onOpenOverviewPanel, modifier = actionModifier) {
                    HycoIcon(
                        imageVector = HycoIcons.Info,
                        contentDescription = "動画概要",
                        tint = if (isSidePanelOpen && isOverviewPanelActive) HycoTheme.colors.primary else Color.White,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            HycoIconButton(onClick = onToggleAutoplay, modifier = actionModifier) {
                HycoIcon(
                    imageVector = HycoIcons.Autorenew,
                    contentDescription = if (isAutoplayEnabled) "自動再生 ON" else "自動再生 OFF",
                    tint = if (isAutoplayEnabled) Color.White else Color.White.copy(alpha = 0.4f),
                    modifier = Modifier.size(22.dp),
                )
            }
            HycoIconButton(onClick = onOpenQueueSheet, modifier = actionModifier) {
                HycoIcon(
                    imageVector = HycoIcons.QueueMusic,
                    contentDescription = if (queueCount > 0) "再生キュー ($queueCount)" else "再生キュー",
                    tint = if (queueCount > 0) HycoTheme.colors.primary else Color.White,
                    modifier = Modifier.size(22.dp),
                )
            }
            HycoIconButton(onClick = onOpenSettings, modifier = actionModifier) {
                HycoIcon(
                    imageVector = HycoIcons.Settings,
                    contentDescription = "再生設定",
                    tint = Color.White,
                    modifier = Modifier.size(22.dp),
                )
            }
            HycoIconButton(onClick = onEnterPip, modifier = actionModifier) {
                HycoIcon(
                    imageVector = HycoIcons.PictureInPictureAlt,
                    contentDescription = "PiP",
                    tint = Color.White,
                    modifier = Modifier.size(22.dp),
                )
            }
            HycoIconButton(onClick = onToggleDanmaku, modifier = actionModifier) {
                HycoIcon(
                    imageVector = if (isDanmakuEnabled) HycoIcons.Comment else HycoIcons.CommentsDisabled,
                    contentDescription = "コメント切替",
                    tint = if (isDanmakuEnabled) Color.White else Color.White.copy(alpha = 0.5f),
                    modifier = Modifier.size(24.dp),
                )
            }
        }
    }
}

/** 映像オーバーレイの中央再生・前後スキップ操作列。 */
@Composable
internal fun PlayerOverlayCenterControls(
    isPlaying: Boolean,
    hasPreviousInQueue: Boolean,
    hasNextInQueue: Boolean,
    onTogglePlayPause: () -> Unit,
    onPlayPreviousInQueue: () -> Unit,
    onPlayNextInQueue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val showQueueSkipButtons = hasPreviousInQueue || hasNextInQueue
    if (!showQueueSkipButtons) {
        HycoIconButton(
            onClick = onTogglePlayPause,
            modifier = modifier.size(CenterPlayButtonSize),
        ) {
            HycoIcon(
                imageVector = if (isPlaying) HycoIcons.Pause else HycoIcons.PlayArrow,
                contentDescription = if (isPlaying) "一時停止" else "再生",
                tint = Color.White,
                modifier = Modifier.size(CenterPlayIconSize),
            )
        }
        return
    }

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(CenterControlSpacing),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (hasPreviousInQueue) {
            HycoIconButton(
                onClick = onPlayPreviousInQueue,
                modifier = Modifier.size(CenterSkipButtonSize),
            ) {
                HycoIcon(
                    imageVector = HycoIcons.SkipPrevious,
                    contentDescription = "前の動画",
                    tint = Color.White,
                    modifier = Modifier.size(CenterSkipIconSize),
                )
            }
        } else {
            Spacer(Modifier.size(CenterSkipButtonSize))
        }

        HycoIconButton(
            onClick = onTogglePlayPause,
            modifier = Modifier.size(CenterPlayButtonSize),
        ) {
            HycoIcon(
                imageVector = if (isPlaying) HycoIcons.Pause else HycoIcons.PlayArrow,
                contentDescription = if (isPlaying) "一時停止" else "再生",
                tint = Color.White,
                modifier = Modifier.size(CenterPlayIconSize),
            )
        }

        if (hasNextInQueue) {
            HycoIconButton(
                onClick = onPlayNextInQueue,
                modifier = Modifier.size(CenterSkipButtonSize),
            ) {
                HycoIcon(
                    imageVector = HycoIcons.SkipNext,
                    contentDescription = "次の動画",
                    tint = Color.White,
                    modifier = Modifier.size(CenterSkipIconSize),
                )
            }
        } else {
            Spacer(Modifier.size(CenterSkipButtonSize))
        }
    }
}
