package com.github.stm7128.hycohyco.ui.user

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.github.stm7128.hycohyco.domain.model.CloudMylist
import com.github.stm7128.hycohyco.domain.model.OwnerProfile
import com.github.stm7128.hycohyco.domain.model.UserSeries
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.repository.CloudLibraryRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

private const val USER_VIDEO_PAGE_SIZE = 25
private const val USER_RELATION_PAGE_SIZE = 100

/**
 * ユーザー詳細画面の状態管理・ページネーションホルダー
 */
class UserDetailState(
    val userId: Long,
    private val repo: CloudLibraryRepository,
    private val coroutineScope: CoroutineScope
) {
    var profile by mutableStateOf<OwnerProfile?>(null)
    var videos by mutableStateOf<List<VideoSummary>>(emptyList())
    var shorts by mutableStateOf<List<VideoSummary>>(emptyList())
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

    // ページネーション状態
    var videosPage by mutableIntStateOf(1)
    var hasMoreVideos by mutableStateOf(true)
    var isLoadingMoreVideos by mutableStateOf(false)

    var shortsPage by mutableIntStateOf(1)
    var hasMoreShorts by mutableStateOf(true)
    var isLoadingMoreShorts by mutableStateOf(false)

    var followeesPage by mutableIntStateOf(1)
    var hasMoreFollowees by mutableStateOf(true)
    var isLoadingMoreFollowees by mutableStateOf(false)

    var followersPage by mutableIntStateOf(1)
    var hasMoreFollowers by mutableStateOf(true)
    var isLoadingMoreFollowers by mutableStateOf(false)
    private var detailJob: kotlinx.coroutines.Job? = null
    private var isFolloweesLoaded = false
    private var isFollowersLoaded = false

    fun loadInitial() {
        if (userId <= 0L) return
        coroutineScope.launch {
            isLoading = true
            videosPage = 1
            shortsPage = 1
            followeesPage = 1
            followersPage = 1
            hasMoreVideos = true
            hasMoreShorts = true
            isFolloweesLoaded = false
            isFollowersLoaded = false

            coroutineScope {
                val profileDeferred = async { repo.getOwnerProfile(userId) }
                val videosDeferred = async { repo.getOwnerVideos(userId, page = 1) }
                val shortsDeferred = async { repo.getOwnerShorts(userId, page = 1) }
                val seriesDeferred = async { repo.getOwnerSeries(userId) }
                val mylistsDeferred = async { repo.getOwnerPublicMylists(userId) }

                profileDeferred.await().onSuccess { profile = it }
                videosDeferred.await().fold(
                    onSuccess = {
                        videos = it
                        hasMoreVideos = it.size >= USER_VIDEO_PAGE_SIZE
                    },
                    onFailure = { hasMoreVideos = false }
                )
                shortsDeferred.await().fold(
                    onSuccess = {
                        shorts = it
                        hasMoreShorts = it.size >= USER_VIDEO_PAGE_SIZE
                    },
                    onFailure = { hasMoreShorts = false }
                )
                seriesDeferred.await().onSuccess { seriesList = it }
                mylistsDeferred.await().onSuccess { mylists = it }
            }
            isLoading = false
        }
    }

    /** フォロー中タブ選択時の遅延ロード */
    fun ensureFolloweesLoaded() {
        if (isFolloweesLoaded || isLoadingMoreFollowees) return
        isFolloweesLoaded = true
        isLoadingMoreFollowees = true
        coroutineScope.launch {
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
        coroutineScope.launch {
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

    fun loadMoreVideos() = loadNextPage(
        currentItems = videos,
        currentPage = videosPage,
        pageSize = USER_VIDEO_PAGE_SIZE,
        isLoadingMore = isLoadingMoreVideos,
        hasMore = hasMoreVideos,
        setLoadingMore = { isLoadingMoreVideos = it },
        setHasMore = { hasMoreVideos = it },
        keySelector = { it.contentId },
        fetchPage = { page -> repo.getOwnerVideos(userId, page = page) },
        onAppended = { merged, nextPage -> videos = merged; videosPage = nextPage }
    )

    /** 投稿者ショート一覧の追加ページを読み込む */
    fun loadMoreShorts() = loadNextPage(
        currentItems = shorts,
        currentPage = shortsPage,
        pageSize = USER_VIDEO_PAGE_SIZE,
        isLoadingMore = isLoadingMoreShorts,
        hasMore = hasMoreShorts,
        setLoadingMore = { isLoadingMoreShorts = it },
        setHasMore = { hasMoreShorts = it },
        keySelector = { it.contentId },
        fetchPage = { page -> repo.getOwnerShorts(userId, page = page) },
        onAppended = { merged, nextPage -> shorts = merged; shortsPage = nextPage }
    )

    fun loadMoreFollowees() = loadNextPage(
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

    fun loadMoreFollowers() = loadNextPage(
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

    private fun <T, K> loadNextPage(
        currentItems: List<T>,
        currentPage: Int,
        pageSize: Int,
        isLoadingMore: Boolean,
        hasMore: Boolean,
        setLoadingMore: (Boolean) -> Unit,
        setHasMore: (Boolean) -> Unit,
        keySelector: (T) -> K,
        fetchPage: suspend (Int) -> Result<List<T>>,
        onAppended: (List<T>, Int) -> Unit
    ) {
        if (isLoadingMore || !hasMore) return
        setLoadingMore(true)
        coroutineScope.launch {
            try {
                val nextPage = currentPage + 1
                fetchPage(nextPage).fold(
                    onSuccess = { newItems ->
                        if (newItems.isEmpty()) {
                            setHasMore(false)
                        } else {
                            val existingKeys = currentItems.map(keySelector).toSet()
                            onAppended(currentItems + newItems.filterNot { keySelector(it) in existingKeys }, nextPage)
                            if (newItems.size < pageSize) setHasMore(false)
                        }
                    },
                    onFailure = { setHasMore(false) }
                )
            } finally {
                setLoadingMore(false)
            }
        }
    }

    fun selectSeries(series: UserSeries?) {
        detailJob?.cancel()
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
        detailJob?.cancel()
        selectedMylist = mylist
        if (mylist != null) {
            detailJob = coroutineScope.launch {
                isDetailLoading = true
                repo.getMylistVideos(mylist.id).fold(
                    onSuccess = { detailVideos = it },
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
    repo: CloudLibraryRepository
): UserDetailState {
    val coroutineScope = rememberCoroutineScope()
    val state = remember(userId) { UserDetailState(userId, repo, coroutineScope) }
    LaunchedEffect(userId) {
        state.loadInitial()
    }
    return state
}
