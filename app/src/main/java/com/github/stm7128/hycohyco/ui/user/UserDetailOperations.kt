package com.github.stm7128.hycohyco.ui.user

import kotlinx.coroutines.launch

/**
 * ユーザー詳細画面のフォロー状態トグルを実行する。
 *
 * 二重送信を防止し、成功時は `isFollowed` と `profile.followerCount`（±1）を即時更新する。
 * 失敗時（未ログイン・ネットワークエラー等）は `followFeedbackMessage` へ通知文を設定する。
 */
internal fun UserDetailState.toggleFollow() {
    if (userId <= 0L || isSelfUser || isFollowSubmitting) return
    val repo = interactionRepository ?: run {
        followFeedbackMessage = "フォロー機能が利用できません"
        return
    }
    val wasFollowed = isFollowed
    isFollowSubmitting = true
    followFeedbackMessage = null

    coroutineScope.launch {
        val result = if (wasFollowed) repo.unfollowUser(userId) else repo.followUser(userId)
        result.fold(
            onSuccess = {
                isFollowed = !wasFollowed
                val delta = if (wasFollowed) -1L else 1L
                profile = profile?.let {
                    it.copy(followerCount = (it.followerCount + delta).coerceAtLeast(0L))
                }
                isFollowSubmitting = false
            },
            onFailure = { error ->
                isFollowSubmitting = false
                followFeedbackMessage = error.localizedMessage?.takeIf { it.isNotBlank() }
                    ?: "フォロー操作に失敗しました"
            }
        )
    }
}

/** フォロー操作のエラー通知メッセージを消去する */
internal fun UserDetailState.dismissFollowFeedback() {
    followFeedbackMessage = null
}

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
                        onAppended(
                            currentItems + newItems.filterNot { keySelector(it) in existingKeys },
                            nextPage
                        )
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
