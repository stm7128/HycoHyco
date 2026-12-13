package com.github.stm7128.hycohyco.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoCard
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoFilterChip
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoModalBottomSheet
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoProgressIndicator
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextButton
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/**
 * 再生キューの一覧確認・即時スキップ・並び替え・削除・クリアを行うモーダルボトムシート。
 */
@Composable
internal fun PlaybackQueueSheet(
    uiState: PlayerUiState,
    queueActions: PlayerQueueActions,
    modifier: Modifier = Modifier,
) {
    val colors = HycoTheme.colors
    val queue = uiState.playbackQueue
    val currentVideoId = uiState.resolvedCurrentVideoId
    val nav = remember(queue, currentVideoId) {
        resolveQueueNavigation(queue, currentVideoId)
    }

    HycoModalBottomSheet(
        visible = uiState.isQueueSheetVisible,
        title = "再生キュー",
        allowPartialExpand = true,
        onDismissRequest = queueActions.onCloseQueueSheet,
        endAction = if (queue.isNotEmpty()) {
            {
                HycoTextButton(
                    text = "クリア",
                    onClick = queueActions.onClearQueue,
                    contentColor = colors.error,
                )
            }
        } else {
            null
        },
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
        ) {
            QueueHeaderControlBar(
                nav = nav,
                isMetadataLoading = uiState.isQueueMetadataLoading,
                isRepeatOne = uiState.isRepeatOne,
                onPlayPrevious = queueActions.onPlayPreviousInQueue,
                onPlayNext = queueActions.onPlayNextInQueue,
                onRepeatToggle = { queueActions.onRepeatToggle(!uiState.isRepeatOne) },
            )

            Spacer(modifier = Modifier.height(10.dp))

            if (queue.isEmpty()) {
                QueueEmptyPlaceholder()
            } else {
                val listState = rememberLazyListState()
                LaunchedEffect(uiState.isQueueSheetVisible) {
                    if (uiState.isQueueSheetVisible && nav.currentIndex > 0) {
                        listState.scrollToItem(nav.currentIndex)
                    }
                }
                val hasDuplicates = remember(queue) { queue.size != queue.toSet().size }
                val fallbackSummary = uiState.videoDetail?.toVideoSummary()

                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                    contentPadding = PaddingValues(top = 2.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    itemsIndexed(
                        items = queue,
                        key = { index, id -> if (hasDuplicates) "${id}_$index" else id },
                    ) { index, videoId ->
                        val isCurrent = !currentVideoId.isNullOrBlank() && videoId == currentVideoId
                        val summary = uiState.queueVideoSummaries[videoId]
                            ?: fallbackSummary?.takeIf { it.contentId == videoId }
                        PlaybackQueueItemRow(
                            index = index,
                            totalCount = queue.size,
                            videoId = videoId,
                            summary = summary,
                            isCurrent = isCurrent,
                            onPlay = { queueActions.onPlayQueueItem(videoId) },
                            onMoveUp = { queueActions.onMoveQueueItem(index, index - 1) },
                            onMoveDown = { queueActions.onMoveQueueItem(index, index + 1) },
                            onMoveToNext = { queueActions.onMoveQueueItemToNext(index) },
                            onRemove = { queueActions.onRemoveQueueItem(index) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QueueHeaderControlBar(
    nav: QueueNavigationState,
    isMetadataLoading: Boolean,
    isRepeatOne: Boolean,
    onPlayPrevious: () -> Unit,
    onPlayNext: () -> Unit,
    onRepeatToggle: () -> Unit,
) {
    val colors = HycoTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            val summaryText = when {
                nav.totalCount == 0 -> "登録 0 件"
                nav.currentIndex >= 0 && nav.remainingCount > 0 ->
                    "${nav.currentIndex + 1} / ${nav.totalCount} 本目 ・ 残り ${nav.remainingCount} 本"
                nav.currentIndex >= 0 -> "${nav.currentIndex + 1} / ${nav.totalCount} 本目（最後）"
                else -> "全 ${nav.totalCount} 本"
            }
            HycoText(
                text = summaryText,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurfaceVariant,
            )
            if (isMetadataLoading) {
                HycoProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = colors.primary,
                )
            }
        }

        if (nav.totalCount > 0) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HycoButton(
                    text = "前の動画",
                    onClick = onPlayPrevious,
                    enabled = nav.previousVideoId != null,
                    isOutlined = true,
                    modifier = Modifier.weight(1f),
                )
                HycoButton(
                    text = "次の動画",
                    onClick = onPlayNext,
                    enabled = nav.nextVideoId != null,
                    isOutlined = true,
                    modifier = Modifier.weight(1f),
                )
                HycoFilterChip(
                    selected = isRepeatOne,
                    onClick = onRepeatToggle,
                    label = "1曲リピート",
                )
            }
        }
    }
}

@Composable
private fun QueueEmptyPlaceholder() {
    val colors = HycoTheme.colors
    HycoCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp)
            .heightIn(min = 150.dp),
        contentPadding = PaddingValues(20.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            HycoIcon(
                imageVector = HycoIcons.QueueMusic,
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(32.dp),
            )
            HycoText(
                text = "再生キューは空です",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface,
            )
            HycoText(
                text = "動画メニュー（⋮）の「次に再生」や「キューに追加」、またはプレイリスト再生で登録できます。",
                fontSize = 12.sp,
                color = colors.onSurfaceVariant,
            )
        }
    }
}
