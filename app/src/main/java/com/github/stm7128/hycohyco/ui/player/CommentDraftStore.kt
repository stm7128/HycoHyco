package com.github.stm7128.hycohyco.ui.player

import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class CommentDraftKey(
    val accountKey: String,
    val videoId: String,
)

/**
 * コメント投稿シートの入力中テキストと装飾コマンドの下書き状態。
 */
data class CommentDraft(
    val body: String = "",
    val is184: Boolean = true,
    val positionCommand: String? = null,
    val sizeCommand: String? = null,
    val colorCommand: String? = null,
) {
    val isDefault: Boolean
        get() = body.isEmpty() &&
            is184 &&
            positionCommand == null &&
            sizeCommand == null &&
            colorCommand == null

    fun toCommands(): List<String> = buildList {
        if (is184) add("184")
        positionCommand?.let(::add)
        sizeCommand?.let(::add)
        colorCommand?.let(::add)
    }
}

internal fun resolveCommentAccountKey(guard: SessionRequestGuard): String =
    resolveCommentAccountKey(userId = guard.userId, isLoggedIn = guard.isLoggedIn)

internal fun resolveCommentAccountKey(userId: Long, isLoggedIn: Boolean): String =
    if (isLoggedIn && userId > 0L) "user:$userId" else "guest"

/**
 * `(accountKey, videoId)` 単位でコメント下書きを保持し、投稿成功時のみ対象動画を消去するストア。
 */
class CommentDraftStore {
    private val lock = Any()
    private val draftsMap = linkedMapOf<CommentDraftKey, CommentDraft>()
    private val _drafts = MutableStateFlow<Map<CommentDraftKey, CommentDraft>>(emptyMap())
    internal val drafts: StateFlow<Map<CommentDraftKey, CommentDraft>> = _drafts.asStateFlow()

    fun getDraft(accountKey: String, videoId: String): CommentDraft {
        if (accountKey.isBlank() || videoId.isBlank()) return CommentDraft()
        synchronized(lock) {
            return draftsMap[CommentDraftKey(accountKey, videoId)] ?: CommentDraft()
        }
    }

    fun saveDraft(accountKey: String, videoId: String, draft: CommentDraft) {
        if (accountKey.isBlank() || videoId.isBlank()) return
        synchronized(lock) {
            val key = CommentDraftKey(accountKey, videoId)
            if (draft.isDefault) {
                draftsMap.remove(key)
            } else {
                draftsMap[key] = draft
            }
            _drafts.value = draftsMap.toMap()
        }
    }

    fun clearDraft(accountKey: String, videoId: String) {
        if (accountKey.isBlank() || videoId.isBlank()) return
        synchronized(lock) {
            if (draftsMap.remove(CommentDraftKey(accountKey, videoId)) != null) {
                _drafts.value = draftsMap.toMap()
            }
        }
    }
}
