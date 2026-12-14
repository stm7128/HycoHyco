package com.github.stm7128.hycohyco.data.repository

import com.github.stm7128.hycohyco.data.api.NicoCloudApiClient
import com.github.stm7128.hycohyco.data.api.NicoCloudHistoryApiClient
import com.github.stm7128.hycohyco.data.api.NicoCollectionPageApi
import com.github.stm7128.hycohyco.data.api.NicoMylistMutationApiClient
import com.github.stm7128.hycohyco.data.api.NicoUserApiClient
import com.github.stm7128.hycohyco.data.local.AuthPreferencesDataSource
import com.github.stm7128.hycohyco.domain.model.CloudHistoryPage
import com.github.stm7128.hycohyco.domain.model.CloudLikeHistoryItem
import com.github.stm7128.hycohyco.domain.model.CloudMylist
import com.github.stm7128.hycohyco.domain.model.CloudWatchHistoryItem
import com.github.stm7128.hycohyco.domain.model.LoadedVideoCollection
import com.github.stm7128.hycohyco.domain.model.NicoruHistoryItem
import com.github.stm7128.hycohyco.domain.model.OwnerProfile
import com.github.stm7128.hycohyco.domain.model.UserSearchPage
import com.github.stm7128.hycohyco.domain.model.UserSeries
import com.github.stm7128.hycohyco.domain.model.UserVideoPage
import com.github.stm7128.hycohyco.domain.model.VideoCollectionTarget
import com.github.stm7128.hycohyco.domain.model.VideoSortOrder
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.repository.CloudLibraryMutationEvent
import com.github.stm7128.hycohyco.domain.repository.CloudLibraryMutationTarget
import com.github.stm7128.hycohyco.domain.repository.CloudLibraryRepository
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import com.github.stm7128.hycohyco.domain.util.suspendRunCatching
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * ニコニコ公式クラウドライブラリリポジトリの実装クラス
 */
