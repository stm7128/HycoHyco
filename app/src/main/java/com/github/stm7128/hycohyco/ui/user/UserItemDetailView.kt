package com.github.stm7128.hycohyco.ui.user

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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.domain.model.VideoSortOrder
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.ui.common.video.CollectionLoadErrorBox
import com.github.stm7128.hycohyco.ui.common.video.CollectionSortErrorBanner
import com.github.stm7128.hycohyco.ui.common.video.VideoItemCard
import com.github.stm7128.hycohyco.ui.common.video.VideoSortBar
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoProgressIndicator
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoHorizontalDivider
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIconButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/**
 * ユーザー詳細シート内でのシリーズまたはマイリストの動画一覧ドリルダウンビュー
 */
@Composable
fun UserItemDetailView(
    title: String,
    subtitle: String,
    videos: List<VideoSummary>,
    isLoading: Boolean,
    onBack: () -> Unit,
    onVideoClick: (String) -> Unit = {},
    onVideoItemClick: ((VideoSummary, List<VideoSummary>) -> Unit)? = null,
    onShareClick: (() -> Unit)? = null,
    selectedSort: VideoSortOrder? = null,
    sortOptions: List<VideoSortOrder> = emptyList(),
    onSortSelected: ((VideoSortOrder) -> Unit)? = null,
    sortEnabled: Boolean = true,
    errorMessage: String? = null,
    onRetry: (() -> Unit)? = null,
    excludedCount: Int = 0,
) {
    val colors = HycoTheme.colors
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            HycoIconButton(onClick = onBack) {
                HycoIcon(
                    imageVector = HycoIcons.ArrowBack,
                    contentDescription = "戻る"
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                HycoText(
                    text = title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                val subtitleWithExcluded = buildString {
                    if (subtitle.isNotBlank()) append(subtitle)
                    if (excludedCount > 0) {
                        if (isNotEmpty()) append(" ")
                        append("（非表示 $excludedCount 件除外）")
                    }
                }
                if (subtitleWithExcluded.isNotBlank()) {
                    HycoText(
                        text = subtitleWithExcluded,
                        fontSize = 12.sp,
                        color = colors.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
            if (onShareClick != null) {
                HycoIconButton(onClick = onShareClick) {
                    HycoIcon(
                        imageVector = HycoIcons.Share,
                        contentDescription = "共有",
                        tint = colors.onSurfaceVariant
                    )
                }
            }
        }
        HycoHorizontalDivider()

        if (videos.isNotEmpty() && selectedSort != null && onSortSelected != null && sortOptions.isNotEmpty()) {
            VideoSortBar(
                selectedSort = selectedSort,
                onSortSelected = onSortSelected,
                sortOptions = sortOptions,
                totalCount = videos.size,
                isWatchLater = false,
                enabled = sortEnabled,
            )
        }
        if (errorMessage != null && videos.isNotEmpty() && onRetry != null) {
            CollectionSortErrorBanner(
                message = errorMessage,
                onRetry = onRetry,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            )
        }

        if (isLoading && videos.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                HycoProgressIndicator(modifier = Modifier.size(36.dp))
            }
        } else if (errorMessage != null && videos.isEmpty() && onRetry != null) {
            CollectionLoadErrorBox(message = errorMessage, onRetry = onRetry)
        } else if (videos.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                HycoText("動画がありません", color = colors.onSurfaceVariant)
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(videos, key = { "${it.contentId}_${it.cloudItemId ?: 0L}" }) { video ->
                    VideoItemCard(
                        video = video,
                        onClick = {
                            if (onVideoItemClick != null) {
                                onVideoItemClick(video, videos)
                            } else {
                                onVideoClick(video.contentId)
                            }
                        }
                    )
                }
            }
        }
    }
}
