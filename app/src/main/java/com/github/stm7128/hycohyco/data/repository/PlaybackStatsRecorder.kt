package com.github.stm7128.hycohyco.data.repository

import com.github.stm7128.hycohyco.domain.model.PlaybackStatsClockSample
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsTracker
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsVideoMeta
import com.github.stm7128.hycohyco.domain.repository.PlaybackStatsStore
import com.github.stm7128.hycohyco.util.safeLogW
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * 再生イベントを [PlaybackStatsTracker] へ渡し、未保存差分の定期・境界保存と削除を直列化する記録担当。
 * イベント更新はメインスレッドから短時間のロックで行い、DB 操作はメインスレッド外で実行する。
 */
class PlaybackStatsRecorder(
    private val store: PlaybackStatsStore,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val monotonicClockMs: () -> Long = { System.nanoTime() / 1_000_000L },
    private val wallClockMs: () -> Long = System::currentTimeMillis,
    zoneIdProvider: () -> ZoneId = { ZoneId.systemDefault() },
    private val saveIntervalMs: Long = DEFAULT_SAVE_INTERVAL_MS,
) {
    private val tracker = PlaybackStatsTracker(zoneIdProvider = zoneIdProvider)
    private val stateLock = Any()
    private val persistMutex = Mutex()
    private var tickerJob: Job? = null

    fun openVideo(videoId: String?, durationMs: Long, startPositionMs: Long = 0L) {
        val sample = nowSample()
        synchronized(stateLock) {
            stopTickerLocked()
            tracker.openVideo(videoId, durationMs, sample, startPositionMs)
        }
    }

    fun updateDuration(durationMs: Long) {
        synchronized(stateLock) {
            tracker.updateDuration(durationMs)
        }
    }

    fun onPlayingChanged(isPlaying: Boolean) {
        val sample = nowSample()
        synchronized(stateLock) {
            tracker.onPlayingChanged(isPlaying, sample)
            if (isPlaying) ensureTickerLocked() else stopTickerLocked()
        }
        if (!isPlaying) scheduleSave()
    }

    fun onSeek(targetPositionMs: Long) {
        val sample = nowSample()
        synchronized(stateLock) {
            tracker.onSeek(targetPositionMs, sample)
        }
    }

    fun onEnded() {
        val sample = nowSample()
        synchronized(stateLock) {
            tracker.onEnded(sample)
            stopTickerLocked()
        }
        scheduleSave()
    }

    fun onLoopCompleted() {
        val sample = nowSample()
        synchronized(stateLock) {
            tracker.onLoopCompleted(sample)
        }
        scheduleSave()
    }

    /** 現在の計測区間を閉じ、差分保存を依頼する。 */
    fun closeSession() {
        val sample = nowSample()
        synchronized(stateLock) {
            tracker.closeSession(sample)
            stopTickerLocked()
        }
        scheduleSave()
    }

    /** 保存済みでない差分を次の保存機会へ向けて非同期保存する。再生は止めない。 */
    fun scheduleSave() {
        scope.launch {
            flushPendingDeltas()
        }
    }

    /** 動画メタデータを非同期で非破壊保存する。再生を止めず、キャンセルは再送出、例外はログのみ。 */
    fun recordVideoMeta(meta: PlaybackStatsVideoMeta) {
        val videoId = meta.videoId.trim()
        if (videoId.isEmpty()) return
        val normalized = meta.copy(
            videoId = videoId,
            updatedAt = if (meta.updatedAt > 0L) meta.updatedAt else wallClockMs(),
        )
        scope.launch {
            persistVideoMeta(normalized)
        }
    }

    /** 動画メタデータを統計保存・削除と直列化して永続化する。 */
    suspend fun persistVideoMeta(meta: PlaybackStatsVideoMeta) {
        persistMutex.withLock {
            try {
                withContext(NonCancellable + ioDispatcher) {
                    store.upsertVideoMeta(meta)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                safeLogW(TAG, "視聴統計の動画メタデータ保存に失敗しました: videoId=${meta.videoId}", e)
            }
            currentCoroutineContext().ensureActive()
        }
    }

    /**
     * 未保存差分を保存する。成功分のみ破棄し、失敗分は復元して次回再試行する。
     * DB 書き込み中のキャンセルは書き込み完了後に再送出し、保存済み差分を二重計上しない。
     */
    suspend fun flushPendingDeltas() {
        persistMutex.withLock {
            val deltas = synchronized(stateLock) {
                tracker.drainPendingDeltas(nowSample())
            }
            if (deltas.isEmpty()) return
            try {
                withContext(NonCancellable + ioDispatcher) {
                    store.addDeltas(deltas)
                }
            } catch (ce: CancellationException) {
                synchronized(stateLock) { tracker.restorePendingDeltas(deltas) }
                throw ce
            } catch (e: Exception) {
                synchronized(stateLock) { tracker.restorePendingDeltas(deltas) }
                safeLogW(TAG, "視聴統計の保存に失敗したため次回再試行します", e)
            }
            currentCoroutineContext().ensureActive()
        }
    }

    /** 指定動画 ID の統計を削除し、削除前の保留差分を破棄して再生継続分を再計測する。 */
    suspend fun deleteStatsForVideoIds(videoIds: Collection<String>): Int =
        deleteStatsForVideoIds(videoIds) { ids -> store.deleteByVideoIds(ids) }

    /**
     * 履歴 DB 削除と統計 DB 削除を一体で実行するコールバックを保存処理に対して直列化する。
     * コールバックの null は対象世代の失効を示す。DB 削除成功後にのみ保留差分を破棄し、失敗・待機キャンセル時は統計側の状態を変更しない。
     */
    suspend fun deleteStatsForVideoIds(
        videoIds: Collection<String>,
        deleteDatabaseRows: suspend (List<String>) -> Int?,
    ): Int {
        val normalizedIds = videoIds.asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .toList()
        if (normalizedIds.isEmpty()) return 0
        return persistMutex.withLock {
            val deleted = withContext(NonCancellable + ioDispatcher) {
                deleteDatabaseRows(normalizedIds)
            } ?: return@withLock 0
            synchronized(stateLock) {
                tracker.onStatsDeleted(normalizedIds.toSet(), nowSample())
            }
            currentCoroutineContext().ensureActive()
            deleted
        }
    }

    /** 統計全件を削除し、全保留差分を破棄して再生継続分を再計測する。 */
    suspend fun clearAllStats(): Int = checkNotNull(clearAllStats { store.clearAll() })

    /** 全件削除を保存処理と直列化する。世代失効による中止は null、正常終了は削除件数を返す。 */
    suspend fun clearAllStats(deleteDatabaseRows: suspend () -> Int?): Int? =
        persistMutex.withLock {
            val deleted = withContext(NonCancellable + ioDispatcher) {
                deleteDatabaseRows()
            } ?: return@withLock null
            synchronized(stateLock) {
                tracker.onStatsDeleted(null, nowSample())
            }
            currentCoroutineContext().ensureActive()
            deleted
        }

    private fun ensureTickerLocked() {
        if (tickerJob?.isActive == true) return
        tickerJob = scope.launch {
            while (isActive) {
                delay(saveIntervalMs)
                flushPendingDeltas()
            }
        }
    }

    private fun stopTickerLocked() {
        tickerJob?.cancel()
        tickerJob = null
    }

    private fun nowSample(): PlaybackStatsClockSample =
        PlaybackStatsClockSample(
            monotonicMs = monotonicClockMs(),
            wallEpochMs = wallClockMs(),
        )

    companion object {
        const val DEFAULT_SAVE_INTERVAL_MS = 30_000L
        private const val TAG = "PlaybackStatsRecorder"
    }
}
