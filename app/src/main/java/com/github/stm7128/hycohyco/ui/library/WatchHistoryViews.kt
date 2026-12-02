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
import com.github.stm7128.hycohyco.ui.common.video.VideoItemCard
import com.github.stm7128.hycohyco.ui.player.formatDuration
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIconButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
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
    bottomPadding: Dp = 0.dp
) {
    var showClearDialog by remember { mutableStateOf(false) }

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
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                HycoText("${historyItems.size} 件の履歴", fontSize = 12.sp, color = HycoTheme.colors.onBackgroundVariant)
                HycoIconButton(onClick = { showClearDialog = true }, modifier = Modifier.size(32.dp)) {
                    HycoIcon(
                        imageVector = HycoIcons.DeleteOutline,
                        contentDescription = "全消去",
                        tint = HycoTheme.colors.error,
                        modifier = Modifier.size(18.dp)
                    )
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
                        trailingAction = {
                            HycoIconButton(
                                onClick = { onDeleteHistory(item.videoId) },
                                modifier = Modifier.size(36.dp)
                            ) {
                                HycoIcon(
                                    imageVector = HycoIcons.DeleteOutline,
                                    contentDescription = "削除",
                                    tint = HycoTheme.colors.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    )
                }
            }
        }
    }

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
