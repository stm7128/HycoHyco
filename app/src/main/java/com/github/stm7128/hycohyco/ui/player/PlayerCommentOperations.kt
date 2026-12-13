package com.github.stm7128.hycohyco.ui.player

import com.github.stm7128.hycohyco.domain.model.CommentCommandParser
import com.github.stm7128.hycohyco.domain.model.CommentItem
import com.github.stm7128.hycohyco.domain.model.CommentNgFilter
import com.github.stm7128.hycohyco.player.danmaku.DanmakuLayoutEngine
import com.github.stm7128.hycohyco.player.model.currentPositionMs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** コメント入力ボトムシートの表示/非表示を切り替える */
fun PlayerViewModel.toggleCommentInputSheet(visible: Boolean) {
    updatePlayerUiState { it.copy(isCommentInputSheetVisible = visible) }
}

/**
 * 現在の動画・再生位置に対してコメントを投稿する (0ms 即時ローカル反映)
 */
fun PlayerViewModel.submitComment(body: String, commands: List<String>) {
    val detail = uiState.value.videoDetail ?: return
    val threadId = detail.defaultThreadId ?: run {
        updatePlayerUiState { it.copy(userFeedbackMessage = "コメントスレッドが見つかりません") }
        return
    }
    val serverUrl = detail.nvCommentServer ?: "https://public.nvcomment.nicovideo.jp"
    if (body.isBlank() || uiState.value.isCommentSubmitting) return

    val targetVideoId = detail.id
    val playGen = requestCoordinator.playbackGeneration
    val guard = currentSessionGuard()
    val currentVpos = uiState.value.playbackState.currentPositionMs
    val tempId = "temp_my_${System.currentTimeMillis()}"
    val parsed = CommentCommandParser.parse(commands)

    val optimisticComment = CommentItem(
        id = tempId,
        no = 0L,
        vposMs = currentVpos,
        body = body,
        position = parsed.position,
        size = parsed.size,
        colorInt = parsed.colorInt,
        font = parsed.font,
        isTranslucent = parsed.isTranslucent,
        is184 = parsed.is184,
        isMyComment = true,
    )

    val optimisticList = (uiState.value.comments + optimisticComment).sortedBy { it.vposMs }
    val initialNgConfig = uiState.value.ngConfig

    updatePlayerUiState {
        it.copy(
            comments = optimisticList,
            danmakuRenderItems = DanmakuLayoutEngine.buildRenderItems(
                CommentNgFilter.filter(optimisticList, initialNgConfig),
                isPortraitMode = targetVideoId.startsWith("ss", true),
            ),
            isCommentSubmitting = true,
            isCommentInputSheetVisible = false,
        )
    }

    fun isStillCurrent(): Boolean =
        isSessionCurrent(guard) && requestCoordinator.isVideoGenerationCurrent(targetVideoId, playGen)

    commentSubmitJob?.cancel()
    commentSubmitJob = scope.launch {
        try {
            val repo = interactionRepository
            if (repo == null) {
                if (isStillCurrent()) rollbackComment(tempId, targetVideoId, "機能が利用できません")
                return@launch
            }

            repo.postComment(
                videoId = targetVideoId,
                threadId = threadId,
                serverUrl = serverUrl,
                body = body,
                commands = commands,
                vposMs = currentVpos,
                expectedSession = guard,
            ).onSuccess { realComment ->
                if (!isStillCurrent()) return@launch
                val snapshot = uiState.value
                val finalComments = snapshot.comments.map {
                    if (it.id == tempId) realComment.copy(isMyComment = true) else it
                }.sortedBy { it.vposMs }

                val newRenderItems = withContext(Dispatchers.Default) {
                    DanmakuLayoutEngine.buildRenderItems(
                        CommentNgFilter.filter(finalComments, snapshot.ngConfig),
                        isPortraitMode = targetVideoId.startsWith("ss", true),
                    )
                }
                if (!isStillCurrent()) return@launch
                updatePlayerUiState { current ->
                    if (!isStillCurrent()) return@updatePlayerUiState current
                    val latestList = current.comments.map {
                        if (it.id == tempId) realComment.copy(isMyComment = true) else it
                    }.sortedBy { it.vposMs }
                    val latestRender = if (latestList == finalComments && current.ngConfig == snapshot.ngConfig) {
                        newRenderItems
                    } else {
                        DanmakuLayoutEngine.buildRenderItems(
                            CommentNgFilter.filter(latestList, current.ngConfig),
                            isPortraitMode = targetVideoId.startsWith("ss", true),
                        )
                    }
                    current.copy(
                        comments = latestList,
                        danmakuRenderItems = latestRender,
                        isCommentSubmitting = false,
                    )
                }
            }.onFailure { error ->
                if (!isStillCurrent()) return@launch
                rollbackComment(tempId, targetVideoId, "コメント投稿失敗: ${error.localizedMessage ?: "エラー"}")
            }
        } finally {
            if (isStillCurrent() && uiState.value.isCommentSubmitting) {
                updatePlayerUiState { it.copy(isCommentSubmitting = false) }
            }
        }
    }
}

