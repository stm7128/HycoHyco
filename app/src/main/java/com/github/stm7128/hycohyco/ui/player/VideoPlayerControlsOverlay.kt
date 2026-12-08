package com.github.stm7128.hycohyco.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIconButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoSurface
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/**
 * 映像再生サーフェス上に重ねて表示する操作オーバーレイコントロール
 */
@Composable
fun VideoPlayerControlsOverlay(
    isVisible: Boolean,
    isPlaying: Boolean,
    currentPositionMs: Long,
    durationMs: Long,
    bufferedPositionMs: Long,
    previewPositionMs: Long?,
    isFullscreen: Boolean,
    isAutoplayEnabled: Boolean,
    isDanmakuEnabled: Boolean,
    onToggleFullscreen: () -> Unit,
    onMinimize: () -> Unit,
    onToggleAutoplay: () -> Unit,
    onOpenSettings: () -> Unit,
    onEnterPip: () -> Unit,
    onToggleDanmaku: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onPreviewPositionMs: (Long?) -> Unit,
    modifier: Modifier = Modifier,
    heatmapDensity: FloatArray? = null,
    isSidePanelOpen: Boolean = false,
    isOverviewPanelActive: Boolean = false,
    onToggleSidePanel: () -> Unit = {},
    onOpenOverviewPanel: () -> Unit = {},
    queueCount: Int = 0,
    onOpenQueueSheet: () -> Unit = {},
) {
    AnimatedVisibility(
        visible = isVisible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier.fillMaxSize(),
    ) {
        val layoutDirection = LocalLayoutDirection.current
        val safeInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout).asPaddingValues()
        val topStartPadding = if (isFullscreen) maxOf(14.dp, safeInsets.calculateStartPadding(layoutDirection)) else 8.dp
        val topEndPadding = when {
            !isFullscreen -> 8.dp
            isSidePanelOpen -> 12.dp
            else -> maxOf(16.dp, safeInsets.calculateEndPadding(layoutDirection))
        }
        val topVerticalPadding = if (isFullscreen) maxOf(12.dp, safeInsets.calculateTopPadding()) else 4.dp
        val bottomStartPadding = if (isFullscreen) maxOf(20.dp, safeInsets.calculateStartPadding(layoutDirection)) else 14.dp
        val bottomEndPadding = when {
            !isFullscreen -> 14.dp
            isSidePanelOpen -> 16.dp
            else -> maxOf(20.dp, safeInsets.calculateEndPadding(layoutDirection))
        }
        val bottomSafePadding = if (isFullscreen) maxOf(20.dp, safeInsets.calculateBottomPadding()) else 10.dp

        Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f))) {
            // 上部ツールバー: 戻る/最小化、自動再生、設定、PiP、コメントトグル
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = topStartPadding, end = topEndPadding, top = topVerticalPadding, bottom = 4.dp)
                    .align(Alignment.TopStart),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HycoIconButton(
                    onClick = if (isFullscreen) onToggleFullscreen else onMinimize,
                    modifier = Modifier.size(48.dp),
                ) {
                    HycoIcon(
                        imageVector = HycoIcons.KeyboardArrowDown,
                        contentDescription = if (isFullscreen) "全画面解除" else "プレイヤーを最小化",
                        tint = Color.White,
                        modifier = Modifier.size(32.dp),
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isFullscreen) {
                        HycoIconButton(onClick = onOpenOverviewPanel) {
                            HycoIcon(
                                imageVector = HycoIcons.Info,
                                contentDescription = "動画概要",
                                tint = if (isSidePanelOpen && isOverviewPanelActive) HycoTheme.colors.primary else Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    HycoIconButton(onClick = onToggleAutoplay) {
                        HycoIcon(
                            imageVector = HycoIcons.Autorenew,
                            contentDescription = if (isAutoplayEnabled) "自動再生 ON" else "自動再生 OFF",
                            tint = if (isAutoplayEnabled) Color.White else Color.White.copy(alpha = 0.4f),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    HycoIconButton(onClick = onOpenQueueSheet) {
                        HycoIcon(
                            imageVector = HycoIcons.QueueMusic,
                            contentDescription = if (queueCount > 0) "再生キュー ($queueCount)" else "再生キュー",
                            tint = if (queueCount > 0) HycoTheme.colors.primary else Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    HycoIconButton(onClick = onOpenSettings) {
                        HycoIcon(HycoIcons.Settings, contentDescription = "再生設定", tint = Color.White, modifier = Modifier.size(22.dp))
                    }
                    HycoIconButton(onClick = onEnterPip) {
                        HycoIcon(HycoIcons.PictureInPictureAlt, contentDescription = "PiP", tint = Color.White, modifier = Modifier.size(22.dp))
                    }
                    HycoIconButton(onClick = onToggleDanmaku) {
                        HycoIcon(
                            imageVector = if (isDanmakuEnabled) HycoIcons.Comment else HycoIcons.CommentsDisabled,
                            contentDescription = "コメント切替",
                            tint = if (isDanmakuEnabled) Color.White else Color.White.copy(alpha = 0.5f),
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }

            // 中央: 再生 / 一時停止ボタン
            HycoIconButton(
                onClick = onTogglePlayPause,
                modifier = Modifier.align(Alignment.Center).size(64.dp),
            ) {
                HycoIcon(
                    imageVector = if (isPlaying) HycoIcons.Pause else HycoIcons.PlayArrow,
                    contentDescription = if (isPlaying) "一時停止" else "再生",
                    tint = Color.White,
                    modifier = Modifier.size(48.dp),
                )
            }

            // 下部: 時間表記（シークバー上）・シークバー・明確な間隔を空けた下部操作行
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = bottomStartPadding, end = bottomEndPadding, bottom = bottomSafePadding)
                    .align(Alignment.BottomCenter),
            ) {
                val displayPos = previewPositionMs ?: currentPositionMs
                if (isFullscreen) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        HycoText(
                            text = formatDuration(displayPos),
                            color = Color.White,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                        HycoText(
                            text = " / ${formatDuration(durationMs)}",
                            color = Color.White.copy(alpha = 0.72f),
                            fontSize = 12.5.sp,
                        )
                    }

                    Spacer(
                        modifier = Modifier.height(
                            if (heatmapDensity != null && heatmapDensity.isNotEmpty()) 2.dp else 4.dp
                        )
                    )
                }

                HycoVideoSeekBar(
                    currentPositionMs = currentPositionMs,
                    durationMs = durationMs,
                    bufferedPositionMs = bufferedPositionMs,
                    onSeekTo = onSeekTo,
                    onPreviewPositionMs = onPreviewPositionMs,
                    heatmapDensity = heatmapDensity,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(if (isFullscreen) 14.dp else 8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (isFullscreen) Arrangement.End else Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!isFullscreen) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            HycoText(
                                text = formatDuration(displayPos),
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                            HycoText(
                                text = " / ${formatDuration(durationMs)}",
                                color = Color.White.copy(alpha = 0.7f),
                                fontSize = 12.sp,
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(if (isFullscreen) 12.dp else 8.dp)
                    ) {
                        if (isFullscreen) {
                            HycoSurface(
                                onClick = onToggleSidePanel,
                                shape = RoundedCornerShape(50),
                                color = if (isSidePanelOpen) HycoTheme.colors.primary else Color.White.copy(alpha = 0.16f),
                                modifier = Modifier.heightIn(min = 38.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    HycoIcon(
                                        imageVector = HycoIcons.ViewSidebar,
                                        contentDescription = if (isSidePanelOpen) "サイドパネルを閉じる" else "関連動画・コメントを開く",
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    HycoText(
                                        text = if (isSidePanelOpen) "閉じる" else "関連・コメ",
                                        color = Color.White,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }

                        HycoIconButton(
                            onClick = onToggleFullscreen,
                            modifier = Modifier.size(if (isFullscreen) 44.dp else 40.dp)
                        ) {
                            HycoIcon(
                                imageVector = if (isFullscreen) HycoIcons.FullscreenExit else HycoIcons.Fullscreen,
                                contentDescription = if (isFullscreen) "全画面解除" else "全画面表示",
                                tint = Color.White,
                                modifier = Modifier.size(if (isFullscreen) 26.dp else 24.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
