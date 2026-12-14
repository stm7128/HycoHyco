package com.github.stm7128.hycohyco.ui.session

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.github.stm7128.hycohyco.domain.model.CloudHistoryPage
import com.github.stm7128.hycohyco.domain.model.CloudMylist
import com.github.stm7128.hycohyco.domain.model.CloudMylistAccessScope
import com.github.stm7128.hycohyco.domain.model.CollectionMetadata
import com.github.stm7128.hycohyco.domain.model.LoadedVideoCollection
import com.github.stm7128.hycohyco.domain.model.CloudWatchHistoryItem
import com.github.stm7128.hycohyco.domain.model.VideoCollectionTarget
import com.github.stm7128.hycohyco.domain.model.CommentItem
import com.github.stm7128.hycohyco.domain.model.ContentTreeRelatives
import com.github.stm7128.hycohyco.domain.model.HomeRecommendFeed
import com.github.stm7128.hycohyco.domain.model.HomeRecommendVideo
import com.github.stm7128.hycohyco.domain.model.LikeResult
import com.github.stm7128.hycohyco.domain.model.LocalPlaylist
import com.github.stm7128.hycohyco.domain.model.QualityPreference
import com.github.stm7128.hycohyco.domain.model.RankingGenre
import com.github.stm7128.hycohyco.domain.model.RankingTerm
import com.github.stm7128.hycohyco.domain.model.TagBatchMutationResult
import com.github.stm7128.hycohyco.domain.model.TagMutationOperation
import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.domain.model.VideoDetail
import com.github.stm7128.hycohyco.domain.model.VideoStreamSession
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.model.VideoTag
import com.github.stm7128.hycohyco.domain.model.WatchHistoryItem
import com.github.stm7128.hycohyco.domain.repository.AuthRepository
import com.github.stm7128.hycohyco.domain.repository.CloudLibraryMutationEvent
import com.github.stm7128.hycohyco.domain.repository.CloudLibraryRepository
import com.github.stm7128.hycohyco.domain.repository.InteractionRepository
import com.github.stm7128.hycohyco.domain.repository.LibraryRepository
import com.github.stm7128.hycohyco.domain.repository.VideoRepository
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import com.github.stm7128.hycohyco.player.PlaybackEngine
import com.github.stm7128.hycohyco.player.model.PlaybackState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import java.lang.reflect.Proxy

internal fun sessionTestUser(id: Long, cookie: String) =
    UserSession(userId = id, nickname = "User$id", userSessionCookie = "user_session=$cookie")

internal fun sessionTestSummary(id: String) = VideoSummary(
    contentId = id, title = id, viewCounter = 1, commentCounter = 0,
    likeCounter = 0, mylistCounter = 0, lengthSeconds = 60, thumbnailUrl = "", startTime = "",
)

internal class MutableAuthRepo(initial: UserSession) : AuthRepository {
    val session = MutableStateFlow(initial)
    override val userSession: Flow<UserSession> = session
    override suspend fun importSessionCookie(cookieValue: String) = Result.success(session.value)
    override suspend fun refreshProfile() = Result.success(session.value)
    override suspend fun logout() { session.value = UserSession() }
}

internal class SessionCloudStub : CloudLibraryRepository by sessionUnusedProxy() {
    override val cloudMutations: Flow<CloudLibraryMutationEvent> = emptyFlow()
    var getMylistsCallCount = 0
    val mylistsByCookie = mutableMapOf<String, Result<List<CloudMylist>>>(
        "user_session=cookieA" to Result.success(listOf(CloudMylist(11L, "Aのマイリスト"))),
        "user_session=cookieB" to Result.success(listOf(CloudMylist(22L, "Bのマイリスト"))),
    )
    var pendingWatchHistory: CompletableDeferred<Result<CloudHistoryPage<CloudWatchHistoryItem>>>? = null

