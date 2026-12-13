package com.github.stm7128.hycohyco.ui.player

import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import com.github.stm7128.hycohyco.player.danmaku.DanmakuRenderPipeline
import com.github.stm7128.hycohyco.player.danmaku.DanmakuScaleMetrics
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
    expectedPlayGeneration: Long = requestCoordinator.playbackGeneration,
) {
    val guard = expectedSession ?: currentSessionGuard()
    fun isTargetCurrent(): Boolean =
        isSessionCurrent(guard) && requestCoordinator.isVideoGenerationCurrent(videoId, expectedPlayGeneration)

    if (!isTargetCurrent()) return
    val result = videoRepository.getVideoComments(videoId, whenTimestampSec, expectedSession = guard)
    if (!isTargetCurrent()) return
    if (result.isFailure) {
        updatePlayerUiState { current ->
            if (!isTargetCurrent()) return@updatePlayerUiState current
            current.copy(
                isCommentLoading = false,
                userFeedbackMessage = "コメント取得失敗: ${result.exceptionOrNull()?.localizedMessage ?: "エラー"}"
            )
        }
        return
    }
    val rawComments = result.getOrDefault(emptyList())
    val ngSnapshot = uiState.value.ngConfig
    val settingsSnapshot = uiState.value.danmakuSettings
    val isPortrait = DanmakuRenderPipeline.isPortraitVideo(videoId)
    val renderItems = withContext(Dispatchers.Default) {
        DanmakuRenderPipeline.filterAndBuild(
            rawComments = rawComments,
            ngConfig = ngSnapshot,
            settings = settingsSnapshot,
            isPortraitMode = isPortrait,
        )
    }
    if (!isTargetCurrent()) return
    danmakuRecomputeJob?.cancel(); danmakuRecomputeJob = null
    danmakuLayoutGeneration++
    updatePlayerUiState { current ->
        if (!isTargetCurrent()) return@updatePlayerUiState current
        val finalRenderItems = if (current.ngConfig == ngSnapshot &&
            !DanmakuScaleMetrics.layoutKeyChanged(settingsSnapshot, current.danmakuSettings)
        ) {
            renderItems
        } else {
            DanmakuRenderPipeline.filterAndBuild(
                rawComments = rawComments,
                ngConfig = current.ngConfig,
                settings = current.danmakuSettings,
                isPortraitMode = isPortrait,
            )
        }
        current.copy(
            comments = rawComments,
            danmakuRenderItems = finalRenderItems,
            isCommentLoading = false,
            pastLogDateLabel = pastLogDateLabel,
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
    val playGen = requestCoordinator.playbackGeneration
    commentLoadJob?.cancel()
    commentLoadJob = scope.launch {
        updatePlayerUiState { it.copy(isCommentLoading = true) }
        loadCommentsWithTimestamp(
            videoId = detail.id,
            whenTimestampSec = timestampSec,
            pastLogDateLabel = dateLabel,
            expectedSession = guard,
            expectedPlayGeneration = playGen,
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
    val playGen = requestCoordinator.playbackGeneration
    commentLoadJob?.cancel()
    commentLoadJob = scope.launch {
        updatePlayerUiState { it.copy(isCommentLoading = true) }
        loadCommentsWithTimestamp(
            videoId = detail.id,
            whenTimestampSec = null,
            pastLogDateLabel = null,
            expectedSession = guard,
            expectedPlayGeneration = playGen,
        )
    }
}