class CloudLibraryRepositoryImpl(
    private val cloudApiClient: NicoCloudApiClient,
    private val userApiClient: NicoUserApiClient,
    private val authPreferencesDataSource: AuthPreferencesDataSource,
    private val cloudHistoryApiClient: NicoCloudHistoryApiClient = NicoCloudHistoryApiClient(),
    private val mylistMutationApiClient: NicoMylistMutationApiClient,
    private val sessionTracker: AccountSessionTracker? = null,
    collectionPageApi: NicoCollectionPageApi = NicoCollectionPageApi(),
) : CloudLibraryRepository {

    private val collectionReader = CloudCollectionReader(
        pageApi = collectionPageApi,
        authPreferencesDataSource = authPreferencesDataSource,
        sessionTracker = sessionTracker,
    )

    private val _cloudMutations = MutableSharedFlow<CloudLibraryMutationEvent>(extraBufferCapacity = 32)
    override val cloudMutations: Flow<CloudLibraryMutationEvent> = _cloudMutations.asSharedFlow()

    override suspend fun getVideoCollection(
        target: VideoCollectionTarget,
        sortOrder: VideoSortOrder?,
        expectedSession: SessionRequestGuard?,
    ): Result<LoadedVideoCollection> = collectionReader.load(
        target = target,
        sortOrder = sortOrder,
        expectedSession = expectedSession,
    )

    override suspend fun addWatchLater(videoId: String, expectedSession: SessionRequestGuard?): Result<Unit> =
        withCookie(expectedSession) { cloudApiClient.addWatchLater(it, videoId) }.also { result ->
            if (result.isSuccess) {
                emitCloudMutation(CloudLibraryMutationTarget.WATCH_LATER, expectedSession = expectedSession)
            }
        }

    override suspend fun deleteWatchLaterItem(itemId: String, expectedSession: SessionRequestGuard?): Result<Unit> =
        withCookie(expectedSession) { cloudApiClient.deleteWatchLater(it, itemId) }

    override suspend fun getMylists(expectedSession: SessionRequestGuard?): Result<List<CloudMylist>> =
        withCookie(expectedSession) { cloudApiClient.fetchMylists(it) }

    override suspend fun createMylist(
        name: String,
        description: String,
        isPublic: Boolean,
        expectedSession: SessionRequestGuard?,
    ) = withCookie(expectedSession) { mylistMutationApiClient.createMylist(it, name, description, isPublic) }

    override suspend fun updateMylist(
        mylistId: Long,
        name: String,
        description: String,
        isPublic: Boolean,
        expectedSession: SessionRequestGuard?,
    ) = withCookie(expectedSession) { mylistMutationApiClient.updateMylist(it, mylistId, name, description, isPublic) }

    override suspend fun deleteMylist(mylistId: Long, expectedSession: SessionRequestGuard?) =
        withCookie(expectedSession) { mylistMutationApiClient.deleteMylist(it, mylistId) }

    override suspend fun addMylistItem(mylistId: Long, videoId: String, expectedSession: SessionRequestGuard?): Result<Unit> =
        withCookie(expectedSession) { cloudApiClient.addMylistItem(it, mylistId = mylistId, videoId = videoId) }.also { result ->
            if (result.isSuccess) {
                emitCloudMutation(
                    target = CloudLibraryMutationTarget.MYLIST,
                    mylistId = mylistId,
                    expectedSession = expectedSession,
                )
            }
        }

    override suspend fun deleteMylistItem(mylistId: Long, itemId: String, expectedSession: SessionRequestGuard?): Result<Unit> =
        withCookie(expectedSession) { cloudApiClient.deleteMylistItem(it, mylistId = mylistId, itemId = itemId) }

    override suspend fun getFollowFeed(expectedSession: SessionRequestGuard?): Result<List<VideoSummary>> =
        withCookie(expectedSession) { cloudApiClient.fetchFollowFeed(it) }

    override suspend fun getOwnerVideos(
        userId: Long,
        page: Int,
        sortOrder: VideoSortOrder
    ): Result<UserVideoPage> {
        return userApiClient.fetchUserVideos(userId, page = page, sortOrder = sortOrder)
    }

    override suspend fun getOwnerShorts(
        userId: Long,
        page: Int,
        sortOrder: VideoSortOrder
    ): Result<UserVideoPage> {
        return userApiClient.fetchUserShorts(userId, page = page, sortOrder = sortOrder)
    }

    override suspend fun getOwnerProfile(userId: Long): Result<OwnerProfile> {
        return userApiClient.fetchOwnerProfile(userId)
    }

    override suspend fun getOwnerSeries(userId: Long): Result<List<UserSeries>> {
        return userApiClient.fetchUserSeries(userId)
    }

    override suspend fun getSeriesVideos(seriesId: Long): Result<List<VideoSummary>> {
        return userApiClient.fetchSeriesVideos(seriesId)
    }

    override suspend fun getSeriesDetail(seriesId: Long): Result<Pair<UserSeries, List<VideoSummary>>> {
        return userApiClient.fetchSeriesDetail(seriesId)
    }

    override suspend fun getOwnerPublicMylists(userId: Long): Result<List<CloudMylist>> {
        return userApiClient.fetchUserPublicMylists(userId)
    }

    override suspend fun getFollowingUsers(userId: Long, page: Int): Result<List<OwnerProfile>> {
        return userApiClient.fetchFollowingUsers(userId, page = page)
    }

    override suspend fun getFollowers(userId: Long, page: Int): Result<List<OwnerProfile>> {
        return userApiClient.fetchFollowers(userId, page = page)
    }

    override suspend fun searchUsers(keyword: String, offset: Int): Result<UserSearchPage> {
        return userApiClient.searchUsers(keyword, offset = offset)
    }

    private fun emitCloudMutation(
        target: CloudLibraryMutationTarget,
        mylistId: Long? = null,
        expectedSession: SessionRequestGuard? = null,
    ) {
        val generation = expectedSession?.generation ?: sessionTracker?.currentGuard()?.generation
        _cloudMutations.tryEmit(
            CloudLibraryMutationEvent(
                target = target,
                mylistId = mylistId,
                sessionGeneration = generation,
            )
        )
    }

    private suspend inline fun <T> withCookie(
        expectedSession: SessionRequestGuard? = null,
        requireLoggedIn: Boolean = true,
        block: (String) -> Result<T>,
    ): Result<T> {
        val cookie = suspendRunCatching {
            resolveVerifiedSessionCookie(
                authPreferencesDataSource = authPreferencesDataSource,
                sessionTracker = sessionTracker,
                expectedSession = expectedSession,
                requireLoggedIn = requireLoggedIn,
            )
        }.getOrElse { return Result.failure(it) }
        return block(cookie)
    }

    override suspend fun getCloudWatchHistory(cursor: String?, expectedSession: SessionRequestGuard?): Result<CloudHistoryPage<CloudWatchHistoryItem>> =
        withCookie(expectedSession) { cloudHistoryApiClient.fetchWatchHistory(it, cursor = cursor) }

    override suspend fun deleteCloudWatchHistory(videoId: String?, expectedSession: SessionRequestGuard?): Result<Unit> =
        withCookie(expectedSession) { cloudHistoryApiClient.deleteWatchHistory(it, target = videoId ?: "all") }

    override suspend fun deleteCloudWatchHistoryVideo(videoId: String, expectedSession: SessionRequestGuard?): Result<Unit> {
        val trimmed = videoId.trim()
        if (trimmed.isEmpty() || trimmed.equals("all", ignoreCase = true)) {
            return Result.failure(IllegalArgumentException("削除対象の動画IDが不正です"))
        }
        return withCookie(expectedSession) { cloudHistoryApiClient.deleteWatchHistory(it, target = trimmed) }
    }

    override suspend fun getCloudLikeHistory(page: Int, expectedSession: SessionRequestGuard?): Result<CloudHistoryPage<CloudLikeHistoryItem>> =
        withCookie(expectedSession) { cloudHistoryApiClient.fetchLikeHistory(it, page = page) }

    override suspend fun unlikeCloudVideo(videoId: String, expectedSession: SessionRequestGuard?): Result<Unit> =
        withCookie(expectedSession) { cloudHistoryApiClient.unlikeVideo(it, videoId = videoId) }

    override suspend fun getNicoruReceiveHistory(
        cursor: String?,
        byVideoOwner: Boolean,
        expectedSession: SessionRequestGuard?,
    ): Result<CloudHistoryPage<NicoruHistoryItem>> =
        withCookie(expectedSession) { cloudHistoryApiClient.fetchNicoruReceive(it, cursor = cursor, byVideoOwner = byVideoOwner) }

    override suspend fun getNicoruReceiveCount(expectedSession: SessionRequestGuard?): Result<Int> =
        withCookie(expectedSession) { cloudHistoryApiClient.fetchNicoruReceiveCount(it) }

    override suspend fun getNicoruSendHistory(cursor: String?, expectedSession: SessionRequestGuard?): Result<CloudHistoryPage<NicoruHistoryItem>> =
        withCookie(expectedSession) { cloudHistoryApiClient.fetchNicoruSend(it, cursor = cursor) }

    override suspend fun deleteNicoruSendItem(nicoruId: String, expectedSession: SessionRequestGuard?): Result<Unit> =
        withCookie(expectedSession) { cloudHistoryApiClient.deleteNicoruSend(it, nicoruId = nicoruId) }
}
