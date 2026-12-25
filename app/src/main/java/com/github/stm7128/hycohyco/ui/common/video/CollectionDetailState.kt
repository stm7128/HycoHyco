package com.github.stm7128.hycohyco.ui.common.video

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.domain.model.CollectionMetadata
import com.github.stm7128.hycohyco.domain.model.LoadedVideoCollection
import com.github.stm7128.hycohyco.domain.model.VideoCollectionTarget
import com.github.stm7128.hycohyco.domain.model.VideoSortOrder
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.repository.CloudLibraryRepository
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoSurface
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * マイリスト詳細・シリーズ詳細・投稿者詳細ドリルダウンで共用するコレクション表示状態管理。
 */
class CollectionDetailState(
    private val repo: CloudLibraryRepository,
    private val coroutineScope: CoroutineScope,
    private val accountSessionTracker: AccountSessionTracker? = null,
) {
    var target by mutableStateOf<VideoCollectionTarget?>(null)
        private set
    var collection by mutableStateOf<LoadedVideoCollection?>(null)
        private set
    var videos by mutableStateOf<List<VideoSummary>>(emptyList())
        private set
    var selectedSort by mutableStateOf(VideoSortOrder.ADDED_AT_DESC)
        private set
    var availableSortOrders by mutableStateOf(VideoSortOrder.MYLIST_SORT_ORDERS)
        private set
    var isLoading by mutableStateOf(false)
        private set
    var isSorting by mutableStateOf(false)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set
    var excludedCount by mutableIntStateOf(0)
        private set
    var hasLoadedSuccessfully by mutableStateOf(false)
        private set

    val mylistMetadata: CollectionMetadata.Mylist?
        get() = collection?.metadata as? CollectionMetadata.Mylist

    val seriesMetadata: CollectionMetadata.Series?
        get() = collection?.metadata as? CollectionMetadata.Series

    private var activeJob: Job? = null
    private var requestId = 0
    private var lastRequestedSort: VideoSortOrder? = null
    private var allowSortSelection = true

    fun open(
        newTarget: VideoCollectionTarget,
        initialSort: VideoSortOrder? = null,
        defaultSortOptions: List<VideoSortOrder> = VideoSortOrder.MYLIST_SORT_ORDERS,
        displayInitialSort: VideoSortOrder = initialSort ?: defaultSortOptions.firstOrNull() ?: VideoSortOrder.ADDED_AT_DESC,
    ) {
        reset(defaultSort = displayInitialSort, defaultSortOptions = defaultSortOptions)
        allowSortSelection = defaultSortOptions.isNotEmpty()
        target = newTarget
        lastRequestedSort = initialSort
        launchLoad(requestTarget = newTarget, sortOrder = initialSort, isSortRequest = false)
    }

    fun changeSort(sortOrder: VideoSortOrder) {
        val currentTarget = target ?: return
        if (!hasLoadedSuccessfully && isLoading) return
        if (!isLoading && !isSorting && sortOrder == selectedSort && errorMessage == null) return
        if ((isLoading || isSorting) && sortOrder == lastRequestedSort) return
        lastRequestedSort = sortOrder
        launchLoad(requestTarget = currentTarget, sortOrder = sortOrder, isSortRequest = hasLoadedSuccessfully)
    }

    fun retry() {
        val currentTarget = target ?: return
        if (isLoading || isSorting) return
        launchLoad(requestTarget = currentTarget, sortOrder = lastRequestedSort, isSortRequest = hasLoadedSuccessfully)
    }

    fun reset(
        defaultSort: VideoSortOrder = VideoSortOrder.ADDED_AT_DESC,
        defaultSortOptions: List<VideoSortOrder> = VideoSortOrder.MYLIST_SORT_ORDERS,
    ) {
        activeJob?.cancel()
        activeJob = null
        requestId++
        target = null
        collection = null
        videos = emptyList()
        selectedSort = defaultSort
        availableSortOrders = defaultSortOptions
        isLoading = false
        isSorting = false
        errorMessage = null
        excludedCount = 0
        hasLoadedSuccessfully = false
        lastRequestedSort = null
    }

    fun dispose() = reset()

    private fun launchLoad(
        requestTarget: VideoCollectionTarget,
        sortOrder: VideoSortOrder?,
        isSortRequest: Boolean,
    ) {
        val currentRequestId = ++requestId
        activeJob?.cancel()
        val guard = accountSessionTracker?.currentGuard()
        if (isSortRequest) {
            isSorting = true
            isLoading = false
        } else {
            isLoading = true
            isSorting = false
        }
        errorMessage = null

        activeJob = coroutineScope.launch {
            try {
                repo.getVideoCollection(
                    target = requestTarget,
                    sortOrder = sortOrder,
                    expectedSession = guard,
                ).fold(
                    onSuccess = { loaded ->
                        if (currentRequestId != requestId || target != requestTarget) return@fold
                        collection = loaded
                        videos = loaded.videos
                        selectedSort = loaded.appliedSortOrder
                        availableSortOrders = if (allowSortSelection) loaded.availableSortOrders else emptyList()
                        excludedCount = loaded.excludedCount
                        errorMessage = null
                        hasLoadedSuccessfully = true
                        lastRequestedSort = loaded.appliedSortOrder
                    },
                    onFailure = { err ->
                        if (err is CancellationException) throw err
                        if (currentRequestId != requestId || target != requestTarget) return@fold
                        if (!hasLoadedSuccessfully) {
                            videos = emptyList()
                        }
                        errorMessage = err.localizedMessage ?: "一覧の取得に失敗しました"
                    },
                )
            } finally {
                if (currentRequestId == requestId) {
                    isLoading = false
                    isSorting = false
                }
            }
        }
    }
}

