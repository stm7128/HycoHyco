package com.github.stm7128.hycohyco.data.repository

import com.github.stm7128.hycohyco.data.local.db.PlaybackStatsDao
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsDelta
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsTotal
import com.github.stm7128.hycohyco.domain.repository.PlaybackStatsStore
import java.time.LocalDate
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * SQLite DAO をメインスレッド外で直列実行する視聴統計ストア実装。
 */
class PlaybackStatsStoreImpl(
    private val dao: PlaybackStatsDao,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : PlaybackStatsStore {
    private val dbMutex = Mutex()

    override suspend fun addDeltas(deltas: List<PlaybackStatsDelta>) {
        if (deltas.isEmpty()) return
        dbMutex.withLock {
            withContext(ioDispatcher) { dao.addDeltas(deltas) }
        }
    }

    override suspend fun getTotalsByPeriod(startDate: LocalDate, endDate: LocalDate): List<PlaybackStatsTotal> =
        dbMutex.withLock {
            withContext(ioDispatcher) { dao.getTotalsByPeriod(startDate, endDate) }
        }

    override suspend fun deleteByVideoIds(videoIds: Collection<String>): Int =
        dbMutex.withLock {
            withContext(ioDispatcher) { dao.deleteByVideoIds(videoIds) }
        }

    override suspend fun clearAll(): Int =
        dbMutex.withLock {
            withContext(ioDispatcher) { dao.clearAll() }
        }
}
