package com.github.stm7128.hycohyco.ui.player

import com.github.stm7128.hycohyco.domain.model.VideoDetail
import com.github.stm7128.hycohyco.domain.model.WatchHistoryContentType
import com.github.stm7128.hycohyco.domain.repository.LibraryRepository
import com.github.stm7128.hycohyco.domain.repository.WatchHistoryLocalProgressStore
import com.github.stm7128.hycohyco.player.PlaybackEngine
import com.github.stm7128.hycohyco.player.model.PlaybackState
import com.github.stm7128.hycohyco.player.model.currentPositionMs
import com.github.stm7128.hycohyco.player.model.durationMs

/** 進捗保存用に同期採取した現在位置・動画長のスナップショット。 */
data class ProgressSnapshot(
    val detail: VideoDetail,
    val positionMs: Long,
    val durationMs: Long,
)

/**
 * 視聴履歴・レジューム再生の保存と復元を担うヘルパークラス
 */
object PlayerResumeHelper {

    /**
     * ライブ再生位置・`Ended` 状態・動画長を統合した進捗スナップショットを同期採取する。
     */
    fun captureProgressSnapshot(
        detail: VideoDetail,
        playbackState: PlaybackState,
        livePositionMs: Long,
        liveDurationMs: Long,
    ): ProgressSnapshot {
        val resolvedDurationMs = liveDurationMs.takeIf { it > 0L }
            ?: playbackState.durationMs.takeIf { it > 0L }
            ?: (detail.durationSeconds * 1000L).coerceAtLeast(0L)
        val resolvedPositionMs = when {
            playbackState is PlaybackState.Ended -> resolvedDurationMs
            livePositionMs > 0L -> livePositionMs
            else -> playbackState.currentPositionMs.coerceAtLeast(0L)
        }
        return ProgressSnapshot(
            detail = detail,
            positionMs = resolvedPositionMs,
            durationMs = resolvedDurationMs,
        )
    }

    /** 採取済みスナップショットを視聴履歴へ永続化する。 */
    suspend fun saveProgressSnapshot(
        libraryRepository: LibraryRepository,
        snapshot: ProgressSnapshot,
    ) {
        val detail = snapshot.detail
        // 再生位置が 0L 以下（未再生・バッファリング直後）の場合は、既存のレジューム位置を上書き消去しないよう保護
        val targetPos = if (snapshot.positionMs <= 0L) {
            if (libraryRepository is WatchHistoryLocalProgressStore) {
                libraryRepository.getLocalLastPosition(detail.id)
            } else {
                libraryRepository.getLastPosition(detail.id)
            }
        } else {
            snapshot.positionMs
        }
        val contentType = if (detail.isShort) WatchHistoryContentType.SHORT else WatchHistoryContentType.LONG
        if (libraryRepository is WatchHistoryLocalProgressStore) {
            libraryRepository.saveWatchProgressWithType(
                videoId = detail.id,
                title = detail.title,
                thumbnailUrl = detail.thumbnailUrl,
                durationMs = snapshot.durationMs,
                positionMs = targetPos,
                ownerName = detail.ownerName,
                contentType = contentType,
            )
        } else {
            libraryRepository.saveWatchProgress(
                videoId = detail.id,
                title = detail.title,
                thumbnailUrl = detail.thumbnailUrl,
                durationMs = snapshot.durationMs,
                positionMs = targetPos,
                ownerName = detail.ownerName,
            )
        }
    }

    /**
     * 現在の再生位置を視聴履歴に保存する
     */
    suspend fun saveCurrentProgress(
        libraryRepository: LibraryRepository,
        videoDetail: VideoDetail?,
        playbackState: PlaybackState
    ) {
        val detail = videoDetail ?: return
        val snapshot = captureProgressSnapshot(
            detail = detail,
            playbackState = playbackState,
            livePositionMs = playbackState.currentPositionMs,
            liveDurationMs = playbackState.durationMs,
        )
        saveProgressSnapshot(libraryRepository, snapshot)
    }

    /**
     * 前回の再生位置を復元しシークする
     *
     * @param isResumeEnabled 自動レジューム再生が有効かどうか（明示的な [initialPositionMs] 指定時は設定に関わらず優先シークする）
     */
    suspend fun restoreResumePosition(
        libraryRepository: LibraryRepository,
        playbackManager: PlaybackEngine,
        videoId: String,
        durationMs: Long,
        title: String,
        ownerName: String,
        thumbnailUrl: String,
        initialPositionMs: Long? = null,
        isResumeEnabled: Boolean = true,
        canSeek: () -> Boolean = { true },
    ) {
        val targetPos = when {
            initialPositionMs != null && initialPositionMs > 0L -> initialPositionMs
            isResumeEnabled -> {
                val lastPos = libraryRepository.getLastPosition(videoId)
                if (lastPos > 5000L && durationMs > 0 && lastPos < durationMs - 5000L) lastPos else 0L
            }
            else -> 0L
        }

        if (!canSeek()) return
        if (targetPos > 0L) {
            playbackManager.seekTo(targetPos)
        }
    }
}
