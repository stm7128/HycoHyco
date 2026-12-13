package com.github.stm7128.hycohyco.ui.player

import com.github.stm7128.hycohyco.domain.model.CommentCommandParser
import com.github.stm7128.hycohyco.domain.model.CommentItem
import com.github.stm7128.hycohyco.player.danmaku.DanmakuRenderPipeline
import com.github.stm7128.hycohyco.player.danmaku.DanmakuScaleMetrics
import com.github.stm7128.hycohyco.player.model.currentPositionMs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** コメント入力ボトムシートの表示/非表示を切り替える */
fun PlayerViewModel.toggleCommentInputSheet(visible: Boolean) {
    updatePlayerUiState {
        val draft = activeVideoId?.let(::currentCommentDraft) ?: it.activeCommentDraft
        it.copy(
            isCommentInputSheetVisible = visible,
            activeCommentDraft = if (visible) draft else it.activeCommentDraft,
        )
    }
}

/** 現在のアカウント×動画の下書きを更新して永続化する */
fun PlayerViewModel.updateCommentDraft(draft: CommentDraft) {
    val videoId = activeVideoId ?: return
    val guard = currentSessionGuard()
    if (!guard.isLoggedIn) return
    commentDraftStore.saveDraft(resolveCommentAccountKey(guard), videoId, draft)
    updatePlayerUiState { it.copy(activeCommentDraft = draft) }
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

    val guard = currentSessionGuard()
    if (!guard.isLoggedIn) {
        updatePlayerUiState { it.copy(userFeedbackMessage = "コメントを投稿するにはログインが必要です") }
        return
    }
    val accountKey = resolveCommentAccountKey(guard)
    val targetVideoId = detail.id
    val playGen = requestCoordinator.playbackGeneration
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
    val initialSettings = uiState.value.danmakuSettings
    val isPortrait = DanmakuRenderPipeline.isPortraitVideo(targetVideoId)
    danmakuRecomputeJob?.cancel(); danmakuRecomputeJob = null
    danmakuLayoutGeneration++

    updatePlayerUiState {
        it.copy(
            comments = optimisticList,
            danmakuRenderItems = DanmakuRenderPipeline.filterAndBuild(
                rawComments = optimisticList,
                ngConfig = initialNgConfig,
                settings = initialSettings,
                isPortraitMode = isPortrait,
            ),
            isCommentSubmitting = true,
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
                val snapshotSettings = snapshot.danmakuSettings

                val newRenderItems = withContext(Dispatchers.Default) {
                    DanmakuRenderPipeline.filterAndBuild(
                        rawComments = finalComments,
                        ngConfig = snapshot.ngConfig,
                        settings = snapshotSettings,
                        isPortraitMode = isPortrait,
                    )
                }
                if (!isStillCurrent()) return@launch
                commentDraftStore.clearDraft(accountKey, targetVideoId)
                danmakuRecomputeJob?.cancel(); danmakuRecomputeJob = null
                danmakuLayoutGeneration++
                updatePlayerUiState { current ->
                    if (!isStillCurrent()) return@updatePlayerUiState current
                    val latestList = current.comments.map {
                        if (it.id == tempId) realComment.copy(isMyComment = true) else it
                    }.sortedBy { it.vposMs }
                    val canReuse = latestList == finalComments &&
                        current.ngConfig == snapshot.ngConfig &&
                        !DanmakuScaleMetrics.layoutKeyChanged(snapshotSettings, current.danmakuSettings)
                    val latestRender = if (canReuse) {
                        newRenderItems
                    } else {
                        DanmakuRenderPipeline.filterAndBuild(
                            rawComments = latestList,
                            ngConfig = current.ngConfig,
                            settings = current.danmakuSettings,
                            isPortraitMode = isPortrait,
                        )
                    }
                    current.copy(
                        comments = latestList,
                        danmakuRenderItems = latestRender,
                        isCommentSubmitting = false,
                        isCommentInputSheetVisible = false,
                        activeCommentDraft = CommentDraft(),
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
    danmakuRecomputeJob?.cancel(); danmakuRecomputeJob = null
    danmakuLayoutGeneration++
    updatePlayerUiState { current ->
        val restored = current.comments.filterNot { it.id == tempId }
        val restoredRenderItems = DanmakuRenderPipeline.filterAndBuild(
            rawComments = restored,
            ngConfig = current.ngConfig,
            settings = current.danmakuSettings,
            isPortraitMode = DanmakuRenderPipeline.isPortraitVideo(videoId),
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

    val isPortrait = DanmakuRenderPipeline.isPortraitVideo(targetVideoId)
    danmakuRecomputeJob?.cancel(); danmakuRecomputeJob = null
    danmakuLayoutGeneration++

    // 0ms 即時ローカル消去
    updatePlayerUiState { current ->
        val remaining = current.comments.filterNot { it.id == comment.id }
        val render = DanmakuRenderPipeline.filterAndBuild(
            rawComments = remaining,
            ngConfig = current.ngConfig,
            settings = current.danmakuSettings,
            isPortraitMode = isPortrait,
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
            val snapshotSettings = snapshot.danmakuSettings
            val restoredRender = withContext(Dispatchers.Default) {
                DanmakuRenderPipeline.filterAndBuild(
                    rawComments = restoredSnapshotList,
                    ngConfig = snapshot.ngConfig,
                    settings = snapshotSettings,
                    isPortraitMode = isPortrait,
                )
            }
            if (!isStillCurrent()) return@launch
            danmakuRecomputeJob?.cancel(); danmakuRecomputeJob = null
            danmakuLayoutGeneration++
            updatePlayerUiState { current ->
                if (!isStillCurrent()) return@updatePlayerUiState current
                val latestList = insertRestoredComment(current.comments, comment)
                val canReuse = latestList == restoredSnapshotList &&
                    current.ngConfig == snapshot.ngConfig &&
                    !DanmakuScaleMetrics.layoutKeyChanged(snapshotSettings, current.danmakuSettings)
                val finalRender = if (canReuse) {
                    restoredRender
                } else {
                    DanmakuRenderPipeline.filterAndBuild(
                        rawComments = latestList,
                        ngConfig = current.ngConfig,
                        settings = current.danmakuSettings,
                        isPortraitMode = isPortrait,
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
