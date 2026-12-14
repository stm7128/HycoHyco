package com.github.stm7128.hycohyco.ui.user

import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch

/**
 * ユーザー詳細の初期データ（本人判定・プロフィール・シリーズ・マイリスト・フォロー状態）を並列ロードする。
 *
 * 動画・ショートの一覧取得は各自の [UserVideoPagingState] へ分離して並列実行する。
 */
internal suspend fun UserDetailState.executeInitialUserDetailLoad(
    expectedSession: SessionRequestGuard? = null,
) = coroutineScope {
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
    val seriesDeferred = async { repo.getOwnerSeries(userId) }
    val mylistsDeferred = async { repo.getOwnerPublicMylists(userId) }
    val followDeferred = async { interactionRepository?.isUserFollowed(userId, expectedSession = expectedSession) }

    val myUserId = myUserIdDeferred.await()
    isSelfUser = myUserId > 0L && myUserId == userId
    if (!isSelfUser) {
        followDeferred.await()?.onSuccess { followed ->
            if (expectedSession == null || accountSessionTracker?.matches(expectedSession) != false) {
                isFollowed = followed
            }
        }
    }
    profileDeferred.await().onSuccess { profile = it }
    seriesDeferred.await().onSuccess { seriesList = it }
    mylistsDeferred.await().onSuccess { mylists = it }
}

/**
 * ユーザー詳細画面のフォロー状態トグルを実行する。
 *
 * 二重送信を防止し、開始時の [SessionRequestGuard] を引き渡して成功時は `isFollowed` と
 * `profile.followerCount`（±1）を即時更新する。失敗時は `followFeedbackMessage` へ通知文を設定する。
 */
internal fun UserDetailState.toggleFollow() {
    if (userId <= 0L || isLoading || isSelfUser || isFollowSubmitting) return
    val repo = interactionRepository ?: run {
        followFeedbackMessage = "フォロー機能が利用できません"
        return
    }
    val guard = accountSessionTracker?.currentGuard()
    val wasFollowed = isFollowed
    isFollowSubmitting = true
    followFeedbackMessage = null

    coroutineScope.launch {
        try {
            val result = if (wasFollowed) {
                repo.unfollowUser(userId, expectedSession = guard)
            } else {
                repo.followUser(userId, expectedSession = guard)
            }
            if (guard != null && !accountSessionTracker.matches(guard)) return@launch
            if (result.isSuccess) {
                val nextFollowed = !wasFollowed
                isFollowed = nextFollowed
                val delta = if (wasFollowed) -1L else 1L
                profile = profile?.let {
                    it.copy(followerCount = (it.followerCount + delta).coerceAtLeast(0L))
                }
                onFollowChanged?.invoke(userId, nextFollowed)
            } else {
                val error = result.exceptionOrNull()
                followFeedbackMessage = error?.localizedMessage?.takeIf { it.isNotBlank() }
                    ?: "フォロー操作に失敗しました"
            }
        } finally {
            isFollowSubmitting = false
        }
    }
}

/** フォロー操作のエラー通知メッセージを消去する */
internal fun UserDetailState.dismissFollowFeedback() {
    followFeedbackMessage = null
}

/**
 * ユーザー詳細タブ（フォロー中・フォロワー等）共通の次ページ追加読み込みを実行する。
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
