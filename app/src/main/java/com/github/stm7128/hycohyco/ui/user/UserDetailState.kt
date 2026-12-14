package com.github.stm7128.hycohyco.ui.user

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
import com.github.stm7128.hycohyco.domain.model.CloudMylist
import com.github.stm7128.hycohyco.domain.model.CloudMylistAccessScope
import com.github.stm7128.hycohyco.domain.model.OwnerProfile
import com.github.stm7128.hycohyco.domain.model.UserSeries
import com.github.stm7128.hycohyco.domain.model.VideoCollectionTarget
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.repository.AuthRepository
import com.github.stm7128.hycohyco.domain.repository.CloudLibraryRepository
import com.github.stm7128.hycohyco.domain.repository.InteractionRepository
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private const val USER_VIDEO_PAGE_SIZE = 25
private const val USER_RELATION_PAGE_SIZE = 100

/**
 * ユーザー詳細画面の状態管理・ページネーションホルダー
 */
class UserDetailState(
    val userId: Long,
    internal val repo: CloudLibraryRepository,
    internal val coroutineScope: CoroutineScope,
    internal val interactionRepository: InteractionRepository? = null,
    internal val authRepository: AuthRepository? = null,
    internal val accountSessionTracker: AccountSessionTracker? = null,
) {
    val videoPaging = UserVideoPagingState(
        pageSize = USER_VIDEO_PAGE_SIZE,
        scope = coroutineScope,
        fetchPage = { page, sortOrder -> repo.getOwnerVideos(userId, page = page, sortOrder = sortOrder) },
    )
    val shortPaging = UserVideoPagingState(
        pageSize = USER_VIDEO_PAGE_SIZE,
        scope = coroutineScope,
        fetchPage = { page, sortOrder -> repo.getOwnerShorts(userId, page = page, sortOrder = sortOrder) },
    )

    var profile by mutableStateOf<OwnerProfile?>(null)
    val videos: List<VideoSummary> get() = videoPaging.videos
    val shorts: List<VideoSummary> get() = shortPaging.videos
    val videosTotalCount: Int? get() = videoPaging.totalCount
    val shortsTotalCount: Int? get() = shortPaging.totalCount
    var onFollowChanged: ((Long, Boolean) -> Unit)? = null
    var isFollowed by mutableStateOf(false)
    var isFollowSubmitting by mutableStateOf(false)
    var isSelfUser by mutableStateOf(false)
    var followFeedbackMessage by mutableStateOf<String?>(null)
    var seriesList by mutableStateOf<List<UserSeries>>(emptyList())
    var mylists by mutableStateOf<List<CloudMylist>>(emptyList())
    var followees by mutableStateOf<List<OwnerProfile>>(emptyList())
    var followers by mutableStateOf<List<OwnerProfile>>(emptyList())
    var isLoading by mutableStateOf(true)

    // ドリルダウン表示
    var selectedSeries by mutableStateOf<UserSeries?>(null)
    var selectedMylist by mutableStateOf<CloudMylist?>(null)
    var detailVideos by mutableStateOf<List<VideoSummary>>(emptyList())
    var isDetailLoading by mutableStateOf(false)

    // ページネーション状態（動画・ショートは各 PagingState へ委譲）
    val hasMoreVideos: Boolean get() = videoPaging.hasMore
    val isLoadingMoreVideos: Boolean get() = videoPaging.isLoadingMore
    val hasMoreShorts: Boolean get() = shortPaging.hasMore
    val isLoadingMoreShorts: Boolean get() = shortPaging.isLoadingMore

    var followeesPage by mutableIntStateOf(1)
    var hasMoreFollowees by mutableStateOf(true)
    var isLoadingMoreFollowees by mutableStateOf(false)

    var followersPage by mutableIntStateOf(1)
    var hasMoreFollowers by mutableStateOf(true)
    var isLoadingMoreFollowers by mutableStateOf(false)

    private var detailJob: Job? = null
    private var initialLoadJob: Job? = null
    private var followeesJob: Job? = null
    private var followersJob: Job? = null
    private var isFolloweesLoaded = false
    private var isFollowersLoaded = false

    fun loadInitial() {
        if (userId <= 0L) return
        initialLoadJob?.cancel()
        followeesJob?.cancel()
        followersJob?.cancel()
        clearDrillDown()
        followees = emptyList()
        followers = emptyList()
        followeesPage = 1
        followersPage = 1
        hasMoreFollowees = true
        hasMoreFollowers = true
        isFolloweesLoaded = false
        isFollowersLoaded = false
        videoPaging.reset()
        shortPaging.reset()

        videoPaging.loadInitial()
        shortPaging.loadInitial()

        val guard = accountSessionTracker?.currentGuard()
        initialLoadJob = coroutineScope.launch {
            isLoading = true
            isFollowed = false
            followFeedbackMessage = null
            try {
                executeInitialUserDetailLoad(expectedSession = guard)
            } finally {
                isLoading = false
            }
        }
    }

    /** ドリルダウン中の通信を止め、選択状態と詳細一覧を初期化する。 */
    fun clearDrillDown() {
        detailJob?.cancel()
        detailJob = null
        selectedSeries = null
        selectedMylist = null
        detailVideos = emptyList()
        isDetailLoading = false
    }

    /** シート終了・ユーザー切替・セッション交代時に進行中通信と状態を破棄する。 */
    fun dispose() {
        initialLoadJob?.cancel()
        initialLoadJob = null
        followeesJob?.cancel()
        followeesJob = null
        followersJob?.cancel()
        followersJob = null
        clearDrillDown()
        videoPaging.reset()
        shortPaging.reset()
        profile = null
        seriesList = emptyList()
        mylists = emptyList()
        followees = emptyList()
        followers = emptyList()
        isFollowed = false
        isFollowSubmitting = false
        isSelfUser = false
        followFeedbackMessage = null
        isLoading = false
    }

    /** フォロー中タブ選択時の遅延ロード */
    fun ensureFolloweesLoaded() {
        if (isFolloweesLoaded || isLoadingMoreFollowees) return
        isFolloweesLoaded = true
        isLoadingMoreFollowees = true
        followeesJob?.cancel()
        followeesJob = coroutineScope.launch {
            try {
                repo.getFollowingUsers(userId, page = 1).fold(
                    onSuccess = {
                        followees = it
                        hasMoreFollowees = it.size >= USER_RELATION_PAGE_SIZE
                    },
                    onFailure = { hasMoreFollowees = false }
                )
            } finally {
                isLoadingMoreFollowees = false
            }
        }
    }

    /** フォロワータブ選択時の遅延ロード */
    fun ensureFollowersLoaded() {
        if (isFollowersLoaded || isLoadingMoreFollowers) return
        isFollowersLoaded = true
        isLoadingMoreFollowers = true
        followersJob?.cancel()
        followersJob = coroutineScope.launch {
            try {
                repo.getFollowers(userId, page = 1).fold(
                    onSuccess = {
                        followers = it
                        hasMoreFollowers = it.size >= USER_RELATION_PAGE_SIZE
                    },
                    onFailure = { hasMoreFollowers = false }
                )
            } finally {
                isLoadingMoreFollowers = false
            }
        }
    }

    fun loadMoreVideos() = videoPaging.loadMore(auto = true)

    /** 投稿者ショート一覧の追加ページを読み込む */
    fun loadMoreShorts() = shortPaging.loadMore(auto = true)

    fun loadMoreFollowees() = loadNextUserDetailPage(
        currentItems = followees,
        currentPage = followeesPage,
        pageSize = USER_RELATION_PAGE_SIZE,
        isLoadingMore = isLoadingMoreFollowees,
        hasMore = hasMoreFollowees,
        setLoadingMore = { isLoadingMoreFollowees = it },
        setHasMore = { hasMoreFollowees = it },
        keySelector = { it.id },
        fetchPage = { page -> repo.getFollowingUsers(userId, page = page) },
        onAppended = { merged, nextPage -> followees = merged; followeesPage = nextPage }
    )

    fun loadMoreFollowers() = loadNextUserDetailPage(
        currentItems = followers,
        currentPage = followersPage,
        pageSize = USER_RELATION_PAGE_SIZE,
        isLoadingMore = isLoadingMoreFollowers,
        hasMore = hasMoreFollowers,
        setLoadingMore = { isLoadingMoreFollowers = it },
        setHasMore = { hasMoreFollowers = it },
        keySelector = { it.id },
        fetchPage = { page -> repo.getFollowers(userId, page = page) },
        onAppended = { merged, nextPage -> followers = merged; followersPage = nextPage }
    )

    fun selectSeries(series: UserSeries?) {
        clearDrillDown()
        selectedSeries = series
        if (series != null) {
            detailJob = coroutineScope.launch {
                isDetailLoading = true
                repo.getSeriesVideos(series.id).fold(
                    onSuccess = { detailVideos = it },
                    onFailure = { detailVideos = emptyList() }
                )
                isDetailLoading = false
            }
        }
    }

    fun selectMylist(mylist: CloudMylist?) {
        clearDrillDown()
        selectedMylist = mylist
        if (mylist != null) {
            detailJob = coroutineScope.launch {
                isDetailLoading = true
                repo.getVideoCollection(VideoCollectionTarget.Mylist(mylist.id, CloudMylistAccessScope.PUBLIC)).fold(
                    onSuccess = { detailVideos = it.videos },
                    onFailure = { detailVideos = emptyList() }
                )
                isDetailLoading = false
            }
        }
    }
}

@Composable
fun rememberUserDetailState(
    userId: Long,
    repo: CloudLibraryRepository,
    interactionRepository: InteractionRepository? = null,
    authRepository: AuthRepository? = null,
    accountSessionTracker: AccountSessionTracker? = null,
    visible: Boolean = true,
): UserDetailState {
    val coroutineScope = rememberCoroutineScope()
    val sessionState = accountSessionTracker?.state?.collectAsState()?.value
    val sessionGeneration = sessionState?.generation ?: 0L
    val state = remember(userId, sessionGeneration) {
        UserDetailState(
            userId = userId,
            repo = repo,
            coroutineScope = coroutineScope,
            interactionRepository = interactionRepository,
            authRepository = authRepository,
            accountSessionTracker = accountSessionTracker,
        )
    }
    DisposableEffect(state) {
        onDispose { state.dispose() }
    }
    LaunchedEffect(state, visible) {
        if (visible) {
            state.loadInitial()
        } else {
            state.dispose()
        }
    }
    return state
}
