package com.github.stm7128.hycohyco.data.repository

import com.github.stm7128.hycohyco.data.api.CollectionRawPage
import com.github.stm7128.hycohyco.data.api.NicoApiException
import com.github.stm7128.hycohyco.data.api.NicoCollectionPageApi
import com.github.stm7128.hycohyco.data.local.AuthPreferencesDataSource
import com.github.stm7128.hycohyco.domain.model.CloudMylist
import com.github.stm7128.hycohyco.domain.model.CloudMylistAccessScope
import com.github.stm7128.hycohyco.domain.model.CollectionMetadata
import com.github.stm7128.hycohyco.domain.model.LoadedVideoCollection
import com.github.stm7128.hycohyco.domain.model.VideoCollectionTarget
import com.github.stm7128.hycohyco.domain.model.VideoSortOrder
import com.github.stm7128.hycohyco.domain.model.applySort
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import com.github.stm7128.hycohyco.domain.util.suspendRunCatching
import kotlin.coroutines.cancellation.CancellationException

/**
 * 入口別の認証境界・経路固定・公開補完を統合したコレクション全件取得リーダー。
 */
internal class CloudCollectionReader(
    private val pageApi: NicoCollectionPageApi,
    private val authPreferencesDataSource: AuthPreferencesDataSource?,
    private val sessionTracker: AccountSessionTracker?,
) {
    suspend fun load(
        target: VideoCollectionTarget,
        sortOrder: VideoSortOrder? = null,
        expectedSession: SessionRequestGuard? = null,
    ): Result<LoadedVideoCollection> = when (target) {
        is VideoCollectionTarget.WatchLater -> loadWatchLater(sortOrder, expectedSession)
        is VideoCollectionTarget.Mylist -> loadMylist(target, sortOrder, expectedSession)
        is VideoCollectionTarget.Series -> loadSeries(target, sortOrder, expectedSession)
    }

    private suspend fun loadWatchLater(
        sortOrder: VideoSortOrder?,
        expectedSession: SessionRequestGuard?,
    ): Result<LoadedVideoCollection> {
        val effectiveSort = sortOrder ?: VideoSortOrder.ADDED_AT_DESC
        val gen = resolveSessionGeneration(expectedSession)
        return CollectionPageLoader.loadPaged(
            target = VideoCollectionTarget.WatchLater,
            requestedSortOrder = effectiveSort,
            appliedSortOrder = effectiveSort,
            availableSortOrders = VideoSortOrder.MYLIST_SORT_ORDERS,
            deduplicateByItemId = true,
            allowDeletedManagement = true,
        ) { page, pageSize ->
            suspendRunCatching {
                val cookie = verifySession(expectedSession, requireLoggedIn = true)
                pageApi.fetchWatchLaterPage(
                    userSessionCookie = cookie,
                    page = page,
                    pageSize = pageSize,
                    sortOrder = effectiveSort,
                    sessionGeneration = gen,
                ).getOrThrow()
            }
        }
    }

    private suspend fun loadMylist(
        target: VideoCollectionTarget.Mylist,
        sortOrder: VideoSortOrder?,
        expectedSession: SessionRequestGuard?,
    ): Result<LoadedVideoCollection> = suspendRunCatching {
        when (target.scope) {
            CloudMylistAccessScope.OWNED -> loadOwnedMylist(target, sortOrder, expectedSession).getOrThrow()
            CloudMylistAccessScope.PUBLIC -> loadPublicMylist(target, sortOrder, expectedSession).getOrThrow()
            CloudMylistAccessScope.UNKNOWN_OWNER -> loadUnknownOwnerMylist(target, sortOrder, expectedSession).getOrThrow()
        }
    }

    private suspend fun loadOwnedMylist(
        target: VideoCollectionTarget.Mylist,
        sortOrder: VideoSortOrder?,
        expectedSession: SessionRequestGuard?,
        firstPageResult: Result<CollectionRawPage>? = null,
    ): Result<LoadedVideoCollection> = suspendRunCatching {
        val effectiveSort = sortOrder ?: VideoSortOrder.ADDED_AT_DESC
        val gen = resolveSessionGeneration(expectedSession)
        val loaded = CollectionPageLoader.loadPaged(
            target = target,
            requestedSortOrder = effectiveSort,
            appliedSortOrder = effectiveSort,
            availableSortOrders = VideoSortOrder.MYLIST_SORT_ORDERS,
            deduplicateByItemId = true,
            allowDeletedManagement = true,
            firstPageResult = firstPageResult,
        ) { page, pageSize ->
            suspendRunCatching {
                val cookie = verifySession(expectedSession, requireLoggedIn = true)
                pageApi.fetchOwnedMylistPage(
                    userSessionCookie = cookie,
                    mylistId = target.mylistId,
                    page = page,
                    pageSize = pageSize,
                    sortOrder = sortOrder,
                    sessionGeneration = gen,
                ).getOrThrow()
            }
        }.getOrThrow()

        val resolved = resolveOwnedVisibilityIfMissing(loaded, target.mylistId, expectedSession)
        val meta = resolved.metadata as? CollectionMetadata.Mylist
        if (sortOrder == null && meta?.defaultSortOrder != null) {
            resolved.copy(
                requestedSortOrder = meta.defaultSortOrder,
                appliedSortOrder = meta.defaultSortOrder,
            )
        } else {
            resolved
        }
    }

    private suspend fun loadPublicMylist(
        target: VideoCollectionTarget.Mylist,
        sortOrder: VideoSortOrder?,
        expectedSession: SessionRequestGuard?,
        firstPageResult: Result<CollectionRawPage>? = null,
    ): Result<LoadedVideoCollection> = suspendRunCatching {
        val effectiveSort = sortOrder ?: VideoSortOrder.ADDED_AT_DESC
        val gen = resolveSessionGeneration(expectedSession)
        val loaded = CollectionPageLoader.loadPaged(
            target = target,
            requestedSortOrder = effectiveSort,
            appliedSortOrder = effectiveSort,
            availableSortOrders = VideoSortOrder.MYLIST_SORT_ORDERS,
            deduplicateByItemId = true,
            firstPageResult = firstPageResult,
        ) { page, pageSize ->
            suspendRunCatching {
                if (expectedSession != null) {
                    verifySession(expectedSession, requireLoggedIn = false)
                }
                pageApi.fetchPublicMylistPage(
                    mylistId = target.mylistId,
                    page = page,
                    pageSize = pageSize,
                    sortOrder = sortOrder,
                    sessionGeneration = gen,
                ).getOrThrow()
            }
        }.getOrThrow()

        val meta = loaded.metadata as? CollectionMetadata.Mylist
        if (sortOrder == null && meta?.defaultSortOrder != null) {
            loaded.copy(
                requestedSortOrder = meta.defaultSortOrder,
                appliedSortOrder = meta.defaultSortOrder,
            )
        } else if (sortOrder == null) {
            loaded.copy(isSortOrderUnspecified = true)
        } else {
            loaded
        }
    }

    private suspend fun loadUnknownOwnerMylist(
        target: VideoCollectionTarget.Mylist,
        sortOrder: VideoSortOrder?,
        expectedSession: SessionRequestGuard?,
    ): Result<LoadedVideoCollection> = suspendRunCatching {
        val initialCookie = verifySession(expectedSession, requireLoggedIn = false)
        if (initialCookie.isBlank()) {
            return@suspendRunCatching loadPublicMylist(target, sortOrder, expectedSession).getOrThrow()
        }

        val gen = resolveSessionGeneration(expectedSession)
        val page1Result = pageApi.fetchOwnedMylistPage(
            userSessionCookie = initialCookie,
            mylistId = target.mylistId,
            page = 1,
            pageSize = CollectionPageLoader.DEFAULT_PAGE_SIZE,
            sortOrder = sortOrder,
            sessionGeneration = gen,
        )
        if (page1Result.isSuccess) {
            return@suspendRunCatching loadOwnedMylist(
                target = target,
                sortOrder = sortOrder,
                expectedSession = expectedSession,
                firstPageResult = page1Result,
            ).getOrThrow()
        }

        val error = page1Result.exceptionOrNull() ?: IllegalStateException("マイリストの取得に失敗しました")
        if (error is CancellationException) throw error
        val isNotFound = (error as? NicoApiException)?.statusCode == 404
        if (!isNotFound) throw error

        val ownedList = fetchOwnedMylistsVerified(
            pageApi = pageApi,
            requireCompleteTotal = true,
            sessionGeneration = gen,
            verifyCookie = { verifySession(expectedSession, requireLoggedIn = true) },
        ).getOrElse { verifyErr ->
            if (verifyErr is OwnedMylistListIncompleteException) throw error
            throw verifyErr
        }
        if (ownedList.any { it.id == target.mylistId }) {
            throw error
        }

        verifySession(expectedSession, requireLoggedIn = false)
        val publicPage1 = pageApi.fetchPublicMylistPage(
            mylistId = target.mylistId,
            page = 1,
            pageSize = CollectionPageLoader.DEFAULT_PAGE_SIZE,
            sortOrder = sortOrder,
            sessionGeneration = gen,
        )
        loadPublicMylist(
            target = target,
            sortOrder = sortOrder,
            expectedSession = expectedSession,
            firstPageResult = publicPage1,
        ).getOrThrow()
    }

    private suspend fun loadSeries(
        target: VideoCollectionTarget.Series,
        sortOrder: VideoSortOrder?,
        expectedSession: SessionRequestGuard?,
    ): Result<LoadedVideoCollection> = suspendRunCatching {
        val gen = resolveSessionGeneration(expectedSession)
        val requestedSort = sortOrder ?: VideoSortOrder.REGISTERED_AT_ASC
        val loaded = CollectionPageLoader.loadSeries(
            target = target,
            requestedSortOrder = requestedSort,
            appliedSortOrder = requestedSort,
            availableSortOrders = VideoSortOrder.SERIES_SORT_ORDERS,
            fetchUnpaged = {
                suspendRunCatching {
                    if (expectedSession != null) verifySession(expectedSession, requireLoggedIn = false)
                    pageApi.fetchSeriesPage(target.seriesId, sessionGeneration = gen).getOrThrow()
                }
            },
            fetchPaged = { page, pageSize ->
                suspendRunCatching {
                    if (expectedSession != null) verifySession(expectedSession, requireLoggedIn = false)
                    pageApi.fetchSeriesPage(target.seriesId, page = page, pageSize = pageSize, sessionGeneration = gen).getOrThrow()
                }
            },
        ).getOrThrow()

        if (sortOrder != null) {
            loaded.copy(videos = loaded.videos.applySort(sortOrder))
        } else {
            loaded.copy(isSortOrderUnspecified = true)
        }
    }

    private suspend fun resolveOwnedVisibilityIfMissing(
        loaded: LoadedVideoCollection,
        mylistId: Long,
        expectedSession: SessionRequestGuard?,
    ): LoadedVideoCollection {
        val meta = loaded.metadata as? CollectionMetadata.Mylist ?: return loaded
        if (!meta.isOwned || meta.isPublicKnown) return loaded
        val result = fetchOwnedMylistsVerified(
            pageApi = pageApi,
            requireCompleteTotal = false,
            sessionGeneration = resolveSessionGeneration(expectedSession),
            verifyCookie = { verifySession(expectedSession, requireLoggedIn = true) },
        )
        result.exceptionOrNull()?.let { err ->
            if (err is CancellationException || err is com.github.stm7128.hycohyco.domain.session.SessionMismatchException) {
                throw err
            }
            return loaded
        }
        val matched = result.getOrNull()?.firstOrNull { it.id == mylistId } ?: return loaded
        return loaded.copy(
            metadata = meta.copy(
                mylist = meta.mylist.copy(isPublic = matched.isPublic),
                isPublicKnown = true,
            )
        )
    }

    private fun resolveSessionGeneration(expectedSession: SessionRequestGuard?): Long =
        expectedSession?.generation ?: sessionTracker?.state?.value?.generation ?: 0L

    private suspend fun verifySession(
        expectedSession: SessionRequestGuard?,
        requireLoggedIn: Boolean,
    ): String = resolveVerifiedSessionCookie(
        authPreferencesDataSource = authPreferencesDataSource,
        sessionTracker = sessionTracker,
        expectedSession = expectedSession,
        requireLoggedIn = requireLoggedIn,
    )
}
