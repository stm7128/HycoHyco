package com.github.stm7128.hycohyco.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.common.HycoAsyncImage
import com.github.stm7128.hycohyco.ui.common.video.LocalVideoItemActionDispatcher
import com.github.stm7128.hycohyco.ui.common.video.VideoItemActionRequest
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoProgressIndicator
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoPullToRefreshBox
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextButton
import com.github.stm7128.hycohyco.ui.designsystem.components.hycoBounceClick
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIconButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoSurface
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/**
 * ホーム画面の「ショート」タブ用 9:16 縦型2列グリッドフィード
 */
@Composable
fun HomeShortsFeedView(
    videos: List<VideoSummary>,
    isLoading: Boolean,
    errorMessage: String?,
    onRefresh: () -> Unit,
    onOpenShort: (videoId: String, queue: List<VideoSummary>) -> Unit,
    modifier: Modifier = Modifier,
    bottomPadding: Dp = 0.dp
) {
    val colors = HycoTheme.colors

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            HycoText(
                text = "おすすめのニコニコショート",
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = colors.onBackground
            )
            HomeRefreshButton(
                isLoading = isLoading,
                onClick = onRefresh
            )
        }

        HycoPullToRefreshBox(
            isRefreshing = isLoading,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxWidth().weight(1f)
        ) {
            when {
                isLoading && videos.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        HycoProgressIndicator(modifier = Modifier.size(36.dp))
                    }
                }
                errorMessage != null && videos.isEmpty() -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        item {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                HycoText(errorMessage, color = colors.error, fontSize = 13.sp)
                                Spacer(modifier = Modifier.height(8.dp))
                                HycoTextButton(text = "再読み込み", onClick = onRefresh)
                            }
                        }
                    }
                }
                videos.isEmpty() -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        item {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                HycoText(
                                    text = "ショート動画がありません",
                                    color = colors.onBackgroundVariant,
                                    fontSize = 14.sp
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                HycoTextButton(text = "再読み込み", onClick = onRefresh)
                            }
                        }
                    }
                }
                else -> {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = 12.dp,
                            end = 12.dp,
                            top = 8.dp,
                            bottom = 8.dp + bottomPadding
                        ),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(videos, key = { it.contentId }) { video ->
                            HomeShortGridCard(
                                video = video,
                                onClick = { onOpenShort(video.contentId, videos) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeShortGridCard(
    video: VideoSummary,
    onClick: () -> Unit
) {
    val actionDispatcher = LocalVideoItemActionDispatcher.current
    val openMenu: (() -> Unit)? = actionDispatcher?.let { dispatcher ->
        { dispatcher.open(VideoItemActionRequest(video = video)) }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(9f / 16f)
            .clip(RoundedCornerShape(14.dp))
            .background(Color.Black)
            .hycoBounceClick(onClick = onClick, onLongClick = openMenu)
    ) {
        HycoAsyncImage(
            url = video.shortThumbnailUrl.ifBlank { video.thumbnailUrl },
            contentDescription = video.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Transparent, Color.Black.copy(alpha = 0.82f))
                    )
                )
        )

        HycoSurface(
            color = Color.Black.copy(alpha = 0.58f),
            shape = RoundedCornerShape(6.dp),
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(8.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                HycoIcon(
                    imageVector = HycoIcons.PlayArrow,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(12.dp)
                )
                HycoText(
                    text = video.formattedViewCount,
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        if (openMenu != null) {
            HycoIconButton(
                onClick = openMenu,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f))
            ) {
                HycoIcon(
                    imageVector = HycoIcons.MoreVert,
                    contentDescription = "動画メニュー",
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(10.dp)
        ) {
            HycoText(
                text = video.title,
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 17.sp
            )
            if (video.ownerName.isNotBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                HycoText(
                    text = video.ownerName,
                    color = Color.White.copy(alpha = 0.8f),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
