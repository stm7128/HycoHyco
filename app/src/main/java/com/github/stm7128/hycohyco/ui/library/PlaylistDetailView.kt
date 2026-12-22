package com.github.stm7128.hycohyco.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.domain.model.PlaylistVideoItem
import com.github.stm7128.hycohyco.domain.model.VideoSortOrder
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.model.applySort
import com.github.stm7128.hycohyco.domain.util.DateTimeFormatters
import com.github.stm7128.hycohyco.ui.common.HycoAsyncImage
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoAnimatedOverlaySlot
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoCard
import com.github.stm7128.hycohyco.ui.common.video.VideoCardContextAction
import com.github.stm7128.hycohyco.ui.common.video.VideoItemCard
import com.github.stm7128.hycohyco.ui.common.video.VideoSortBar
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIconButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextButton
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/**
 * ローカルプレイリスト詳細（動画一覧 & 連続再生）画面
 */
@Composable
fun PlaylistDetailView(
    playlistTitle: String,
    videos: List<PlaylistVideoItem>,
    onBack: () -> Unit,
    onPlayAll: (List<String>) -> Unit,
    onPlayShuffle: () -> Unit,
    onPlayItem: (List<String>, Int) -> Unit,
    onRemoveItem: (String) -> Unit,
    onRenamePlaylist: (String) -> Unit,
    onMoveItem: (Int, Int) -> Unit,
    modifier: Modifier = Modifier,
    onBatchDownload: (() -> Unit)? = null,
    bottomPadding: Dp = 0.dp,
    playlistId: String = "",
    selectionState: LibrarySelectionState = LibrarySelectionState(),
    onEnterSelection: (Set<String>, String?) -> Unit = { _, _ -> },
    onToggleSelect: (String, Set<String>) -> Unit = { _, _ -> },
    onToggleSelectAll: (Set<String>) -> Unit = {},
    onPruneSelection: (Set<String>) -> Unit = {},
    onExitSelection: () -> Unit = {},
    onBatchRemove: (List<String>) -> Unit = {},
    onDialogVisibilityChanged: (Boolean) -> Unit = {},
    externalReorderMode: Boolean = false,
    onReorderModeChanged: (Boolean) -> Unit = {},
) {
    var selectedSort by remember { mutableStateOf(VideoSortOrder.ADDED_AT_DESC) }
    val isReorderMode = externalReorderMode
    var isRenaming by remember(playlistId) { mutableStateOf(false) }
    var pendingBatch by remember(playlistId) { mutableStateOf<BatchConfirmSnapshot<String>?>(null) }

    val summaryList = remember(videos) { videos.map { it.toVideoSummary() } }
    val sortedSummaries = remember(summaryList, selectedSort) { summaryList.applySort(selectedSort) }
    val displayedVideoIds = remember(sortedSummaries) { sortedSummaries.map { it.contentId } }
    val visibleKeys = remember(displayedVideoIds) { displayedVideoIds.toSet() }
    val isSelectionActive = selectionState.isActive &&
        selectionState.scope == LibrarySelectionScope.LOCAL_PLAYLIST_DETAIL &&
        selectionState.detailId == playlistId
    val effectiveSelected = remember(selectionState.selectedKeys, visibleKeys) {
        selectionState.selectedKeys.intersect(visibleKeys)
    }
    LaunchedEffect(isSelectionActive, visibleKeys) { if (isSelectionActive) onPruneSelection(visibleKeys) }
    LaunchedEffect(isSelectionActive) { if (isSelectionActive) onReorderModeChanged(false) }
    LaunchedEffect(isRenaming, pendingBatch != null) { onDialogVisibilityChanged(isRenaming || pendingBatch != null) }
    DisposableEffect(Unit) { onDispose { onDialogVisibilityChanged(false); onReorderModeChanged(false) } }

    Column(modifier = modifier.fillMaxSize()) {
        if (isSelectionActive) {
            LibrarySelectionBar(
                selectedCount = effectiveSelected.size,
                totalVisibleCount = visibleKeys.size,
                onClose = onExitSelection,
                onToggleSelectAll = { onToggleSelectAll(visibleKeys) },
                onConfirmAction = {
                    val targets = effectiveSelected.toList()
                    pendingBatch = BatchConfirmSnapshot(
                        scope = LibrarySelectionScope.LOCAL_PLAYLIST_DETAIL,
                        detailId = playlistId,
                        sessionGeneration = 0L,
                        visibleKeys = visibleKeys,
                        selectedKeys = effectiveSelected,
                        payloadTargets = targets,
                    )
                },
                isBusy = selectionState.isBusy,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            )
        } else {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                HycoIconButton(onClick = { if (isReorderMode) onReorderModeChanged(false) else onBack() }) {
                    HycoIcon(HycoIcons.ArrowBack, contentDescription = "戻る", tint = HycoTheme.colors.onBackground)
                }
                Spacer(modifier = Modifier.width(6.dp))
                Column(modifier = Modifier.weight(1f)) {
                    HycoText(playlistTitle, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = HycoTheme.colors.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    HycoText("${videos.size} 件の動画", fontSize = 12.sp, color = HycoTheme.colors.onBackgroundVariant)
                }
                if (!isReorderMode && videos.isNotEmpty()) HycoTextButton(text = "選択", onClick = { onEnterSelection(visibleKeys, null) })
                HycoIconButton(onClick = { isRenaming = true }) { HycoIcon(HycoIcons.Edit, contentDescription = "名前を変更") }
                if (onBatchDownload != null && !isReorderMode && videos.isNotEmpty()) BatchDownloadButton(onBatchDownload)
                HycoIconButton(onClick = { onReorderModeChanged(!isReorderMode) }, enabled = isReorderMode || videos.size > 1) {
                    HycoIcon(if (isReorderMode) HycoIcons.Check else HycoIcons.SwapVert, contentDescription = if (isReorderMode) "並び替えを完了" else "手動で並び替え")
                }
            }
        }

        if (!isReorderMode && !isSelectionActive && videos.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                HycoButton(text = "▶ 全曲再生", onClick = { onPlayAll(displayedVideoIds) }, modifier = Modifier.weight(1f))
                HycoButton(text = "🔀 シャッフル", onClick = onPlayShuffle, modifier = Modifier.weight(1f))
            }

            // ソートバー (公式マイリスト準拠の全項目ソート)
            VideoSortBar(
                selectedSort = selectedSort,
                onSortSelected = { selectedSort = it },
                sortOptions = VideoSortOrder.MYLIST_SORT_ORDERS,
                totalCount = sortedSummaries.size,
                isWatchLater = false
            )
        }

        if (videos.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                HycoText(
                    text = "このプレイリストにはまだ動画がありません",
                    color = HycoTheme.colors.onBackgroundVariant,
                    fontSize = 13.sp
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = bottomPadding)
            ) {
                if (isReorderMode) {
                    itemsIndexed(videos, key = { _, video -> video.videoId }) { index, video ->
                        PlaylistReorderRow(
                            video = video,
                            canMoveUp = index > 0,
                            canMoveDown = index < videos.lastIndex,
                            onMoveUp = { onMoveItem(index, index - 1) },
                            onMoveDown = { onMoveItem(index, index + 1) }
                        )
                    }
                } else itemsIndexed(sortedSummaries, key = { _, video -> video.contentId }) { displayIndex, video ->
                    VideoItemCard(
                        video = video,
                        onClick = { onPlayItem(displayedVideoIds, displayIndex) },
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        contextActions = listOf(
                            VideoCardContextAction(
                                id = "select_playlist_item",
                                label = "選択して削除",
                                onClick = { onEnterSelection(visibleKeys, video.contentId) },
                            ),
                            VideoCardContextAction(
                                id = "remove_playlist_item",
                                label = "プレイリストから削除",
                                isDestructive = true,
                                onClick = { onRemoveItem(video.contentId) }
                            )
                        ),
                        isSelectionMode = isSelectionActive,
                        isSelected = video.contentId in effectiveSelected,
                        onToggleSelect = { onToggleSelect(video.contentId, visibleKeys) },
                    )
                }
            }
        }
    }

    LibraryVerifiedBatchConfirmDialog(
        snapshot = pendingBatch,
        currentScope = if (isSelectionActive) LibrarySelectionScope.LOCAL_PLAYLIST_DETAIL else selectionState.scope,
        currentDetailId = playlistId,
        currentSessionGeneration = 0L,
        currentVisibleKeys = visibleKeys,
        currentEffectiveSelected = effectiveSelected,
        currentPayloadTargets = effectiveSelected.toList(),
        isBusy = selectionState.isBusy,
        title = "プレイリストから削除",
        buildMessage = { count, reconfirm -> "選択した ${count} 件の動画を削除しますか？${formatReconfirmNotice(reconfirm, "削除")}" },
        confirmText = "削除",
        onSnapshotChange = { pendingBatch = it },
        onExecute = { targets, _ -> onBatchRemove(targets) },
    )

    HycoAnimatedOverlaySlot(targetState = playlistTitle.takeIf { isRenaming }) { visible, title, onDismissFinished ->
        PlaylistRenameDialog(
            visible = visible,
            initialTitle = title,
            onDismiss = { isRenaming = false },
            onDismissFinished = onDismissFinished,
            onConfirm = {
                isRenaming = false
                onRenamePlaylist(it)
            }
        )
    }
}

