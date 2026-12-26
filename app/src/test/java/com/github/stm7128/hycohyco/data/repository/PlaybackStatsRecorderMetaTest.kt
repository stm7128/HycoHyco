package com.github.stm7128.hycohyco.data.repository

import com.github.stm7128.hycohyco.domain.model.PlaybackStatsDelta
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsTotal
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsVideoMeta
import com.github.stm7128.hycohyco.domain.repository.PlaybackStatsStore
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlaybackStatsRecorderMetaTest {

    private class MetaStore : PlaybackStatsStore {
        val savedMetas = mutableListOf<PlaybackStatsVideoMeta>()
        var failNext = false
        var cancelNext = false

        override suspend fun addDeltas(deltas: List<PlaybackStatsDelta>) = Unit
        override suspend fun getTotalsByPeriod(startDate: LocalDate, endDate: LocalDate): List<PlaybackStatsTotal> = emptyList()
        override suspend fun deleteByVideoIds(videoIds: Collection<String>): Int = 0
        override suspend fun clearAll(): Int = 0

        override suspend fun upsertVideoMeta(meta: PlaybackStatsVideoMeta) {
            if (cancelNext) {
                cancelNext = false
                throw CancellationException("メタ保存取消")
            }
            if (failNext) {
                failNext = false
                throw IllegalStateException("メタ保存失敗")
            }
            savedMetas += meta
        }
    }

    @Test
    fun `recordVideoMetaは空白IDを無視しupdatedAt補完と例外吸収とキャンセル再送出を行う`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val scope = CoroutineScope(backgroundScope.coroutineContext + dispatcher)
        val store = MetaStore()
        val recorder = PlaybackStatsRecorder(
            store = store,
            scope = scope,
            ioDispatcher = dispatcher,
            wallClockMs = { 1_700_000_000_000L },
        )

        recorder.recordVideoMeta(PlaybackStatsVideoMeta(videoId = "   ", title = "無視"))
        assertTrue(store.savedMetas.isEmpty())

        recorder.recordVideoMeta(PlaybackStatsVideoMeta(videoId = " sm9 ", title = "動画"))
        assertEquals(
            listOf(PlaybackStatsVideoMeta(videoId = "sm9", title = "動画", updatedAt = 1_700_000_000_000L)),
            store.savedMetas,
        )

        store.failNext = true
        recorder.recordVideoMeta(PlaybackStatsVideoMeta(videoId = "sm10", title = "失敗許容"))
        assertEquals(1, store.savedMetas.size)

        store.cancelNext = true
        try {
            recorder.persistVideoMeta(PlaybackStatsVideoMeta(videoId = "sm11", title = "取消", updatedAt = 10L))
            fail("キャンセルが再送出される必要があります")
        } catch (_: CancellationException) {
            // 再送出を確認
        }
    }
}
