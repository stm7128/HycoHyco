package com.github.stm7128.hycohyco.ui.player

import com.github.stm7128.hycohyco.domain.model.CommentNgConfig
import com.github.stm7128.hycohyco.domain.model.DownloadEnqueueResult
import com.github.stm7128.hycohyco.domain.model.DownloadType
import com.github.stm7128.hycohyco.domain.model.PlayerGestureMode
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.player.danmaku.DanmakuAreaMode
import com.github.stm7128.hycohyco.player.danmaku.DanmakuDisplaySettings
import com.github.stm7128.hycohyco.player.danmaku.DanmakuRecomputeTarget
import com.github.stm7128.hycohyco.player.danmaku.DanmakuRenderPipeline
import com.github.stm7128.hycohyco.player.danmaku.DanmakuScaleMetrics
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * PlayerViewModel のジェスチャー設定・弾幕・NG 設定・オフライン予約関連の操作拡張
 */

/**
 * 任意の [VideoSummary] をオフライン保存（動画＋弾幕）として予約する。
 */
suspend fun PlayerViewModel.enqueueOfflineDownload(video: VideoSummary): DownloadEnqueueResult {
    if (video.isShort) return DownloadEnqueueResult.Failed("ショート動画はここから保存できません")
    val manager = offlineDownloadManager ?: return DownloadEnqueueResult.Failed("ダウンロード機能が利用できません")
    return manager.enqueueDownload(
        videoId = video.contentId,
        title = video.title,
        durationMs = video.lengthSeconds.coerceAtLeast(0) * 1000L,
        ownerName = video.ownerName,
        thumbnailUrl = video.thumbnailUrl,
        downloadType = DownloadType.VIDEO_AND_DANMAKU,
    )
}

private fun PlayerViewModel.persistDanmakuSettings(
    settings: DanmakuDisplaySettings,
    debounceMs: Long = 0L
) {
    val previous = uiState.value.danmakuSettings
    updatePlayerUiState { it.copy(danmakuSettings = settings) }
    if (DanmakuScaleMetrics.layoutKeyChanged(previous, settings)) {
        launchDanmakuRecompute(
            targetNgConfig = uiState.value.ngConfig,
            targetSettings = settings,
        )
    }
    danmakuSaveJob?.cancel()
    danmakuSaveJob = scope.launch {
        if (debounceMs > 0L) delay(debounceMs)
        playerPreferencesDataSource?.setDanmakuSettings(settings)
    }
}

internal fun PlayerViewModel.launchDanmakuRecompute(
    targetNgConfig: CommentNgConfig = uiState.value.ngConfig,
    targetSettings: DanmakuDisplaySettings = uiState.value.danmakuSettings,
) {
    val expectedVideoId = activeVideoId
    val rawComments = uiState.value.comments
    val expectedTarget = DanmakuRecomputeTarget(
        videoId = expectedVideoId,
        ngConfig = targetNgConfig,
        settings = targetSettings,
    )
    val contentLengthMs = uiState.value.videoDetail?.durationSeconds?.takeIf { it > 0L }?.times(1000L)
    val expectedGeneration = ++danmakuLayoutGeneration
    danmakuRecomputeJob?.cancel()
    danmakuRecomputeJob = scope.launch {
        val isPortrait = DanmakuRenderPipeline.isPortraitVideo(expectedVideoId)
        val renderItems = withContext(danmakuDispatcher) {
            DanmakuRenderPipeline.filterAndBuild(
                rawComments = rawComments,
                ngConfig = targetNgConfig,
                settings = targetSettings,
                isPortraitMode = isPortrait,
                contentLengthMs = contentLengthMs,
            )
        }
        updatePlayerUiState { current ->
            if (!DanmakuRenderPipeline.matchesRecomputeTarget(
                    expectedGeneration = expectedGeneration,
                    currentGeneration = danmakuLayoutGeneration,
                    expectedTarget = expectedTarget,
                    currentVideoId = activeVideoId,
                    currentNgConfig = current.ngConfig,
                    currentSettings = current.danmakuSettings,
                )
            ) {
                return@updatePlayerUiState current
            }
            current.copy(danmakuRenderItems = renderItems)
        }
    }
}