    override suspend fun getMylists(expectedSession: SessionRequestGuard?): Result<List<CloudMylist>> {
        getMylistsCallCount++
        return mylistsByCookie[expectedSession?.sessionCookie] ?: Result.success(emptyList())
    }

    override suspend fun getVideoCollection(
        target: VideoCollectionTarget,
        sortOrder: com.github.stm7128.hycohyco.domain.model.VideoSortOrder?,
        expectedSession: SessionRequestGuard?,
    ): Result<LoadedVideoCollection> = Result.success(
        when (target) {
            VideoCollectionTarget.WatchLater -> LoadedVideoCollection(
                target = target,
                metadata = CollectionMetadata.WatchLater,
                videos = emptyList(),
                requestedSortOrder = com.github.stm7128.hycohyco.domain.model.VideoSortOrder.ADDED_AT_DESC,
                appliedSortOrder = com.github.stm7128.hycohyco.domain.model.VideoSortOrder.ADDED_AT_DESC,
                availableSortOrders = emptyList(),
            )
            is VideoCollectionTarget.Mylist -> LoadedVideoCollection(
                target = target,
                metadata = CollectionMetadata.Mylist(CloudMylist(target.mylistId, "M", isPublic = true), isOwned = false, isPublicKnown = true),
                videos = listOf(sessionTestSummary("smInMylist_${target.mylistId}")),
                requestedSortOrder = com.github.stm7128.hycohyco.domain.model.VideoSortOrder.ADDED_AT_DESC,
                appliedSortOrder = com.github.stm7128.hycohyco.domain.model.VideoSortOrder.ADDED_AT_DESC,
                availableSortOrders = emptyList(),
            )
            is VideoCollectionTarget.Series -> error("unused")
        }
    )

    override suspend fun getFollowFeed(expectedSession: SessionRequestGuard?) =
        Result.success(emptyList<VideoSummary>())

    override suspend fun getCloudWatchHistory(cursor: String?, expectedSession: SessionRequestGuard?) =
        pendingWatchHistory?.await() ?: Result.success(CloudHistoryPage<CloudWatchHistoryItem>(emptyList()))
}

internal class SessionVideoStub : VideoRepository by sessionUnusedProxy() {
    var recommendShouldFail = false
    var detailLikedForNext = true
    var pendingBatchTag: CompletableDeferred<Result<TagBatchMutationResult>>? = null

    override suspend fun getHomeRecommendFeed(limit: Int, expectedSession: SessionRequestGuard?): Result<HomeRecommendFeed> =
        if (recommendShouldFail) Result.failure(IllegalStateException("おすすめ失敗"))
        else Result.success(HomeRecommendFeed(listOf(HomeRecommendVideo(sessionTestSummary("smRecA"))), listOf("A専用タグ")))

    override suspend fun getRecommendedShorts(limit: Int, expectedSession: SessionRequestGuard?) =
        Result.success(listOf(sessionTestSummary("ssShortA")))

    override suspend fun getShortsPlaylist(seedVideoId: String, expectedSession: SessionRequestGuard?) =
        Result.success(emptyList<VideoSummary>())

    override suspend fun getGenreRanking(genre: RankingGenre, term: RankingTerm, limit: Int) =
        Result.success(emptyList<VideoSummary>())

    override suspend fun getVideoDetail(videoId: String, expectedSession: SessionRequestGuard?) = Result.success(
        VideoDetail(
            id = videoId, title = videoId, description = "", durationSeconds = 60L,
            thumbnailUrl = "", viewCount = 1L, commentCount = 0L, mylistCount = 0L, likeCount = 10L,
            ownerName = "投稿者", ownerId = 55L, isLiked = detailLikedForNext,
            isTagEditable = true, tagEditKey = "key1",
        )
    )

    override suspend fun getStreamSession(
        videoId: String,
        preferredQualityId: String?,
        qualityPreference: QualityPreference,
        expectedSession: SessionRequestGuard?,
    ) = Result.success(VideoStreamSession(videoId, "https://example.com/master.m3u8", "domand", "v1", "a1"))

