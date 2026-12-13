package com.github.stm7128.hycohyco.data.repository

import com.github.stm7128.hycohyco.data.api.NicoTagApiClient
import com.github.stm7128.hycohyco.data.api.TagKeyExpiredException
import com.github.stm7128.hycohyco.domain.model.TagBatchMutationResult
import com.github.stm7128.hycohyco.domain.model.TagMutationOperation
import com.github.stm7128.hycohyco.domain.model.VideoTag
import com.github.stm7128.hycohyco.domain.util.suspendRunCatching
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** タグ編集キーの補完・期限切れリトライと順次実行を担当する */
internal class VideoTagMutationHelper(
    private val tagApiClient: NicoTagApiClient,
    private val watchDataCache: WatchDataCache
) {
    suspend fun mutateTag(
        videoId: String,
        operation: TagMutationOperation,
        tagEditKey: String?,
        resolveSessionCookie: suspend () -> String,
    ): List<VideoTag> = withEditSession(videoId, tagEditKey, resolveSessionCookie) {
        execute(operation)
    }

    suspend fun executeBatch(
        videoId: String,
        operations: List<TagMutationOperation>,
        initialTags: List<VideoTag>,
        tagEditKey: String?,
        resolveSessionCookie: suspend () -> String,
        onProgress: (TagBatchMutationResult) -> Unit = {}
    ): TagBatchMutationResult = withEditSession(videoId, tagEditKey, resolveSessionCookie) {
        var state = TagBatchMutationResult(initialTags, operations.size)
        for (operation in operations) {
            if (operation is TagMutationOperation.Delete &&
                state.tags.any { it.name == operation.tag.trim() && it.isLocked }
            ) {
                state = state.copy(skippedCount = state.skippedCount + 1)
            } else {
                val tags = suspendRunCatching { execute(operation) }.getOrElse { error ->
                    return@withEditSession state.copy(failureMessage = error.message ?: "タグの編集に失敗しました")
                }
                state = state.copy(tags = tags, completedCount = state.completedCount + 1)
            }
            onProgress(state)
        }
        state
    }

    private suspend fun <T> withEditSession(
        videoId: String,
        tagEditKey: String?,
        resolveSessionCookie: suspend () -> String,
        block: suspend EditSession.() -> T
    ): T {
        val initialCookie = resolveSessionCookie()
        require(initialCookie.isNotBlank()) { "タグを編集するにはニコニコアカウントへのログインが必要です" }
        val session = EditSession(videoId, tagEditKey, resolveSessionCookie)
        return try {
            session.block()
        } finally {
            // 中断や部分失敗の後も、次の詳細取得には最新のタグが必要。
            if (session.requestStarted) withContext(NonCancellable) { watchDataCache.invalidate() }
        }
    }

    private inner class EditSession(
        private val videoId: String,
        tagEditKey: String?,
        private val resolveSessionCookie: suspend () -> String,
    ) {
        private var editKey = tagEditKey?.takeIf { it.isNotBlank() }
        var requestStarted = false
            private set

        suspend fun execute(operation: TagMutationOperation): List<VideoTag> {
            val key = editKey ?: fetchEditKey(forceRefresh = false).also { editKey = it }
            return try {
                call(operation, key)
            } catch (_: TagKeyExpiredException) {
                val refreshedKey = fetchEditKey(forceRefresh = true).also { editKey = it }
                call(operation, refreshedKey)
            }
        }

        private suspend fun fetchEditKey(forceRefresh: Boolean): String {
            val cookie = resolveSessionCookie()
            return watchDataCache.getWatchData(videoId, cookie, forceRefresh).first.data?.tag?.edit?.editKey
                ?.takeIf { it.isNotBlank() }
                ?: throw IllegalStateException(
                    if (forceRefresh) "新しいタグ編集キーを取得できませんでした" else "タグ編集キーを取得できませんでした"
                )
        }

        private suspend fun call(operation: TagMutationOperation, key: String): List<VideoTag> {
            // バッチ中の連続操作でも未送信分ごとに現在セッション一致を再確認する
            val cookie = resolveSessionCookie()
            requestStarted = true
            return when (operation) {
                is TagMutationOperation.Add -> tagApiClient.addTag(videoId, operation.tag, key, cookie)
                is TagMutationOperation.Delete -> tagApiClient.deleteTag(videoId, operation.tag, key, cookie)
                is TagMutationOperation.SetLock ->
                    tagApiClient.setTagLock(videoId, operation.tag, operation.isLocked, key, cookie)
            }.getOrThrow()
        }
    }
}
