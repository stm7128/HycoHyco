package com.github.stm7128.hycohyco.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.input.TextFieldState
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.stm7128.hycohyco.domain.model.CommentFork
import com.github.stm7128.hycohyco.domain.model.CommentItem
import com.github.stm7128.hycohyco.domain.model.CommentListFilter
import com.github.stm7128.hycohyco.domain.model.CommentListFilterOption
import com.github.stm7128.hycohyco.domain.model.CommentNgConfig
import com.github.stm7128.hycohyco.domain.model.CommentNgFilter
import com.github.stm7128.hycohyco.domain.model.canAutoScrollComments
import com.github.stm7128.hycohyco.domain.model.resolveCurrentPlayingCommentId
import com.github.stm7128.hycohyco.player.danmaku.DanmakuDisplaySettings
import com.github.stm7128.hycohyco.player.model.PlaybackState
import com.github.stm7128.hycohyco.player.model.currentPositionMs
import com.github.stm7128.hycohyco.player.model.isPlaying
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoCard
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoHorizontalDivider
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive

private const val AUTO_SCROLL_THROTTLE_MS = 1000L

/**
 * 現在の再生位置に対応するコメントインデックスから自動追従先の先頭アイテム番号を算出する。
 */
internal fun resolveCommentAutoScrollTargetIndex(currentIndex: Int, totalCount: Int): Int? =
    if (currentIndex in 0 until totalCount) (currentIndex - 1).coerceAtLeast(0) else null