/** 自コメント投稿失敗時のロールバック消去 */
private fun PlayerViewModel.rollbackComment(
    tempId: String,
    videoId: String,
    errorMsg: String,
) {
    updatePlayerUiState { current ->
        val restored = current.comments.filterNot { it.id == tempId }
        val restoredRenderItems = DanmakuLayoutEngine.buildRenderItems(
            CommentNgFilter.filter(restored, current.ngConfig),
            isPortraitMode = videoId.startsWith("ss", true),
        )
        current.copy(
            comments = restored,
            danmakuRenderItems = restoredRenderItems,
            isCommentSubmitting = false,
            userFeedbackMessage = errorMsg,
        )
    }
}

/**
 * 自分が投稿したコメントを削除する
 */
fun PlayerViewModel.deleteComment(comment: CommentItem) {
    val detail = uiState.value.videoDetail ?: return
    val threadId = detail.defaultThreadId ?: return
    val serverUrl = detail.nvCommentServer ?: "https://public.nvcomment.nicovideo.jp"
    val repo = interactionRepository ?: run {
        updatePlayerUiState { it.copy(userFeedbackMessage = "機能が利用できません") }
        return
    }

    val targetVideoId = detail.id
    val playGen = requestCoordinator.playbackGeneration
    val guard = currentSessionGuard()

    fun isStillCurrent(): Boolean =
        isSessionCurrent(guard) && requestCoordinator.isVideoGenerationCurrent(targetVideoId, playGen)

    // 0ms 即時ローカル消去
    updatePlayerUiState { current ->
        val remaining = current.comments.filterNot { it.id == comment.id }
        val render = DanmakuLayoutEngine.buildRenderItems(
            CommentNgFilter.filter(remaining, current.ngConfig),
            isPortraitMode = targetVideoId.startsWith("ss", true),
        )
        current.copy(comments = remaining, danmakuRenderItems = render)
    }

    val job = scope.launch {
        repo.deleteComment(
            videoId = targetVideoId,
            threadId = threadId,
            serverUrl = serverUrl,
            commentId = comment.id,
            commentNo = comment.no,
            expectedSession = guard,
        ).onFailure { error ->
            if (!isStillCurrent()) return@launch
            val snapshot = uiState.value
            val restoredSnapshotList = insertRestoredComment(snapshot.comments, comment)
            val restoredRender = withContext(Dispatchers.Default) {
                DanmakuLayoutEngine.buildRenderItems(
                    CommentNgFilter.filter(restoredSnapshotList, snapshot.ngConfig),
                    isPortraitMode = targetVideoId.startsWith("ss", true),
                )
            }
            if (!isStillCurrent()) return@launch
            updatePlayerUiState { current ->
                if (!isStillCurrent()) return@updatePlayerUiState current
                val latestList = insertRestoredComment(current.comments, comment)
                val finalRender = if (latestList == restoredSnapshotList && current.ngConfig == snapshot.ngConfig) {
                    restoredRender
                } else {
                    DanmakuLayoutEngine.buildRenderItems(
                        CommentNgFilter.filter(latestList, current.ngConfig),
                        isPortraitMode = targetVideoId.startsWith("ss", true),
                    )
                }
                current.copy(
                    comments = latestList,
                    danmakuRenderItems = finalRender,
                    userFeedbackMessage = "コメント削除失敗: ${error.localizedMessage ?: "エラー"}",
                )
            }
        }
    }
    commentDeleteJobs.add(job)
    job.invokeOnCompletion { commentDeleteJobs.remove(job) }
}

private fun insertRestoredComment(
    current: List<CommentItem>,
    comment: CommentItem,
): List<CommentItem> {
    if (current.any { it.id == comment.id }) return current
    return (current + comment).sortedWith(compareBy<CommentItem> { it.vposMs }.thenBy { it.no })
}
