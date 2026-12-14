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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.domain.model.CloudMylist
import com.github.stm7128.hycohyco.domain.model.VideoSortOrder
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.model.applySort
import com.github.stm7128.hycohyco.ui.common.HycoShareUtils
import com.github.stm7128.hycohyco.ui.common.HycoUrlShareSheet
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoAlertDialog
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoProgressIndicator
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoPullToRefreshBox
import com.github.stm7128.hycohyco.ui.common.video.VideoCardContextAction
import com.github.stm7128.hycohyco.ui.common.video.VideoItemCard
import com.github.stm7128.hycohyco.ui.common.video.VideoSortBar
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIconButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextButton
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/**
 * 公式マイリスト詳細（マイリスト内動画一覧）画面
 */
@Composable
fun CloudMylistDetailView(
    mylist: CloudMylist,
    videos: List<VideoSummary>,
    isLoading: Boolean,
    onBackClick: () -> Unit,
    onVideoClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    onVideoClickWithQueue: ((VideoSummary, List<VideoSummary>) -> Unit)? = null,
    onDeleteVideo: ((String) -> Unit)? = null,
    onRefresh: () -> Unit = {},
    onEditMylist: ((String, String, Boolean) -> Unit)? = null,
    onDeleteMylist: (() -> Unit)? = null,
    onBatchDownload: (() -> Unit)? = null,
    errorMessage: String? = null,
    bottomPadding: Dp = 0.dp,
    isOwnedMylist: Boolean = false,
    selectionState: LibrarySelectionState = LibrarySelectionState(),
    onEnterSelection: (Set<String>, String?) -> Unit = { _, _ -> },
    onToggleSelect: (String, Set<String>) -> Unit = { _, _ -> },
    onToggleSelectAll: (Set<String>) -> Unit = {},
    onPruneSelection: (Set<String>) -> Unit = {},
    onExitSelection: () -> Unit = {},
    onIssueConfirmToken: () -> Long = { 0L },
    onCancelConfirmToken: () -> Unit = {},
    onBatchDeleteItems: (Long, List<Long>) -> Unit = { _, _ -> },
    onDialogVisibilityChanged: (Boolean) -> Unit = {},
    sessionGeneration: Long = 0L,
) {
    val colors = HycoTheme.colors
    var showShareSheet by remember { mutableStateOf(false) }
    var isEditing by remember(mylist.id) { mutableStateOf(false) }
    var isConfirmingDelete by remember(mylist.id) { mutableStateOf(false) }
    var pendingBatch by remember(mylist.id) { mutableStateOf<BatchConfirmSnapshot<Long>?>(null) }
    val visibleKeys = remember(videos, isOwnedMylist) {
        if (!isOwnedMylist) emptySet() else videos.mapNotNull { it.cloudItemId?.takeIf { id -> id > 0L }?.toString() }.toSet()
    }
    val isSelectionActive = isOwnedMylist && selectionState.isActive &&
        selectionState.scope == LibrarySelectionScope.CLOUD_MYLIST_DETAIL &&
        selectionState.detailId == mylist.id.toString()
    val effectiveSelected = remember(selectionState.selectedKeys, visibleKeys) {
        selectionState.selectedKeys.intersect(visibleKeys)
    }
    val currentPayloadIds = remember(effectiveSelected) {
        effectiveSelected.mapNotNull { it.toLongOrNull() }.filter { it > 0L }
    }
    LaunchedEffect(isSelectionActive, visibleKeys) { if (isSelectionActive) onPruneSelection(visibleKeys) }
    LaunchedEffect(isEditing, isConfirmingDelete, pendingBatch != null) {
        onDialogVisibilityChanged(isEditing || isConfirmingDelete || pendingBatch != null)
    }
    DisposableEffect(Unit) { onDispose { onDialogVisibilityChanged(false) } }

    Column(modifier = modifier.fillMaxSize()) {
        if (isSelectionActive) {
            LibrarySelectionBar(
                selectedCount = effectiveSelected.size,
                totalVisibleCount = visibleKeys.size,
                onClose = onExitSelection,
                onToggleSelectAll = { onToggleSelectAll(visibleKeys) },
                onConfirmAction = {
                    if (currentPayloadIds.isNotEmpty()) {
                        pendingBatch = BatchConfirmSnapshot(
                            scope = LibrarySelectionScope.CLOUD_MYLIST_DETAIL,
                            detailId = mylist.id.toString(),
                            sessionGeneration = sessionGeneration,
                            visibleKeys = visibleKeys,
                            selectedKeys = effectiveSelected,
                            payloadTargets = currentPayloadIds,
                            confirmToken = onIssueConfirmToken(),
                        )
                    }
                },
                isBusy = selectionState.isBusy,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            )
        } else {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                HycoIconButton(onClick = onBackClick) { HycoIcon(HycoIcons.ArrowBack, contentDescription = "戻る") }
                HycoText(mylist.name, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (visibleKeys.isNotEmpty()) HycoTextButton(text = "選択", onClick = { onEnterSelection(visibleKeys, null) })
                if (onEditMylist != null) HycoIconButton(onClick = { isEditing = true }, enabled = !isLoading) { HycoIcon(HycoIcons.Edit, contentDescription = "マイリストを編集") }
                if (onDeleteMylist != null) HycoIconButton(onClick = { isConfirmingDelete = true }, enabled = !isLoading) { HycoIcon(HycoIcons.DeleteOutline, contentDescription = "マイリストを削除", tint = colors.error) }
                if (onBatchDownload != null && videos.isNotEmpty()) BatchDownloadButton(onBatchDownload, enabled = !isLoading)
                HycoIconButton(onClick = { showShareSheet = true }) { HycoIcon(HycoIcons.Share, contentDescription = "共有", tint = colors.onSurfaceVariant) }
            }
        }

        if (isLoading && videos.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                HycoProgressIndicator(modifier = Modifier.size(36.dp))
            }
        } else if (videos.isEmpty() && errorMessage != null) {
            CloudEmptyErrorState(
                errorMessage = errorMessage,
                isRefreshing = isLoading,
                onRetry = onRefresh,
                modifier = Modifier.fillMaxWidth().weight(1f)
            )
        } else if (videos.isEmpty()) {
            HycoPullToRefreshBox(
                isRefreshing = isLoading,
                onRefresh = onRefresh,
                modifier = Modifier.fillMaxWidth().weight(1f)
            ) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    item {
                        HycoText(
                            text = "マイリストに動画はありません",
                            color = colors.onSurfaceVariant,
                            fontSize = 14.sp
                        )
                    }
                }
            }
        } else {
            var selectedSort by remember { mutableStateOf(VideoSortOrder.ADDED_AT_DESC) }
            val sortedVideos = remember(videos, selectedSort) {
                videos.applySort(selectedSort)
            }

            if (errorMessage != null) {
                CloudInlineErrorBanner(errorMessage = errorMessage, onRetry = onRefresh)
            }
            VideoSortBar(
                selectedSort = selectedSort,
                onSortSelected = { selectedSort = it },
                sortOptions = VideoSortOrder.MYLIST_SORT_ORDERS,
                totalCount = videos.size,
                isWatchLater = false
            )

            HycoPullToRefreshBox(
                isRefreshing = isLoading,
                onRefresh = onRefresh,
                modifier = Modifier.fillMaxWidth().weight(1f)
            ) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = bottomPadding)
                ) {
                    items(sortedVideos, key = { "${it.contentId}_${it.cloudItemId ?: 0L}" }) { video ->
                        val itemKey = if (isOwnedMylist) video.cloudItemId?.takeIf { it > 0L }?.toString() else null
                        VideoItemCard(
                            video = video,
                            onClick = {
                                if (onVideoClickWithQueue != null) onVideoClickWithQueue(video, sortedVideos) else onVideoClick(video.contentId)
                            },
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            contextActions = buildList {
                                if (itemKey != null) add(VideoCardContextAction("select_mylist_item", "選択して削除", onClick = { onEnterSelection(visibleKeys, itemKey) }))
                                if (isOwnedMylist) {
                                    onDeleteVideo?.let { onDelete ->
                                        add(VideoCardContextAction("delete_mylist_item", "マイリストから削除", isDestructive = true, onClick = { onDelete(itemKey.orEmpty()) }))
                                    }
                                }
                            },
                            isSelectionMode = isSelectionActive,
                            isSelected = itemKey != null && itemKey in effectiveSelected,
                            onToggleSelect = if (itemKey != null) ({ onToggleSelect(itemKey, visibleKeys) }) else null,
                        )
                    }
                }
            }
        }
    }

    LibraryVerifiedBatchConfirmDialog(
        snapshot = pendingBatch,
        currentScope = if (isSelectionActive) LibrarySelectionScope.CLOUD_MYLIST_DETAIL else selectionState.scope,
        currentDetailId = mylist.id.toString(),
        currentSessionGeneration = sessionGeneration,
        currentVisibleKeys = visibleKeys,
        currentEffectiveSelected = effectiveSelected,
        currentPayloadTargets = currentPayloadIds,
        isBusy = selectionState.isBusy,
        title = "マイリストから削除",
        buildMessage = { count, reconfirm -> "選択した ${count} 件の動画を削除しますか？${formatReconfirmNotice(reconfirm, "削除")}" },
        confirmText = "削除",
        onSnapshotChange = { pendingBatch = it },
        onCancelConfirmToken = onCancelConfirmToken,
        onExecute = { ids, token -> if (token != null) onBatchDeleteItems(token, ids) },
    )

    if (onEditMylist != null) {
        MylistEditorDialog(isEditing, mylist, onDismiss = { isEditing = false }) { name, description, isPublic ->
            isEditing = false
            onEditMylist(name, description, isPublic)
        }
    }
    if (onDeleteMylist != null) {
        HycoAlertDialog(
            visible = isConfirmingDelete,
            title = "マイリストを削除",
            message = "「${mylist.name}」を削除しますか？",
            confirmText = "削除",
            dismissText = "キャンセル",
            isDestructive = true,
            onDismissRequest = { isConfirmingDelete = false },
            onConfirm = {
                isConfirmingDelete = false
                onDeleteMylist()
            }
        )
    }
    HycoUrlShareSheet(
        visible = showShareSheet,
        headerTitle = "マイリストを共有",
        title = mylist.name,
        url = HycoShareUtils.mylistUrl(mylist.id),
        rawId = mylist.id.toString(),
        idLabel = "マイリストID",
        onDismissRequest = { showShareSheet = false }
    )
}
