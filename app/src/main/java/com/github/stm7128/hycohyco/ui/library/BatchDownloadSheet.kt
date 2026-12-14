package com.github.stm7128.hycohyco.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.data.download.BatchEnqueueResult
import com.github.stm7128.hycohyco.data.download.filterEnqueueableVideos
import com.github.stm7128.hycohyco.domain.model.DownloadType
import com.github.stm7128.hycohyco.domain.model.DownloadedVideoItem
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoFilterChip
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIconButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoModalBottomSheet
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

@Composable
internal fun BatchDownloadButton(onClick: () -> Unit, enabled: Boolean = true) {
    HycoIconButton(onClick = onClick, enabled = enabled) {
        HycoIcon(HycoIcons.Download, contentDescription = "一括保存")
    }
}

@Composable
internal fun BatchDownloadSheet(
    visible: Boolean,
    videos: List<VideoSummary>,
    existingDownloads: List<DownloadedVideoItem>,
    onDismiss: () -> Unit,
    onDismissFinished: () -> Unit,
    onEnqueue: (DownloadType) -> Unit
) {
    val eligibleCount = remember(videos, existingDownloads) { filterEnqueueableVideos(videos, existingDownloads).size }
    var downloadType by remember(visible) { mutableStateOf(DownloadType.VIDEO_AND_DANMAKU) }
    HycoModalBottomSheet(
        visible = visible,
        onDismissRequest = onDismiss,
        onDismissFinished = onDismissFinished,
        title = "一括保存"
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (eligibleCount == 0) HycoText("すべての対象動画が保存済みです")
            HycoText("保存対象 ${eligibleCount}件 ／ スキップ ${videos.size - eligibleCount}件")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DownloadType.entries.forEach { type ->
                    HycoFilterChip(
                        selected = downloadType == type,
                        onClick = { downloadType = type },
                        label = type.displayName,
                        enabled = eligibleCount > 0
                    )
                }
            }
            HycoButton(
                text = "保存キューに追加",
                onClick = { onEnqueue(downloadType) },
                enabled = eligibleCount > 0,
                modifier = Modifier.align(Alignment.End)
            )
        }
    }
}

internal fun BatchEnqueueResult.actionMessage(): String = buildString {
    if (enqueuedCount > 0) append("${enqueuedCount}件を保存キューに追加しました")
    else append("保存キューへ追加した動画はありません")
    if (skippedCount > 0) append("（スキップ ${skippedCount}件）")
    if (cancelledOrSupersededCount > 0) append("（削除・更新済み ${cancelledOrSupersededCount}件）")
    if (unattemptedCount > 0) append("（未試行 ${unattemptedCount}件）")
    if (failedCount > 0) append("。保存の受付に失敗 ${failedCount}件")
}
