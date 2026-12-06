package com.github.stm7128.hycohyco.ui.user

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch

/**
 * ユーザー詳細の初期データ（本人判定・プロフィール・動画・ショート・シリーズ・マイリスト）を並列ロードする。
 */
internal suspend fun UserDetailState.executeInitialUserDetailLoad() = coroutineScope {
    val myUserIdDeferred = async {
        try {
            authRepository?.userSession?.firstOrNull()?.userId ?: 0L
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            0L
        }
    }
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
            hasMoreVideos = hasMoreFromInitialVideoPage(page.videos.size, page.totalCount)
        },
        onFailure = { hasMoreVideos = false }
    )
    shortsDeferred.await().fold(
        onSuccess = { page ->
            shorts = page.videos
            shortsTotalCount = page.totalCount
            hasMoreShorts = hasMoreFromInitialVideoPage(page.videos.size, page.totalCount)
        },
        onFailure = { hasMoreShorts = false }
    )
    seriesDeferred.await().onSuccess { seriesList = it }
    mylistsDeferred.await().onSuccess { mylists = it }
}

/**
 * ユーザー詳細画面のフォロー状態トグルを実行する。
 *
 * 二重送信を防止し、成功時は `isFollowed` と `profile.followerCount`（±1）を即時更新する。
 * 失敗時（未ログイン・ネットワークエラー等）は `followFeedbackMessage` へ通知文を設定する。
 */
internal fun UserDetailState.toggleFollow() {
    if (userId <= 0L || isLoading || isSelfUser || isFollowSubmitting) return
    val repo = interactionRepository ?: run {
        followFeedbackMessage = "フォロー機能が利用できません"
        return
    }
    val wasFollowed = isFollowed
    isFollowSubmitting = true
    followFeedbackMessage = null

    coroutineScope.launch {
        try {
            val result = if (wasFollowed) repo.unfollowUser(userId) else repo.followUser(userId)
            result.fold(
                onSuccess = {
                    val nextFollowed = !wasFollowed
                    isFollowed = nextFollowed
                    val delta = if (wasFollowed) -1L else 1L
                    profile = profile?.let {
                        it.copy(followerCount = (it.followerCount + delta).coerceAtLeast(0L))
                    }
                    onFollowChanged?.invoke(userId, nextFollowed)
                },
                onFailure = { error ->
                    followFeedbackMessage = error.localizedMessage?.takeIf { it.isNotBlank() }
                        ?: "フォロー操作に失敗しました"
                }
            )
        } finally {
            isFollowSubmitting = false
        }
    }
}

/** フォロー操作のエラー通知メッセージを消去する */
internal fun UserDetailState.dismissFollowFeedback() {
    followFeedbackMessage = null
}

/** `totalCount` 欠損・更新時の安全なマージ */
internal fun mergeUserVideoTotalCount(current: Int?, incoming: Int?): Int? = when {
    incoming != null && current != null -> maxOf(current, incoming)
    incoming != null -> incoming
    else -> current
}

/** 初回ロード結果から次ページ有無を判定する（`totalCount` 欠損時は動画があれば続行許可） */
internal fun hasMoreFromInitialVideoPage(videosCount: Int, totalCount: Int?): Boolean =
    videosCount > 0 && (totalCount == null || videosCount < totalCount)

/** 既知の総数に対してまだ未取得件数が残っているか判定する */
internal fun hasRemainingByTotalCount(loadedCount: Int, totalCount: Int?): Boolean =
    totalCount != null && loadedCount < totalCount

/**
 * ユーザー詳細タブ（動画・ショート・フォロー中・フォロワー）共通の次ページ追加読み込みを実行する。
 */
internal fun <T, K> UserDetailState.loadNextUserDetailPage(
    currentItems: List<T>,
    currentPage: Int,
    pageSize: Int,
    isLoadingMore: Boolean,
    hasMore: Boolean,
    setLoadingMore: (Boolean) -> Unit,
    setHasMore: (Boolean) -> Unit,
    keySelector: (T) -> K,
    fetchPage: suspend (Int) -> Result<List<T>>,
    hasRemainingByTotal: () -> Boolean = { false },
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
                        val appended = newItems.filterNot { keySelector(it) in existingKeys }
                        if (appended.isEmpty()) {
                            setHasMore(false)
                        } else {
                            onAppended(currentItems + appended, nextPage)
                            if (newItems.size < pageSize && !hasRemainingByTotal()) {
                                setHasMore(false)
                            }
                        }
                    }
                },
                onFailure = { setHasMore(false) }
            )
        } finally {
            setLoadingMore(false)
        }
    }
}
