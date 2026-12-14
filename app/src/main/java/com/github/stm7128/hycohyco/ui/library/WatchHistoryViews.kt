package com.github.stm7128.hycohyco.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.model.WatchHistoryItem
import com.github.stm7128.hycohyco.domain.util.DateTimeFormatters
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoAlertDialog
import com.github.stm7128.hycohyco.ui.common.video.VideoCardContextAction
import com.github.stm7128.hycohyco.ui.common.video.VideoItemCard
import com.github.stm7128.hycohyco.ui.player.formatDuration
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIconButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextButton
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/**
 * 視聴履歴一覧表示ビュー
 */
@Composable
fun HistoryListView(
    historyItems: List<WatchHistoryItem>,
    onPlayVideo: (String) -> Unit,
    onDeleteHistory: (String) -> Unit,
    onClearAll: () -> Unit,
    modifier: Modifier = Modifier,
    bottomPadding: Dp = 0.dp,
    selectionState: LibrarySelectionState = LibrarySelectionState(),
    onEnterSelection: (Set<String>, String?) -> Unit = { _, _ -> },
    onToggleSelect: (String, Set<String>) -> Unit = { _, _ -> },
    onToggleSelectAll: (Set<String>) -> Unit = {},
    onPruneSelection: (Set<String>) -> Unit = {},
    onExitSelection: () -> Unit = {},
    onBatchDelete: (List<String>) -> Unit = {},
    onDialogVisibilityChanged: (Boolean) -> Unit = {},
) {
    var showClearDialog by remember { mutableStateOf(false) }
    var pendingBatch by remember { mutableStateOf<BatchConfirmSnapshot<String>?>(null) }
    val visibleKeys = remember(historyItems) { historyItems.map { it.videoId }.toSet() }
    val isSelectionActive = selectionState.isActive && selectionState.scope == LibrarySelectionScope.LOCAL_HISTORY
    val effectiveSelected = remember(selectionState.selectedKeys, visibleKeys) {
        selectionState.selectedKeys.intersect(visibleKeys)
    }
    LaunchedEffect(isSelectionActive, visibleKeys) {
        if (isSelectionActive) onPruneSelection(visibleKeys)
    }
    LaunchedEffect(showClearDialog, pendingBatch != null) {
        onDialogVisibilityChanged(showClearDialog || pendingBatch != null)
    }
    DisposableEffect(Unit) { onDispose { onDialogVisibilityChanged(false) } }

    if (historyItems.isEmpty()) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            HycoText(
                text = "視聴履歴はありません",
                color = HycoTheme.colors.onBackgroundVariant,
                fontSize = 14.sp
            )
        }
    } else {
        Column(modifier = modifier.fillMaxSize()) {
            if (isSelectionActive) {
                LibrarySelectionBar(
                    selectedCount = effectiveSelected.size,
                    totalVisibleCount = visibleKeys.size,
                    onClose = onExitSelection,
                    onToggleSelectAll = { onToggleSelectAll(visibleKeys) },
                    onConfirmAction = {
                        pendingBatch = BatchConfirmSnapshot(
                            scope = LibrarySelectionScope.LOCAL_HISTORY,
                            detailId = null,
                            sessionGeneration = 0L,
                            visibleKeys = visibleKeys,
                            selectedKeys = effectiveSelected,
                            payloadTargets = effectiveSelected.toList(),
                        )
                    },
                    isBusy = selectionState.isBusy,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HycoText("${historyItems.size} 件の履歴", fontSize = 12.sp, color = HycoTheme.colors.onBackgroundVariant)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        HycoTextButton(
                            text = "選択",
                            onClick = { onEnterSelection(visibleKeys, null) },
                        )
                        HycoIconButton(onClick = { showClearDialog = true }) {
                            HycoIcon(
                                imageVector = HycoIcons.DeleteOutline,
                                contentDescription = "全消去",
                                tint = HycoTheme.colors.error,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottomPadding),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(historyItems, key = { it.videoId }) { item ->
                    VideoItemCard(
                        video = item.toVideoSummary(),
                        onClick = { onPlayVideo(item.videoId) },
                        progressFraction = item.progressRatio,
                        progressDurationText = "${formatDuration(item.lastPositionMs)} / ${formatDuration(item.durationMs)}",
                        contextActions = listOf(
                            VideoCardContextAction(
                                id = "select_local_history",
                                label = "選択して削除",
                                onClick = { onEnterSelection(visibleKeys, item.videoId) },
                            ),
                            VideoCardContextAction(
                                id = "delete_local_history",
                                label = "視聴履歴から削除",
                                isDestructive = true,
                                onClick = { onDeleteHistory(item.videoId) }
                            )
                        ),
                        isSelectionMode = isSelectionActive,
                        isSelected = item.videoId in effectiveSelected,
                        onToggleSelect = { onToggleSelect(item.videoId, visibleKeys) },
                    )
                }
            }
        }
    }

    LibraryVerifiedBatchConfirmDialog(
        snapshot = pendingBatch,
        currentScope = if (isSelectionActive) LibrarySelectionScope.LOCAL_HISTORY else selectionState.scope,
        currentDetailId = null,
        currentSessionGeneration = 0L,
        currentVisibleKeys = visibleKeys,
        currentEffectiveSelected = effectiveSelected,
        currentPayloadTargets = effectiveSelected.toList(),
        isBusy = selectionState.isBusy,
        title = "視聴履歴を削除",
        buildMessage = { count, reconfirm -> "選択した ${count} 件の視聴履歴を削除しますか？${formatReconfirmNotice(reconfirm, "削除")}" },
        confirmText = "削除",
        onSnapshotChange = { pendingBatch = it },
        onExecute = { targets, _ -> onBatchDelete(targets) },
    )

    HycoAlertDialog(
        visible = showClearDialog,
        onDismissRequest = { showClearDialog = false },
        title = "視聴履歴を全消去",
        message = "端末内の視聴履歴をすべて削除しますか？この操作は元に戻せません。",
        confirmText = "すべて削除",
        onConfirm = {
            showClearDialog = false
            onClearAll()
        },
        dismissText = "キャンセル",
        isDestructive = true
    )
}

/**
 * 視聴履歴モデルを統一カード用の VideoSummary に変換
 */
fun WatchHistoryItem.toVideoSummary(): VideoSummary {
    val dateText = DateTimeFormatters.formatEpochMillisToDate(lastWatchedAt)

    return VideoSummary(
        contentId = videoId,
        title = title,
        viewCounter = viewCounter,
        commentCounter = commentCounter,
        likeCounter = likeCounter,
        mylistCounter = mylistCounter,
        lengthSeconds = (durationMs / 1000).toInt(),
        thumbnailUrl = thumbnailUrl,
        startTime = dateText,
        ownerName = ownerName
    )
}
