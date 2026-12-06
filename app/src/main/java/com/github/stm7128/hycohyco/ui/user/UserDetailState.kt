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
import com.github.stm7128.hycohyco.domain.repository.AuthRepository
import com.github.stm7128.hycohyco.domain.repository.CloudLibraryRepository
import com.github.stm7128.hycohyco.domain.repository.InteractionRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private const val USER_VIDEO_PAGE_SIZE = 25
private const val USER_RELATION_PAGE_SIZE = 100

/**
 * ユーザー詳細画面の状態管理・ページネーションホルダー
 */
class UserDetailState(
    val userId: Long,
    private val repo: CloudLibraryRepository,
    internal val coroutineScope: CoroutineScope,
    internal val interactionRepository: InteractionRepository? = null,
    private val authRepository: AuthRepository? = null
) {
    var profile by mutableStateOf<OwnerProfile?>(null)
    var videos by mutableStateOf<List<VideoSummary>>(emptyList())
    var shorts by mutableStateOf<List<VideoSummary>>(emptyList())
    var videosTotalCount by mutableIntStateOf(0)
    var shortsTotalCount by mutableIntStateOf(0)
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
            videosTotalCount = 0
            shortsTotalCount = 0
            isFollowed = false
            followFeedbackMessage = null
            hasMoreVideos = true
            hasMoreShorts = true
            isFolloweesLoaded = false
            isFollowersLoaded = false

            coroutineScope {
                val myUserIdDeferred = async { runCatching { authRepository?.userSession?.first()?.userId ?: 0L }.getOrDefault(0L) }
                val profileDeferred = async { repo.getOwnerProfile(userId) }
                val videosDeferred = async { repo.getOwnerVideos(userId, page = 1) }
                val shortsDeferred = async { repo.getOwnerShorts(userId, page = 1) }
                val seriesDeferred = async { repo.getOwnerSeries(userId) }
                val mylistsDeferred = async { repo.getOwnerPublicMylists(userId) }
                val followDeferred = async { interactionRepository?.isUserFollowed(userId) }

                val myUserId = myUserIdDeferred.await()
                isSelfUser = myUserId > 0L && myUserId == userId
                if (!isSelfUser) {
                    followDeferred.await()?.onSuccess { isFollowed = it }
                }
                profileDeferred.await().onSuccess { profile = it }
                videosDeferred.await().fold(
                    onSuccess = { page ->
                        videos = page.videos
                        videosTotalCount = page.totalCount
                        hasMoreVideos = page.videos.isNotEmpty() && page.videos.size < page.totalCount
                    },
                    onFailure = { hasMoreVideos = false }
                )
                shortsDeferred.await().fold(
                    onSuccess = { page ->
                        shorts = page.videos
                        shortsTotalCount = page.totalCount
                        hasMoreShorts = page.videos.isNotEmpty() && page.videos.size < page.totalCount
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

    fun loadMoreVideos() = loadNextUserDetailPage(
        currentItems = videos,
        currentPage = videosPage,
        pageSize = USER_VIDEO_PAGE_SIZE,
        isLoadingMore = isLoadingMoreVideos,
        hasMore = hasMoreVideos,
        setLoadingMore = { isLoadingMoreVideos = it },
        setHasMore = { hasMoreVideos = it },
        keySelector = { it.contentId },
        fetchPage = { page ->
            repo.getOwnerVideos(userId, page = page).map { result ->
                videosTotalCount = maxOf(videosTotalCount, result.totalCount)
                result.videos
            }
        },
        onAppended = { merged, nextPage ->
            videos = merged
            videosPage = nextPage
            if (videosTotalCount > 0 && merged.size >= videosTotalCount) hasMoreVideos = false
        }
    )

    /** 投稿者ショート一覧の追加ページを読み込む */
    fun loadMoreShorts() = loadNextUserDetailPage(
        currentItems = shorts,
        currentPage = shortsPage,
        pageSize = USER_VIDEO_PAGE_SIZE,
        isLoadingMore = isLoadingMoreShorts,
        hasMore = hasMoreShorts,
        setLoadingMore = { isLoadingMoreShorts = it },
        setHasMore = { hasMoreShorts = it },
        keySelector = { it.contentId },
        fetchPage = { page ->
            repo.getOwnerShorts(userId, page = page).map { result ->
                shortsTotalCount = maxOf(shortsTotalCount, result.totalCount)
                result.videos
            }
        },
        onAppended = { merged, nextPage ->
            shorts = merged
            shortsPage = nextPage
            if (shortsTotalCount > 0 && merged.size >= shortsTotalCount) hasMoreShorts = false
        }
    )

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
    repo: CloudLibraryRepository,
    interactionRepository: InteractionRepository? = null,
    authRepository: AuthRepository? = null
): UserDetailState {
    val coroutineScope = rememberCoroutineScope()
    val state = remember(userId) {
        UserDetailState(userId, repo, coroutineScope, interactionRepository, authRepository)
    }
    LaunchedEffect(userId) {
        state.loadInitial()
    }
    return state
}
