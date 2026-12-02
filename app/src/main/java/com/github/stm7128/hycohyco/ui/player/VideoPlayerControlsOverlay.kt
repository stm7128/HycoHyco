package com.github.stm7128.hycohyco.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
) {
    AnimatedVisibility(
        visible = isVisible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier.fillMaxSize(),
    ) {
        Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f))) {
            // 上部ツールバー: 戻る/最小化、自動再生、設定、PiP、コメントトグル
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp)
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
                        HycoIconButton(onClick = onOpenOverviewPanel, modifier = Modifier.size(44.dp)) {
                            HycoIcon(
                                imageVector = HycoIcons.Info,
                                contentDescription = "動画概要",
                                tint = if (isSidePanelOpen && isOverviewPanelActive) HycoTheme.colors.primary else Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    HycoIconButton(onClick = onToggleAutoplay, modifier = Modifier.size(44.dp)) {
                        HycoIcon(
                            imageVector = HycoIcons.Autorenew,
                            contentDescription = if (isAutoplayEnabled) "自動再生 ON" else "自動再生 OFF",
                            tint = if (isAutoplayEnabled) Color.White else Color.White.copy(alpha = 0.4f),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    HycoIconButton(onClick = onOpenSettings, modifier = Modifier.size(44.dp)) {
                        HycoIcon(HycoIcons.Settings, contentDescription = "再生設定", tint = Color.White, modifier = Modifier.size(22.dp))
                    }
                    HycoIconButton(onClick = onEnterPip, modifier = Modifier.size(44.dp)) {
                        HycoIcon(HycoIcons.PictureInPictureAlt, contentDescription = "PiP", tint = Color.White, modifier = Modifier.size(22.dp))
                    }
                    HycoIconButton(onClick = onToggleDanmaku, modifier = Modifier.size(44.dp)) {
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

            // 下部: シークバー、再生時間、全画面切り替え
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp)
                    .align(Alignment.BottomCenter),
            ) {
                val displayPos = previewPositionMs ?: currentPositionMs
                HycoVideoSeekBar(
                    currentPositionMs = currentPositionMs,
                    durationMs = durationMs,
                    bufferedPositionMs = bufferedPositionMs,
                    onSeekTo = onSeekTo,
                    onPreviewPositionMs = onPreviewPositionMs,
                    heatmapDensity = heatmapDensity,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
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

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (isFullscreen) {
                            HycoSurface(
                                onClick = onToggleSidePanel,
                                shape = RoundedCornerShape(50),
                                color = if (isSidePanelOpen) HycoTheme.colors.primary else Color.White.copy(alpha = 0.16f),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    HycoIcon(
                                        imageVector = HycoIcons.ViewSidebar,
                                        contentDescription = if (isSidePanelOpen) "サイドパネルを閉じる" else "関連動画・コメントを開く",
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    HycoText(
                                        text = if (isSidePanelOpen) "閉じる" else "関連・コメ",
                                        color = Color.White,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }

                        HycoIconButton(onClick = onToggleFullscreen, modifier = Modifier.size(36.dp)) {
                            HycoIcon(
                                imageVector = if (isFullscreen) HycoIcons.FullscreenExit else HycoIcons.Fullscreen,
                                contentDescription = if (isFullscreen) "全画面解除" else "全画面表示",
                                tint = Color.White,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
