package com.github.stm7128.hycohyco.ui.player

import com.github.stm7128.hycohyco.domain.model.CommentNgFilter
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import com.github.stm7128.hycohyco.player.danmaku.DanmakuLayoutEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * PlayerViewModel の過去ログコメント取得・切替操作拡張
 */
internal suspend fun PlayerViewModel.loadCommentsWithTimestamp(
    videoId: String,
    whenTimestampSec: Long? = null,
    pastLogDateLabel: String? = null,
    expectedSession: SessionRequestGuard? = null,
) {
    val result = videoRepository.getVideoComments(videoId, whenTimestampSec, expectedSession = expectedSession)
    if (result.isFailure) {
        updatePlayerUiState {
            it.copy(
                isCommentLoading = false,
                userFeedbackMessage = "コメント取得失敗: ${result.exceptionOrNull()?.localizedMessage ?: "エラー"}"
            )
        }
        return
    }
    val rawComments = result.getOrDefault(emptyList())
    val renderItems = withContext(Dispatchers.Default) {
        DanmakuLayoutEngine.buildRenderItems(CommentNgFilter.filter(rawComments, uiState.value.ngConfig), isPortraitMode = videoId.startsWith("ss", true))
    }
    updatePlayerUiState {
        it.copy(
            comments = rawComments,
            danmakuRenderItems = renderItems,
            isCommentLoading = false,
            pastLogDateLabel = pastLogDateLabel
        )
    }
}

/**
 * 指定された UNIX 秒時点の過去ログコメントを取得し、弾幕・リストを差し替える
 */
fun PlayerViewModel.loadPastComments(timestampSec: Long, dateLabel: String) {
    val detail = uiState.value.videoDetail ?: return
    if (uiState.value.isOfflineMode) {
        updatePlayerUiState { it.copy(userFeedbackMessage = "オフライン再生中は過去ログを取得できません") }
        return
    }
    val guard = currentSessionGuard()
    scope.launch {
        updatePlayerUiState { it.copy(isCommentLoading = true) }
        loadCommentsWithTimestamp(
            videoId = detail.id,
            whenTimestampSec = timestampSec,
            pastLogDateLabel = dateLabel,
            expectedSession = guard,
        )
    }
}

/**
 * 過去ログ表示を解除し、最新のコメントを再取得する
 */
fun PlayerViewModel.resetToLatestComments() {
    val detail = uiState.value.videoDetail ?: return
    if (uiState.value.pastLogDateLabel == null) return
    val guard = currentSessionGuard()
    scope.launch {
        updatePlayerUiState { it.copy(isCommentLoading = true) }
        loadCommentsWithTimestamp(
            videoId = detail.id,
            whenTimestampSec = null,
            pastLogDateLabel = null,
            expectedSession = guard,
        )
    }
}
