package com.github.stm7128.hycohyco.ui.player

import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import com.github.stm7128.hycohyco.player.danmaku.DanmakuFontRegistry
import com.github.stm7128.hycohyco.player.danmaku.DanmakuRenderPipeline
import com.github.stm7128.hycohyco.player.danmaku.DanmakuScaleMetrics
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * PlayerViewModel の過去ログコメント取得・切替操作拡張
 */
internal fun PlayerViewModel.launchCommentLoad(
    videoId: String,
    whenTimestampSec: Long? = null,
    pastLogDateLabel: String? = null,
    expectedSession: SessionRequestGuard? = null,
    expectedPlayGeneration: Long = requestCoordinator.playbackGeneration,
    showLoading: Boolean = false,
) {
    val expectedCommentGeneration = commentLoadGeneration.incrementAndGet()
    commentLoadJob?.cancel()
    if (showLoading) {
        updatePlayerUiState { it.copy(isCommentLoading = true) }
    }
    commentLoadJob = scope.launch {
        loadCommentsWithTimestamp(
            videoId = videoId,
            whenTimestampSec = whenTimestampSec,
            pastLogDateLabel = pastLogDateLabel,
            expectedSession = expectedSession,
            expectedPlayGeneration = expectedPlayGeneration,
            expectedCommentGeneration = expectedCommentGeneration,
        )
    }
}

internal suspend fun PlayerViewModel.loadCommentsWithTimestamp(
    videoId: String,
    whenTimestampSec: Long? = null,
    pastLogDateLabel: String? = null,
    expectedSession: SessionRequestGuard? = null,
    expectedPlayGeneration: Long = requestCoordinator.playbackGeneration,
    expectedCommentGeneration: Long = commentLoadGeneration.get(),
) {
    val guard = expectedSession ?: currentSessionGuard()
    fun isTargetCurrent(): Boolean =
        commentLoadGeneration.get() == expectedCommentGeneration &&
            isSessionCurrent(guard) &&
            requestCoordinator.isVideoGenerationCurrent(videoId, expectedPlayGeneration)

    if (!isTargetCurrent()) return
    val result = videoRepository.getVideoComments(videoId, whenTimestampSec, expectedSession = guard)
    coroutineContext.ensureActive()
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
    val fontRevisionSnapshot = DanmakuFontRegistry.revision.value
    val isPortrait = DanmakuRenderPipeline.isPortraitVideo(videoId)
    val contentLengthMs = uiState.value.videoDetail?.durationSeconds?.takeIf { it > 0L }?.times(1000L)
    val renderItems = withContext(danmakuDispatcher) {
        DanmakuRenderPipeline.filterAndBuild(
            rawComments = rawComments,
            ngConfig = ngSnapshot,
            settings = settingsSnapshot,
            isPortraitMode = isPortrait,
            contentLengthMs = contentLengthMs,
        )
    }
    coroutineContext.ensureActive()
    if (!isTargetCurrent()) return
    danmakuRecomputeJob?.cancel(); danmakuRecomputeJob = null
    danmakuLayoutGeneration++
    var needsRecompute = false
    updatePlayerUiState { current ->
        if (!isTargetCurrent()) return@updatePlayerUiState current
        val snapshotMatches = current.ngConfig == ngSnapshot &&
            DanmakuFontRegistry.revision.value == fontRevisionSnapshot &&
            !DanmakuScaleMetrics.layoutKeyChanged(settingsSnapshot, current.danmakuSettings)
        needsRecompute = !snapshotMatches
        current.copy(
            comments = rawComments,
            danmakuRenderItems = if (snapshotMatches) renderItems else current.danmakuRenderItems,
            isCommentLoading = false,
            pastLogDateLabel = pastLogDateLabel,
        )
    }
    if (needsRecompute && isTargetCurrent()) {
        launchDanmakuRecompute()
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
    launchCommentLoad(
        videoId = detail.id,
        whenTimestampSec = timestampSec,
        pastLogDateLabel = dateLabel,
        expectedSession = guard,
        expectedPlayGeneration = playGen,
        showLoading = true,
    )
}

/**
 * 過去ログ表示を解除し、最新のコメントを再取得する
 */
fun PlayerViewModel.resetToLatestComments() {
    val detail = uiState.value.videoDetail ?: return
    if (uiState.value.pastLogDateLabel == null) return
    val guard = currentSessionGuard()
    val playGen = requestCoordinator.playbackGeneration
    launchCommentLoad(
        videoId = detail.id,
        whenTimestampSec = null,
        pastLogDateLabel = null,
        expectedSession = guard,
        expectedPlayGeneration = playGen,
        showLoading = true,
    )
}