fun PlayerViewModel.toggleDanmaku() {
    val current = uiState.value.danmakuSettings
    persistDanmakuSettings(current.copy(isEnabled = !current.isEnabled))
}

fun PlayerViewModel.setDanmakuAlpha(alpha: Float) {
    val current = uiState.value.danmakuSettings
    persistDanmakuSettings(current.copy(alpha = alpha.coerceIn(0.1f, 1.0f)), debounceMs = 150L)
}

fun PlayerViewModel.setDanmakuScale(scale: Float) {
    val current = uiState.value.danmakuSettings
    persistDanmakuSettings(current.copy(scale = scale.coerceIn(0.5f, 2.0f)))
}

fun PlayerViewModel.setDanmakuSpeedScale(speedScale: Float) {
    val current = uiState.value.danmakuSettings
    persistDanmakuSettings(current.copy(speedScale = speedScale.coerceIn(0.5f, 2.0f)))
}

fun PlayerViewModel.setDanmakuAreaMode(areaMode: DanmakuAreaMode) {
    val current = uiState.value.danmakuSettings
    persistDanmakuSettings(current.copy(areaMode = areaMode))
}

fun PlayerViewModel.updateDanmakuSettings(newSettings: DanmakuDisplaySettings) {
    val prev = uiState.value.danmakuSettings
    // スライダー（不透明度）のみの連続変更時はドラッグ中の DataStore I/O 競合を防ぐためデバウンス保存する
    val isAlphaOnlyChange = prev.copy(alpha = newSettings.alpha) == newSettings &&
        prev.alpha != newSettings.alpha
    persistDanmakuSettings(newSettings, debounceMs = if (isAlphaOnlyChange) 150L else 0L)
}

fun PlayerViewModel.updateNgConfig(newConfig: CommentNgConfig) {
    scope.launch { ngPreferencesDataSource.saveNgConfig(newConfig) }
}

fun PlayerViewModel.addNgUserId(userId: String) {
    scope.launch { ngPreferencesDataSource.addNgUserId(userId) }
}

fun PlayerViewModel.addNgWord(word: String) {
    scope.launch { ngPreferencesDataSource.addNgWord(word) }
}

fun PlayerViewModel.setGestureMode(mode: PlayerGestureMode) {
    scope.launch { playerPreferencesDataSource?.setGestureMode(mode) }
}

fun PlayerViewModel.setDoubleTapSeekSeconds(seconds: Int) {
    scope.launch { playerPreferencesDataSource?.setDoubleTapSeekSeconds(seconds) }
}

fun PlayerViewModel.setUseNicovideoGay(enabled: Boolean) {
    scope.launch { playerPreferencesDataSource?.setUseNicovideoGay(enabled) }
}

fun PlayerViewModel.setSleepTimerMode(mode: com.github.stm7128.hycohyco.player.SleepTimerMode) {
    sleepTimerManager?.setTimer(mode)
}

fun PlayerViewModel.setSleepTimerCustomMinutes(minutes: Int) {
    val safeMinutes = minutes.coerceIn(
        com.github.stm7128.hycohyco.player.SleepTimerManager.MIN_CUSTOM_MINUTES,
        com.github.stm7128.hycohyco.player.SleepTimerManager.MAX_CUSTOM_MINUTES,
    )
    updatePlayerUiState { it.copy(sleepTimerCustomMinutes = safeMinutes) }
    sleepTimerManager?.setCustomMinutes(safeMinutes)
    scope.launch { playerPreferencesDataSource?.setSleepTimerCustomMinutes(safeMinutes) }
}

fun PlayerViewModel.extendSleepTimer(
    deltaMinutes: Int = com.github.stm7128.hycohyco.player.SleepTimerManager.DEFAULT_EXTEND_MINUTES,
) {
    sleepTimerManager?.extendMinutes(deltaMinutes)
}

fun PlayerViewModel.setCoexistAudio(enabled: Boolean) {
    scope.launch { playerPreferencesDataSource?.setCoexistAudio(enabled) }
}

fun PlayerViewModel.setAutoEnterPip(enabled: Boolean) {
    scope.launch { playerPreferencesDataSource?.setAutoEnterPip(enabled) }
}

fun PlayerViewModel.setResumePlaybackEnabled(enabled: Boolean) {
    scope.launch { playerPreferencesDataSource?.setResumePlaybackEnabled(enabled) }
}