@Composable
private fun PlaylistReorderRow(
    video: PlaylistVideoItem,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit
) {
    HycoCard(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            HycoAsyncImage(video.thumbnailUrl, contentDescription = null, modifier = Modifier.size(80.dp, 45.dp).clip(RoundedCornerShape(6.dp)))
            HycoText(video.title, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
            HycoIconButton(onClick = onMoveUp, enabled = canMoveUp) {
                HycoIcon(HycoIcons.KeyboardArrowUp, contentDescription = "上へ移動")
            }
            HycoIconButton(onClick = onMoveDown, enabled = canMoveDown) {
                HycoIcon(HycoIcons.KeyboardArrowDown, contentDescription = "下へ移動")
            }
        }
    }
}

/**
 * プレイリスト動画モデルを統一カード用の VideoSummary に変換
 */
fun PlaylistVideoItem.toVideoSummary(): VideoSummary {
    val dateText = DateTimeFormatters.formatEpochMillisToDate(addedAt)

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

/**
 * 画面表示中のソート順に応じた連続再生用動画 ID 列を算出する（保存済み順は変更しない）
 */
fun resolveDisplayedPlaylistVideoIds(
    videos: List<PlaylistVideoItem>,
    sortOrder: VideoSortOrder,
): List<String> = videos.map { it.toVideoSummary() }.applySort(sortOrder).map { it.contentId }