    override suspend fun getVideoComments(videoId: String, whenTimestampSec: Long?, expectedSession: SessionRequestGuard?) =
        Result.success(emptyList<CommentItem>())

    override suspend fun getRecommendVideos(videoId: String, expectedSession: SessionRequestGuard?) =
        Result.success(emptyList<VideoSummary>())

    override suspend fun getContentTreeRelatives(videoId: String, limit: Int) =
        Result.success(ContentTreeRelatives())

    override suspend fun enrichTagsWithNicodic(tags: List<VideoTag>) = tags

    override suspend fun executeVideoTagOperations(
        videoId: String,
        operations: List<TagMutationOperation>,
        initialTags: List<VideoTag>,
        tagEditKey: String?,
        expectedSession: SessionRequestGuard?,
        onProgress: (TagBatchMutationResult) -> Unit,
    ) = pendingBatchTag?.await() ?: Result.success(TagBatchMutationResult(initialTags, operations.size))
}

internal class SessionInteractionStub : InteractionRepository by sessionUnusedProxy() {
    var pendingLike: CompletableDeferred<Result<LikeResult>>? = null
    override suspend fun likeVideo(videoId: String, expectedSession: SessionRequestGuard?) =
        pendingLike?.await() ?: Result.success(LikeResult(true, "thanks"))
    override suspend fun unlikeVideo(videoId: String, expectedSession: SessionRequestGuard?) = Result.success(Unit)
    override suspend fun isUserFollowed(userId: Long, expectedSession: SessionRequestGuard?) = Result.success(false)
}

internal class LocalLibraryStub : LibraryRepository by sessionUnusedProxy() {
    override fun getWatchHistory() = flowOf(listOf(WatchHistoryItem("smLocal", "ローカル履歴", "", 1000L, 100L, 1000L)))
    override fun getPlaylists() = flowOf(listOf(LocalPlaylist("p1", "ローカル一覧")))
    override suspend fun getLastPosition(videoId: String) = 0L
    override suspend fun saveWatchProgress(videoId: String, title: String, thumbnailUrl: String, durationMs: Long, positionMs: Long, ownerName: String) = Unit
}

internal class FakeSessionPlaybackEngine : PlaybackEngine {
    override val playbackState: StateFlow<PlaybackState> = MutableStateFlow(PlaybackState.Idle)
    override val isRepeatOne: Boolean = false
    override val currentPlaybackSpeed: Float = 1.0f
    override val currentPositionMs: Long = 0L
    override fun ensurePlaybackServiceStarted() = true
    override fun setAudioCoexistence(enabled: Boolean) = Unit
    override fun prepareAndPlay(session: VideoStreamSession, title: String, artist: String, thumbnailUrl: String?, artworkData: ByteArray?, initialPositionMs: Long, playWhenReady: Boolean, transitionToken: Long?) = true
    override fun prepareAndPlayLocal(videoFilePath: String?, audioFilePath: String?, title: String, artist: String, masterPlaylistPath: String?, durationMs: Long, videoId: String, transitionToken: Long?) = true
    override fun play() = Unit
    override fun pause() = Unit
    override fun togglePlayPause() = Unit
    override fun seekTo(positionMs: Long) = Unit
    override fun seekBy(deltaMs: Long) = Unit
    override fun setPlaybackSpeed(speed: Float) = Unit
    override fun setRepeatOne(enabled: Boolean) = Unit
    override fun stop() = Unit
}

internal class InMemorySessionPreferencesStore : DataStore<Preferences> {
    private val state = MutableStateFlow(emptyPreferences())
    override val data: Flow<Preferences> = state
    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
        val next = transform(state.value)
        state.value = next
        return next
    }
}

private inline fun <reified T> sessionUnusedProxy(): T {
    val type = T::class.java
    return type.cast(Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, _ ->
        error("想定外の操作：${method.name}")
    })!!
}
