package com.github.stm7128.hycohyco.ui.player

import com.github.stm7128.hycohyco.domain.model.CommentNgConfig
import com.github.stm7128.hycohyco.domain.model.VideoDetail
import com.github.stm7128.hycohyco.domain.model.clearAccountOwnership
import com.github.stm7128.hycohyco.domain.usecase.OfflinePlaybackData
import com.github.stm7128.hycohyco.player.PlaybackEngine
import com.github.stm7128.hycohyco.player.danmaku.DanmakuDisplaySettings
import com.github.stm7128.hycohyco.player.danmaku.DanmakuFontRegistry
import com.github.stm7128.hycohyco.player.danmaku.DanmakuRenderPipeline
import com.github.stm7128.hycohyco.player.danmaku.DanmakuScaleMetrics
import com.github.stm7128.hycohyco.ui.common.video.VideoTagEditState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * オフライン再生の準備と実行を補助するヘルパークラス
 */
object PlayerOfflinePlaybackHelper {

    /**
     * オフライン動画用の擬似 VideoDetail を生成
     */
    fun createOfflineVideoDetail(offline: OfflinePlaybackData): VideoDetail {
        return VideoDetail(
            id = offline.videoId,
            title = offline.title,
            description = "【完全オフライン再生中】\n保存されたメディアと弾幕コメントをローカルから再生しています。",
            durationSeconds = offline.durationMs / 1000,
            thumbnailUrl = "",
            viewCount = 0L,
            commentCount = offline.comments.size.toLong(),
            mylistCount = 0L,
            likeCount = 0L,
            ownerName = offline.ownerName
        )
    }

    /**
     * オフラインコメントの弾幕アイテムを生成
     */
    suspend fun buildOfflineDanmaku(
        offline: OfflinePlaybackData,
        ngConfig: CommentNgConfig,
        danmakuSettings: DanmakuDisplaySettings = DanmakuDisplaySettings(),
    ) = withContext(Dispatchers.Default) {
        DanmakuRenderPipeline.filterAndBuild(
            rawComments = offline.comments.map { it.clearAccountOwnership() },
            ngConfig = ngConfig,
            settings = danmakuSettings,
            isPortraitMode = DanmakuRenderPipeline.isPortraitVideo(offline.videoId),
            contentLengthMs = offline.durationMs.takeIf { it > 0L },
        )
    }

    /**
     * オフラインメディアの再生をマネージャーに指示
     */
    suspend fun startOfflinePlayback(
        playbackManager: PlaybackEngine,
        offline: OfflinePlaybackData,
        transitionToken: Long? = null,
    ): Boolean = playbackManager.prepareAndPlayLocal(
        videoFilePath = offline.videoFilePath,
        audioFilePath = offline.audioFilePath,
        title = offline.title,
        artist = offline.ownerName,
        masterPlaylistPath = offline.masterPlaylistPath,
        durationMs = offline.durationMs,
        videoId = offline.videoId,
        transitionToken = transitionToken,
    )

    /**
     * オフライン動画再生シーケンスを実行
     */
    suspend fun playOffline(
        viewModel: PlayerViewModel,
        offline: OfflinePlaybackData,
        initialPositionMs: Long? = null,
        transitionToken: Long? = null,
        isStillCurrent: () -> Boolean = { true },
        onPrepared: () -> Unit = {},
    ) {
        // コメント数が多い場合に備え、所有情報の除去もメインスレッド外で行う
        val cleanedComments = withContext(Dispatchers.Default) {
            offline.comments.map { it.clearAccountOwnership() }
        }
        if (!isStillCurrent()) return
        val sanitizedOffline = offline.copy(comments = cleanedComments)
        val fakeDetail = createOfflineVideoDetail(sanitizedOffline)
        val ngSnapshot = viewModel.uiState.value.ngConfig
        val settingsSnapshot = viewModel.uiState.value.danmakuSettings
        val fontRevisionSnapshot = DanmakuFontRegistry.revision.value
        val renderItems = buildOfflineDanmaku(sanitizedOffline, ngSnapshot, settingsSnapshot)
        if (!isStillCurrent()) return
        viewModel.tagMutationJob?.cancel()
        viewModel.storyboardLoadJob?.cancel(); viewModel.storyboardLoadJob = null
        viewModel.danmakuRecomputeJob?.cancel(); viewModel.danmakuRecomputeJob = null
        viewModel.danmakuLayoutGeneration++
        var needsRecompute = false
        viewModel.updatePlayerUiState { current ->
            val canReuse = current.ngConfig == ngSnapshot &&
                DanmakuFontRegistry.revision.value == fontRevisionSnapshot &&
                !DanmakuScaleMetrics.layoutKeyChanged(settingsSnapshot, current.danmakuSettings)
            // 構築中に設定が変わった場合はメインスレッドで再計算せず、
            // 状態反映後に非同期再計算へ委ねる
            needsRecompute = !canReuse
            current.copy(
                videoDetail = fakeDetail,
                isOfflineMode = true,
                tagEditState = VideoTagEditState(),
                comments = cleanedComments,
                // 再計算完了までは前動画の弾幕を残さない
                danmakuRenderItems = if (canReuse) renderItems else emptyList(),
                isCommentLoading = false,
                storyboard = null,
            )
        }
        if (needsRecompute && isStillCurrent()) viewModel.launchDanmakuRecompute()
        val prepared = startOfflinePlayback(viewModel.playbackManager, offline, transitionToken)
        if (!prepared) {
            if (isStillCurrent()) {
                transitionToken?.let { viewModel.playbackManager.abortTransition(it) }
                viewModel.updatePlayerUiState {
                    it.copy(isLoading = false, errorMessage = "オフライン動画の読み込みに失敗しました")
                }
            }
            return
        }
        onPrepared()
        val isResumeEnabled = viewModel.playerPreferencesDataSource?.isResumePlaybackEnabled?.first()
            ?: viewModel.uiState.value.isResumePlaybackEnabled
        if (!isStillCurrent()) return
        PlayerResumeHelper.restoreResumePosition(
            viewModel.libraryRepository,
            viewModel.playbackManager,
            offline.videoId,
            offline.durationMs,
            offline.title,
            offline.ownerName,
            "",
            initialPositionMs,
            isResumeEnabled,
            canSeek = isStillCurrent,
        )
        if (isStillCurrent()) {
            viewModel.updatePlayerUiState {
                it.copy(
                    isLoading = false,
                    userFeedbackMessage = if (offline.commentsAvailable) it.userFeedbackMessage
                    else "動画を再生しています。保存時にコメントを取得できませんでした",
                )
            }
        }
    }
}