@Composable
fun rememberCollectionDetailState(
    repo: CloudLibraryRepository,
    visible: Boolean,
    target: VideoCollectionTarget?,
    initialSort: VideoSortOrder?,
    availableSortOrders: List<VideoSortOrder>,
    accountSessionTracker: AccountSessionTracker? = null,
): CollectionDetailState {
    val coroutineScope = rememberCoroutineScope()
    val sessionGeneration = accountSessionTracker?.state?.collectAsStateWithLifecycle()?.value?.generation ?: 0L
    val state = remember(repo, accountSessionTracker) {
        CollectionDetailState(
            repo = repo,
            coroutineScope = coroutineScope,
            accountSessionTracker = accountSessionTracker,
        )
    }

    LaunchedEffect(target, visible, sessionGeneration) {
        if (visible && target != null) {
            state.open(
                newTarget = target,
                initialSort = initialSort,
                defaultSortOptions = availableSortOrders,
            )
        } else {
            state.reset(
                defaultSort = initialSort ?: availableSortOrders.firstOrNull() ?: VideoSortOrder.ADDED_AT_DESC,
                defaultSortOptions = availableSortOrders,
            )
        }
    }

    DisposableEffect(state) {
        onDispose { state.dispose() }
    }

    return state
}

/** 既存一覧を保持したまま並び替え失敗を案内するバナー。 */
@Composable
fun CollectionSortErrorBanner(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    HycoSurface(
        shape = RoundedCornerShape(12.dp),
        color = HycoTheme.colors.surfaceContainer,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            HycoText(
                text = message,
                color = HycoTheme.colors.error,
                fontSize = 12.sp,
                modifier = Modifier.weight(1f),
            )
            HycoButton(onClick = onRetry) {
                HycoText("再試行", fontSize = 12.sp)
            }
        }
    }
}

/** 一覧が空のときの全画面エラー・再試行表示。 */
@Composable
fun CollectionLoadErrorBox(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 16.dp),
        ) {
            HycoText(text = message, color = HycoTheme.colors.error, fontSize = 14.sp)
            HycoButton(onClick = onRetry) {
                HycoIcon(HycoIcons.Refresh, contentDescription = null)
                Spacer(modifier = Modifier.width(4.dp))
                HycoText("再試行")
            }
        }
    }
}
