package com.github.stm7128.hycohyco.ui.library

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.domain.model.CloudMylist
import com.github.stm7128.hycohyco.domain.model.CloudMylistAccessScope
import com.github.stm7128.hycohyco.domain.model.CollectionMetadata
import com.github.stm7128.hycohyco.domain.model.VideoCollectionTarget
import com.github.stm7128.hycohyco.domain.model.VideoSortOrder
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.repository.CloudLibraryRepository
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import com.github.stm7128.hycohyco.ui.common.HycoShareUtils
import com.github.stm7128.hycohyco.ui.common.HycoUrlShareSheet
import com.github.stm7128.hycohyco.ui.common.video.VideoItemCard
import com.github.stm7128.hycohyco.ui.common.video.VideoSortBar
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoModalBottomSheet
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoProgressIndicator
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIconButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/**
 * URL/ディープリンク/概要欄から直接指定されたマイリストを単体表示するボトムシート
 */
@Composable
fun MylistDetailSheet(
    visible: Boolean,
    mylistId: Long,
    onDismissRequest: () -> Unit,
    onVideoClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    onVideoClickWithQueue: ((VideoSummary, List<VideoSummary>) -> Unit)? = null,
    onDismissFinished: () -> Unit = {},
    repo: CloudLibraryRepository = koinInject(),
    accountSessionTracker: AccountSessionTracker = koinInject(),
) {
    val colors = HycoTheme.colors
    val coroutineScope = rememberCoroutineScope()
    val sessionState by accountSessionTracker.state.collectAsState()

    var isLoading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var mylist by remember { mutableStateOf<CloudMylist?>(null) }
    var isShareAllowed by remember { mutableStateOf(false) }
    var rawVideos by remember { mutableStateOf<List<VideoSummary>>(emptyList()) }
    var selectedSort by remember { mutableStateOf(VideoSortOrder.ADDED_AT_DESC) }
    var showShareSheet by remember { mutableStateOf(false) }
    var loadJob by remember { mutableStateOf<Job?>(null) }
    var requestId by remember { mutableIntStateOf(0) }

    fun loadMylist(sortOrder: VideoSortOrder? = selectedSort) {
        val guard = accountSessionTracker.currentGuard()
        val currentRequestId = ++requestId
        loadJob?.cancel()
        loadJob = coroutineScope.launch {
            isLoading = true
            errorMessage = null
            repo.getVideoCollection(
                target = VideoCollectionTarget.Mylist(mylistId, CloudMylistAccessScope.UNKNOWN_OWNER),
                sortOrder = sortOrder,
                expectedSession = guard,
            ).fold(
                onSuccess = { loaded ->
                    if (currentRequestId != requestId) return@fold
                    val meta = loaded.metadata as? CollectionMetadata.Mylist
                    mylist = meta?.mylist
                    isShareAllowed = meta?.let { it.isPublicKnown && it.mylist.isPublic } == true
                    rawVideos = loaded.videos
                    selectedSort = loaded.appliedSortOrder
                    isLoading = false
                },
                onFailure = { err ->
                    if (currentRequestId != requestId) return@fold
                    errorMessage = err.localizedMessage ?: "マイリストの取得に失敗しました"
                    isLoading = false
                }
            )
        }
    }

    LaunchedEffect(mylistId, visible, sessionState.generation) {
        loadJob?.cancel()
        requestId++
        showShareSheet = false
        mylist = null
        isShareAllowed = false
        rawVideos = emptyList()
        errorMessage = null
        selectedSort = VideoSortOrder.ADDED_AT_DESC
        if (visible) {
            loadMylist(sortOrder = null)
        } else {
            isLoading = false
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            loadJob?.cancel()
            requestId++
        }
    }

    val displayVideos = rawVideos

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
            // ヘッダー行 (タイトル、ID/件数、共有ボタン、閉じるボタン)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    HycoText(
                        text = mylist?.name ?: "マイリスト #$mylistId",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    HycoText(
                        text = "mylist/$mylistId • 全 ${rawVideos.size} 件",
                        fontSize = 12.sp,
                        color = colors.onSurfaceVariant
                    )
                }

                if (isShareAllowed) {
                    HycoIconButton(onClick = { showShareSheet = true }) {
                        HycoIcon(
                            imageVector = HycoIcons.Share,
                            contentDescription = "共有",
                            tint = colors.onSurfaceVariant
                        )
                    }
                }

                HycoIconButton(onClick = onDismissRequest) {
                    HycoIcon(
                        imageVector = HycoIcons.Close,
                        contentDescription = "閉じる",
                        tint = colors.onSurfaceVariant
                    )
                }
            }

            // マイリスト説明文
            val description = mylist?.description.orEmpty().trim()
            if (description.isNotBlank()) {
                HycoText(
                    text = description,
                    fontSize = 13.sp,
                    color = colors.onSurfaceVariant,
                    lineHeight = 18.sp,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
            }

            // ソートバー
            if (rawVideos.isNotEmpty()) {
                VideoSortBar(
                    selectedSort = selectedSort,
                    onSortSelected = { sort ->
                        if (sort != selectedSort && !isLoading) {
                            selectedSort = sort
                            loadMylist(sortOrder = sort)
                        }
                    },
                    sortOptions = VideoSortOrder.MYLIST_SORT_ORDERS,
                    totalCount = rawVideos.size,
                    isWatchLater = false,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
            }

            // コンテンツエリア
            when {
                isLoading && rawVideos.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        HycoProgressIndicator(modifier = Modifier.size(36.dp))
                    }
                }

                errorMessage != null && rawVideos.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            HycoText(text = errorMessage ?: "読み込みに失敗しました", color = colors.error, fontSize = 14.sp)
                            HycoButton(onClick = { loadMylist() }) {
                                HycoIcon(HycoIcons.Refresh, contentDescription = null)
                                Spacer(modifier = Modifier.width(4.dp))
                                HycoText("再試行")
                            }
                        }
                    }
                }

                displayVideos.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        HycoText(text = "マイリストに動画が登録されていません", color = colors.onSurfaceVariant, fontSize = 14.sp)
                    }
                }

                else -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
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
        headerTitle = "マイリストを共有",
        title = mylist?.name ?: "マイリスト #$mylistId",
        url = HycoShareUtils.mylistUrl(mylistId),
        rawId = mylistId.toString(),
        idLabel = "マイリストID",
        onDismissRequest = { showShareSheet = false }
    )
}
