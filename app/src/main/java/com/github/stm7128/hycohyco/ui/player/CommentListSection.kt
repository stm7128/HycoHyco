package com.github.stm7128.hycohyco.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.domain.model.CommentItem
import com.github.stm7128.hycohyco.domain.model.CommentNgConfig
import com.github.stm7128.hycohyco.domain.model.CommentNgFilter
import com.github.stm7128.hycohyco.player.danmaku.DanmakuDisplaySettings
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoAnimatedOverlaySlot
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoCard
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoSlider
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoSwitch
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoHorizontalDivider
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoSurface
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

private const val AUTO_SCROLL_THROTTLE_MS = 1000L

/**
 * 現在の再生位置に対応するコメントインデックスから自動追従先の先頭アイテム番号を算出する。
 */
internal fun resolveCommentAutoScrollTargetIndex(currentIndex: Int, totalCount: Int): Int? =
    if (currentIndex in 0 until totalCount) (currentIndex - 1).coerceAtLeast(0) else null

/**
 * 展開プレイヤー下部に配置するコメント一覧および弾幕・NG設定セクション
 *
 * 動画時間への自動スクロール追従（オートスクロール）および ON/OFF トグルに対応。
 */
@Composable
fun CommentListSection(
    comments: List<CommentItem>,
    isLoading: Boolean,
    danmakuSettings: DanmakuDisplaySettings,
    ngConfig: CommentNgConfig,
    onSeekTo: (Long) -> Unit,
    onUpdateAlpha: (Float) -> Unit,
    onUpdateNgConfig: (CommentNgConfig) -> Unit,
    textColor: Color,
    secondaryColor: Color,
    modifier: Modifier = Modifier,
    currentPositionMs: Long = 0L,
    isPlaying: Boolean = false,
    onAddNgUserId: (String) -> Unit = {},
    onAddNgWord: (String) -> Unit = {},
    onDeleteComment: (CommentItem) -> Unit = {},
    onToggleNicoru: (CommentItem) -> Unit = {},
    maxHeight: androidx.compose.ui.unit.Dp? = 280.dp,
    onUpdateDanmakuSettings: (DanmakuDisplaySettings) -> Unit = { onUpdateAlpha(it.alpha) },
    pastLogDateLabel: String? = null,
    onLoadPastComments: (Long, String) -> Unit = { _, _ -> },
    onResetToLatestComments: () -> Unit = {},
) {
    var isSettingsExpanded by remember { mutableStateOf(false) }
    var selectedCommentForNg by remember { mutableStateOf<CommentItem?>(null) }
    var commentToDelete by remember { mutableStateOf<CommentItem?>(null) }

    // NG フィルター適用済みコメント一覧 (M-04)
    val filteredComments = remember(comments, ngConfig) {
        CommentNgFilter.filter(comments, ngConfig)
    }

    // 自動スクロール（動画時間追従）状態
    var isAutoScrollEnabled by remember { mutableStateOf(true) }
    var isUserScrollingPaused by remember { mutableStateOf(false) }
    var lastAutoScrolledTarget by remember { mutableIntStateOf(-1) }

    val listState = rememberLazyListState()
    val isDragged by listState.interactionSource.collectIsDraggedAsState()

    // ユーザーが手動スクロールした場合は一時停止
    LaunchedEffect(isDragged) {
        if (isDragged) {
            isUserScrollingPaused = true
            lastAutoScrolledTarget = -1
        }
    }

    // 動画や過去ログが切り替わったら追従状態をリセット
    LaunchedEffect(comments.firstOrNull()?.id, pastLogDateLabel) {
        lastAutoScrolledTarget = -1
        isUserScrollingPaused = false
    }

    // 現在の再生時間に対応する最新のコメントインデックス
    val currentIndex = remember(filteredComments, currentPositionMs) {
        filteredComments.indexOfLast { it.vposMs <= currentPositionMs }
    }
    val latestCurrentIndex by rememberUpdatedState(currentIndex)
    val latestCommentCount by rememberUpdatedState(filteredComments.size)

    // 自動スクロール追従実行 (rememberUpdatedState により再生進行に連続追従し、再生中は 1 秒間隔で更新)
    LaunchedEffect(
        isAutoScrollEnabled,
        isUserScrollingPaused,
        isPlaying,
        if (!isPlaying) currentIndex else 0
    ) {
        if (!isAutoScrollEnabled || isUserScrollingPaused) return@LaunchedEffect
        while (isActive) {
            val targetIndex = resolveCommentAutoScrollTargetIndex(latestCurrentIndex, latestCommentCount)
            if (targetIndex != null && targetIndex != lastAutoScrolledTarget && targetIndex != listState.firstVisibleItemIndex) {
                lastAutoScrolledTarget = targetIndex
                listState.animateScrollToItem(targetIndex)
            }
            if (!isPlaying) break
            delay(AUTO_SCROLL_THROTTLE_MS)
        }
    }

    HycoCard(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // ヘッダー（件数・自動追従トグル・設定展開）
            var showPastLogDialog by remember { mutableStateOf(false) }

            CommentListHeader(
                commentCount = filteredComments.size,
                isLoading = isLoading,
                isSettingsExpanded = isSettingsExpanded,
                isAutoScrollEnabled = isAutoScrollEnabled,
                onToggleSettings = { isSettingsExpanded = !isSettingsExpanded },
                onToggleAutoScroll = {
                    isAutoScrollEnabled = !isAutoScrollEnabled
                    if (isAutoScrollEnabled) {
                        isUserScrollingPaused = false
                        lastAutoScrolledTarget = -1
                    }
                },
                textColor = textColor,
                secondaryColor = secondaryColor,
                isPastLogActive = pastLogDateLabel != null,
                onOpenPastLogPicker = { showPastLogDialog = true }
            )

            // 過去ログ表示中バナー
            if (pastLogDateLabel != null) {
                PastLogActiveBanner(
                    dateLabel = pastLogDateLabel,
                    onResetToLatest = onResetToLatestComments
                )
            }

            PastCommentDatePickerDialog(
                visible = showPastLogDialog,
                onDateSelected = { ts, label ->
                    showPastLogDialog = false
                    onLoadPastComments(ts, label)
                },
                onDismiss = { showPastLogDialog = false }
            )

            // 展開時: 弾幕・NG設定パネル
            AnimatedVisibility(visible = isSettingsExpanded) {
                DanmakuSettingsPanel(
                    danmakuSettings = danmakuSettings,
                    ngConfig = ngConfig,
                    onUpdateDanmakuSettings = onUpdateDanmakuSettings,
                    onUpdateNgConfig = onUpdateNgConfig,
                    textColor = textColor,
                    secondaryColor = secondaryColor
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // コメントリスト & 追従復帰ボタン
            if (filteredComments.isEmpty() && !isLoading) {
                HycoText(
                    text = "コメントがありません",
                    color = secondaryColor,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (maxHeight != null) Modifier.heightIn(max = maxHeight) else Modifier.fillMaxHeight())
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        itemsIndexed(filteredComments, key = { _, comment -> comment.id }) { index, comment ->
                            CommentRowItem(
                                comment = comment,
                                onSeekTo = onSeekTo,
                                onLongClick = { selectedCommentForNg = comment },
                                onDeleteClick = { commentToDelete = comment },
                                onToggleNicoru = onToggleNicoru,
                                textColor = textColor,
                                secondaryColor = secondaryColor,
                                isCurrentPlaying = (index == currentIndex)
                            )
                            HycoHorizontalDivider(
                                color = secondaryColor.copy(alpha = 0.1f),
                                thickness = 0.5.dp
                            )
                        }
                    }

                    // 手動スクロール中の一時停止時: 「↓ 再生位置へ追従」復帰ピル
                    androidx.compose.animation.AnimatedVisibility(
                        visible = isAutoScrollEnabled && isUserScrollingPaused && currentIndex >= 0,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 8.dp)
                    ) {
                        HycoSurface(
                            shape = RoundedCornerShape(16.dp),
                            color = HycoTheme.colors.primary,
                            shadowElevation = 4.dp,
                            modifier = Modifier.clickable {
                                lastAutoScrolledTarget = -1
                                isUserScrollingPaused = false
                            }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                HycoIcon(
                                    imageVector = HycoIcons.ArrowDownward,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                HycoText(
                                    text = "再生位置へ追従",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // コメント長押し時の NG 登録ボトムシート
    HycoAnimatedOverlaySlot(targetState = selectedCommentForNg) { visible, comment, onDismissFinished ->
        CommentNgSheet(
            visible = visible,
            comment = comment,
            onDismiss = { selectedCommentForNg = null },
            onAddNgUserId = onAddNgUserId,
            onAddNgWord = onAddNgWord,
            onDismissFinished = onDismissFinished,
        )
    }

    // 自コメント削除確認ダイアログ
    HycoAnimatedOverlaySlot(targetState = commentToDelete) { visible, comment, onDismissFinished ->
        CommentDeleteDialog(
            visible = visible,
            comment = comment,
            onDismissRequest = { commentToDelete = null },
            onConfirmDelete = onDeleteComment,
            onDismissFinished = onDismissFinished,
        )
    }
}
