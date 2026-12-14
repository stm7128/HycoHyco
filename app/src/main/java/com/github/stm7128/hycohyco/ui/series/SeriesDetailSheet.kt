package com.github.stm7128.hycohyco.ui.series

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.domain.model.VideoCollectionTarget
import com.github.stm7128.hycohyco.domain.model.VideoSortOrder
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.repository.CloudLibraryRepository
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import com.github.stm7128.hycohyco.ui.common.HycoShareUtils
import com.github.stm7128.hycohyco.ui.common.HycoUrlShareSheet
import com.github.stm7128.hycohyco.ui.common.video.CollectionLoadErrorBox
import com.github.stm7128.hycohyco.ui.common.video.CollectionSortErrorBanner
import com.github.stm7128.hycohyco.ui.common.video.VideoItemCard
import com.github.stm7128.hycohyco.ui.common.video.VideoSortBar
import com.github.stm7128.hycohyco.ui.common.video.rememberCollectionDetailState
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIconButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoModalBottomSheet
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoProgressIndicator
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons
import org.koin.compose.koinInject

/**
 * URL/ディープリンク/検索バー/概要欄から直接指定されたシリーズを単体表示するボトムシート
 */
@Composable
fun SeriesDetailSheet(
    visible: Boolean,
    seriesId: Long,
    onDismissRequest: () -> Unit,
    onVideoClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    onVideoClickWithQueue: ((VideoSummary, List<VideoSummary>) -> Unit)? = null,
    onDismissFinished: () -> Unit = {},
    repo: CloudLibraryRepository = koinInject(),
    accountSessionTracker: AccountSessionTracker = koinInject(),
) {
    val colors = HycoTheme.colors
    val target = remember(seriesId) { VideoCollectionTarget.Series(seriesId) }
    val state = rememberCollectionDetailState(
        repo = repo,
        visible = visible,
        target = target,
        initialSort = VideoSortOrder.REGISTERED_AT_ASC,
        availableSortOrders = VideoSortOrder.SERIES_SORT_ORDERS,
        accountSessionTracker = accountSessionTracker,
    )
    var showShareSheet by remember { mutableStateOf(false) }

    LaunchedEffect(seriesId, visible) {
        showShareSheet = false
    }

    val series = state.seriesMetadata?.series
    val displayVideos = state.videos

    HycoModalBottomSheet(
        visible = visible,
        onDismissRequest = onDismissRequest,
        onDismissFinished = onDismissFinished,
        allowPartialExpand = true,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    HycoText(
                        text = series?.title ?: "シリーズ #$seriesId",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val excludedNote = if (state.excludedCount > 0) "（非表示 ${state.excludedCount} 本除外）" else ""
                    HycoText(
                        text = "series/$seriesId • 全 ${displayVideos.size} 本$excludedNote",
                        fontSize = 12.sp,
                        color = colors.onSurfaceVariant
                    )
                }

                HycoIconButton(onClick = { showShareSheet = true }) {
                    HycoIcon(
                        imageVector = HycoIcons.Share,
                        contentDescription = "共有",
                        tint = colors.onSurfaceVariant
                    )
                }

                HycoIconButton(onClick = onDismissRequest) {
                    HycoIcon(
                        imageVector = HycoIcons.Close,
                        contentDescription = "閉じる",
                        tint = colors.onSurfaceVariant
                    )
                }
            }

            val description = series?.description.orEmpty().trim()
            if (description.isNotBlank()) {
                HycoText(
                    text = description,
                    fontSize = 13.sp,
                    color = colors.onSurfaceVariant,
                    lineHeight = 18.sp,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
            }

            if (displayVideos.isNotEmpty()) {
                VideoSortBar(
                    selectedSort = state.selectedSort,
                    onSortSelected = { state.changeSort(it) },
                    sortOptions = state.availableSortOrders,
                    totalCount = displayVideos.size,
                    isWatchLater = false,
                    enabled = !state.isLoading && !state.isSorting,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
            }

            val errorMessage = state.errorMessage
            if (errorMessage != null && displayVideos.isNotEmpty()) {
                CollectionSortErrorBanner(
                    message = errorMessage,
                    onRetry = { state.retry() },
                    modifier = Modifier.padding(bottom = 8.dp)
                )
            }

            when {
                state.isLoading && displayVideos.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        HycoProgressIndicator(modifier = Modifier.size(36.dp))
                    }
                }

                errorMessage != null && displayVideos.isEmpty() -> {
                    CollectionLoadErrorBox(
                        message = errorMessage,
                        onRetry = { state.retry() },
                        modifier = Modifier.fillMaxWidth().weight(1f)
                    )
                }

                displayVideos.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        HycoText("シリーズに動画が登録されていません", color = colors.onSurfaceVariant, fontSize = 14.sp)
                    }
                }

                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(displayVideos, key = { "${it.contentId}_${it.cloudItemId ?: 0L}" }) { video ->
                            VideoItemCard(
                                video = video,
                                onClick = {
                                    onDismissRequest()
                                    if (onVideoClickWithQueue != null) {
                                        onVideoClickWithQueue(video, displayVideos)
                                    } else {
                                        onVideoClick(video.contentId)
                                    }
                                }
                            )
                        }
                        item { Spacer(modifier = Modifier.height(16.dp)) }
                    }
                }
            }
        }
    }

    HycoUrlShareSheet(
        visible = showShareSheet,
        headerTitle = "シリーズを共有",
        title = series?.title ?: "シリーズ #$seriesId",
        url = HycoShareUtils.seriesUrl(seriesId),
        rawId = seriesId.toString(),
        idLabel = "シリーズID",
        onDismissRequest = { showShareSheet = false }
    )
}
