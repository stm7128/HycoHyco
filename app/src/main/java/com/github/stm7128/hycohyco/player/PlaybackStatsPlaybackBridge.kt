package com.github.stm7128.hycohyco.player

import com.github.stm7128.hycohyco.data.repository.PlaybackStatsRecorder

/**
 * [NicoPlaybackManager] の再生イベントを視聴統計記録担当へ橋渡しする。
 * 確定した再生元の動画 ID と、同一動画の再試行・再準備でセッションを作り直さない判定を保持する。
 */
internal class PlaybackStatsPlaybackBridge(
    private val recorder: PlaybackStatsRecorder?,
) {
    private var activeVideoId: String? = null

    fun beginTransition(targetVideoId: String, isRetry: Boolean) {
        val normalizedTarget = targetVideoId.trim().takeIf { it.isNotEmpty() }
        if (recorder == null) return
        if (!isRetry || activeVideoId == null || activeVideoId != normalizedTarget) {
            recorder.closeSession()
            activeVideoId = null
        }
    }

    fun prepareVideo(videoId: String?, durationMs: Long, startPositionMs: Long) {
        val recorder = recorder ?: return
        val normalizedId = videoId?.trim()?.takeIf { it.isNotEmpty() }
        if (normalizedId != null && normalizedId == activeVideoId) {
            if (durationMs > 0L) recorder.updateDuration(durationMs)
            return
        }
        recorder.openVideo(normalizedId, durationMs, startPositionMs)
        activeVideoId = normalizedId
    }

    fun updateDuration(durationMs: Long) {
        if (durationMs > 0L) recorder?.updateDuration(durationMs)
    }

    fun onPlayingChanged(isPlaying: Boolean) {
        recorder?.onPlayingChanged(isPlaying)
    }

    fun onSeek(positionMs: Long) {
        recorder?.onSeek(positionMs)
    }

    fun onPauseRequested() {
        recorder?.scheduleSave()
    }

    fun onEnded() {
        recorder?.onEnded()
        activeVideoId = null
    }

    fun onLoopCompleted() {
        recorder?.onLoopCompleted()
    }

    fun onError() {
        recorder?.onPlayingChanged(false)
    }

    fun closeSession() {
        recorder?.closeSession()
        activeVideoId = null
    }
}