/**
 * 通常画面と全画面で共用するコメント一覧および弾幕・NG 設定。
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
    playbackStateFlow: StateFlow<PlaybackState>? = null,
    highlightPeaks: List<DanmakuHighlightPeak> = emptyList(),
    videoId: String? = null,
) {
    val livePlaybackState = playbackStateFlow?.collectAsStateWithLifecycle()?.value
    val effectivePositionMs = livePlaybackState?.currentPositionMs ?: currentPositionMs
    val effectiveIsPlaying = livePlaybackState?.isPlaying ?: isPlaying
    var isSettingsExpanded by remember { mutableStateOf(false) }
    var selectedCommentForNg by remember { mutableStateOf<CommentItem?>(null) }
    var commentToDelete by remember { mutableStateOf<CommentItem?>(null) }

    var showPastLogDialog by remember { mutableStateOf(false) }
    var isSearchExpanded by remember { mutableStateOf(false) }
    var selection by remember { mutableStateOf(CommentListFilterOption()) }
    val searchText = remember { TextFieldState() }
    val query = searchText.text.toString()
    val ngFilteredComments = remember(comments, ngConfig) { CommentNgFilter.filter(comments, ngConfig) }
    val hasOwnerComments = remember(ngFilteredComments) {
        ngFilteredComments.any { it.fork == CommentFork.OWNER }
    }
    val filterOption = remember(selection, query, hasOwnerComments) {
        selection.copy(
            searchQuery = query,
            onlyOwnerComments = selection.onlyOwnerComments && hasOwnerComments,
        )
    }
    LaunchedEffect(hasOwnerComments) {
        if (!hasOwnerComments && selection.onlyOwnerComments) {
            selection = selection.copy(onlyOwnerComments = false)
        }
    }
    val displayComments = remember(ngFilteredComments, filterOption) {
        CommentListFilter.apply(ngFilteredComments, filterOption)
    }
    val canFollow = canAutoScrollComments(filterOption)
    LaunchedEffect(videoId) {
        if (videoId != null) {
            selection = CommentListFilterOption()
            searchText.edit { replace(0, length, "") }
            isSearchExpanded = false
        }
    }
    val isLoadingNewComments = videoId == null && isLoading && comments.isEmpty() && pastLogDateLabel == null
    LaunchedEffect(isLoadingNewComments) {
        if (isLoadingNewComments) {
            selection = CommentListFilterOption()
            searchText.edit { replace(0, length, "") }
            isSearchExpanded = false
        }
    }

    var isAutoScrollEnabled by remember { mutableStateOf(true) }
    var isUserScrollingPaused by remember { mutableStateOf(false) }
    var lastAutoScrolledTarget by remember { mutableIntStateOf(-1) }

    val listState = rememberLazyListState()
    val isDragged by listState.interactionSource.collectIsDraggedAsState()

    LaunchedEffect(isDragged, canFollow) {
        if (isDragged && canFollow) {
            isUserScrollingPaused = true
            lastAutoScrolledTarget = -1
        }
    }

    LaunchedEffect(comments.firstOrNull()?.id, pastLogDateLabel, canFollow) {
        lastAutoScrolledTarget = -1
        isUserScrollingPaused = false
    }

    val currentPlayingId = remember(displayComments, effectivePositionMs, filterOption) {
        resolveCurrentPlayingCommentId(displayComments, effectivePositionMs, filterOption)
    }
    val indicesById = remember(displayComments) {
        buildMap { displayComments.forEachIndexed { index, item -> put(item.id, index) } }
    }
    val currentIndex = currentPlayingId?.let(indicesById::get) ?: -1
    val latestCurrentIndex by rememberUpdatedState(currentIndex)
    val latestCommentCount by rememberUpdatedState(displayComments.size)

    LaunchedEffect(
        canFollow,
        isAutoScrollEnabled,
        isUserScrollingPaused,
        effectiveIsPlaying,
        if (!effectiveIsPlaying) currentIndex else 0
    ) {
        if (!canFollow || !isAutoScrollEnabled || isUserScrollingPaused) return@LaunchedEffect
        while (isActive) {
            val targetIndex = resolveCommentAutoScrollTargetIndex(latestCurrentIndex, latestCommentCount)
            if (targetIndex != null && targetIndex != lastAutoScrolledTarget && targetIndex != listState.firstVisibleItemIndex) {
                lastAutoScrolledTarget = targetIndex
                listState.animateScrollToItem(targetIndex)
            }
            if (!effectiveIsPlaying) break
            delay(AUTO_SCROLL_THROTTLE_MS)
        }
    }

    HycoCard(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth()) {
            CommentListHeader(
                commentCount = displayComments.size,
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
                onOpenPastLogPicker = { showPastLogDialog = true },
                canFollow = canFollow,
                isSearchActive = isSearchExpanded || filterOption.searchQuery.isNotEmpty(),
                onToggleSearch = { isSearchExpanded = !isSearchExpanded }
            )
            CommentListFilterBar(selection, searchText, isSearchExpanded, { selection = it }, textColor, secondaryColor, hasOwnerComments)
            CommentListHighlightRow(highlightPeaks, onSeekTo, textColor, secondaryColor)
            CommentListPastLogBanner(pastLogDateLabel, onResetToLatestComments)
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

            if (displayComments.isEmpty() && !isLoading) {
                if (filterOption.isFilteringOrSorting) {
                    CommentListEmptyResult(secondaryColor) {
                        selection = CommentListFilterOption()
                        searchText.edit { replace(0, length, "") }
                    }
                } else {
                    HycoText("コメントがありません", color = secondaryColor, fontSize = 13.sp, modifier = Modifier.padding(vertical = 12.dp))
                }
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
                        items(displayComments, key = { it.id }) { comment ->
                            CommentRowItem(
                                comment = comment,
                                onSeekTo = onSeekTo,
                                onLongClick = { selectedCommentForNg = comment },
                                onDeleteClick = { commentToDelete = comment },
                                onToggleNicoru = onToggleNicoru,
                                textColor = textColor,
                                secondaryColor = secondaryColor,
                                isCurrentPlaying = comment.id == currentPlayingId
                            )
                            HycoHorizontalDivider(
                                color = secondaryColor.copy(alpha = 0.1f),
                                thickness = 0.5.dp
                            )
                        }
                    }

                    CommentListFollowPill(
                        visible = canFollow && isAutoScrollEnabled && isUserScrollingPaused && currentIndex >= 0,
                        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp)
                    ) {
                        lastAutoScrolledTarget = -1
                        isUserScrollingPaused = false
                    }
                }
            }
        }
    }

    CommentListDialogs(
        showPastLogDialog = showPastLogDialog,
        selectedCommentForNg = selectedCommentForNg,
        commentToDelete = commentToDelete,
        onDismissPastLog = { showPastLogDialog = false },
        onLoadPastComments = onLoadPastComments,
        onDismissNg = { selectedCommentForNg = null },
        onAddNgUserId = onAddNgUserId,
        onAddNgWord = onAddNgWord,
        onDismissDelete = { commentToDelete = null },
        onDeleteComment = onDeleteComment
    )
}
