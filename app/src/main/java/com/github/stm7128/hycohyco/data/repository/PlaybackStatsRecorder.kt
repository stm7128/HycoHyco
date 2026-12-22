package com.github.stm7128.hycohyco.data.repository

import com.github.stm7128.hycohyco.domain.model.PlaybackStatsClockSample
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsTracker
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
        }
        if (isPlaying) {
            ensureTicker()
        } else {
            scheduleSave()
        }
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
        }
        scheduleSave()
    }

    /** 保存済みでない差分を次の保存機会へ向けて非同期保存する。再生は止めない。 */
    fun scheduleSave() {
        scope.launch {
            flushPendingDeltas()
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
    suspend fun deleteStatsForVideoIds(videoIds: Collection<String>): Int {
        val normalizedIds = videoIds.asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .toList()
        if (normalizedIds.isEmpty()) return 0
        return persistMutex.withLock {
            synchronized(stateLock) {
                tracker.onStatsDeleted(normalizedIds.toSet(), nowSample())
            }
            val deleted = withContext(NonCancellable + ioDispatcher) {
                store.deleteByVideoIds(normalizedIds)
            }
            currentCoroutineContext().ensureActive()
            deleted
        }
    }

    /** 統計全件を削除し、全保留差分を破棄して再生継続分を再計測する。 */
    suspend fun clearAllStats(): Int = persistMutex.withLock {
        synchronized(stateLock) {
            tracker.onStatsDeleted(null, nowSample())
        }
        val deleted = withContext(NonCancellable + ioDispatcher) {
            store.clearAll()
        }
        currentCoroutineContext().ensureActive()
        deleted
    }

    private fun ensureTicker() {
        synchronized(stateLock) {
            if (tickerJob?.isActive == true) return
            tickerJob = scope.launch {
                while (isActive) {
                    delay(saveIntervalMs)
                    flushPendingDeltas()
                }
            }
        }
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
