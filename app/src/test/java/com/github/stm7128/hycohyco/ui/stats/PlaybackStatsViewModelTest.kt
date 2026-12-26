package com.github.stm7128.hycohyco.ui.stats

import com.github.stm7128.hycohyco.domain.model.PlaybackStatsDailyHourSummary
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsDateRange
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsDelta
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsPeriodKind
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsRankingSort
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsTotal
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsVideoMeta
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.model.WatchHistoryItem
import com.github.stm7128.hycohyco.domain.repository.LibraryRepository
import com.github.stm7128.hycohyco.domain.repository.PlaybackStatsStore
import com.github.stm7128.hycohyco.domain.repository.VideoRepository
import java.io.IOException
import java.lang.reflect.Proxy
import java.time.LocalDate
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * [PlaybackStatsViewModel] の読込・期間切替キャンセル競合・補完・オフライン耐性の決定論的単体テスト。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PlaybackStatsViewModelTest {

    private val today = LocalDate.of(2026, 12, 26)

    @Test
    fun `入口サマリー読込と初期ダッシュボード表示と履歴フォールバックが動作する`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val store = FakeStatsStore().apply {
            dateRange = PlaybackStatsDateRange(LocalDate.of(2026, 11, 1), today)
            totalsHandler = { s, _ ->
                if (s.monthValue == 12) listOf(PlaybackStatsTotal("sm1", 120_000L, 2)) else emptyList()
            }
            summariesHandler = { _, _ ->
                listOf(PlaybackStatsDailyHourSummary(today, 20, 120_000L, 2, 1))
            }
            metas["sm1"] = PlaybackStatsVideoMeta("sm1", title = "", genre = "ゲーム", tags = listOf("実況"))
        }
        val library = FakeStatsLibraryRepository(
            listOf(
                WatchHistoryItem(
                    videoId = "sm1",
                    title = "履歴タイトル",
                    thumbnailUrl = "https://example.com/1.jpg",
                    durationMs = 300_000L,
                    lastPositionMs = 10_000L,
                    lastWatchedAt = 1L,
                    ownerName = "履歴投稿者",
                    ownerId = "42",
                )
            )
        )
        val videoRepo = FakeStatsVideoRepository()
        val vm = PlaybackStatsViewModel(store, library, videoRepo, { today }, dispatcher, TestScope(dispatcher))

        vm.loadEntrySummary()
        vm.openDashboard()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals(120_000L, state.entrySummary.monthWatchDurationMs)
        assertEquals(14, state.entrySummary.recent14DaysDurationMs.size)
        assertTrue(state.hasAnyRecord)
        assertFalse(state.isLoading)
        assertEquals(0, videoRepo.requestedBatches.size) // genre/tags 完備なので API 補完なし
        val item = state.dashboardData!!.videoRanking.single()
        assertEquals("履歴タイトル", item.title)
        assertEquals(42L, item.ownerId)
        assertEquals("履歴投稿者", item.ownerName)
    }

    @Test
    fun `欠損動画の上位300本のみAPI補完しDB保存して再集計する`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val manyTotals = (1..305).map { idx -> PlaybackStatsTotal("sm$idx", (400 - idx) * 1_000L, 1) }
        val store = FakeStatsStore().apply {
            dateRange = PlaybackStatsDateRange(today.minusDays(10), today)
            totalsHandler = { _, _ -> manyTotals }
            summariesHandler = { _, _ -> listOf(PlaybackStatsDailyHourSummary(today, 21, 100_000L, 1, 1)) }
        }
        val videoRepo = FakeStatsVideoRepository().apply {
            handler = { ids ->
                Result.success(
                    listOf(
                        VideoSummary(
                            contentId = ids.first(),
                            title = "API補完動画",
                            viewCounter = 100,
                            commentCounter = 0,
                            likeCounter = 0,
                            mylistCounter = 0,
                            lengthSeconds = 180,
                            thumbnailUrl = "https://example.com/t.jpg",
                            startTime = "",
                            ownerName = "API投稿者",
                            ownerId = "99",
                            genre = "音楽・サウンド",
                            tags = listOf("ボカロ"),
                        )
                    )
                )
            }
        }
        val vm = PlaybackStatsViewModel(store, FakeStatsLibraryRepository(), videoRepo, { today }, dispatcher, TestScope(dispatcher))

        vm.openDashboard()
        advanceUntilIdle()

        assertEquals(1, videoRepo.requestedBatches.size)
        assertEquals(300, videoRepo.requestedBatches.first().size)
        assertEquals("sm1", videoRepo.requestedBatches.first().first())
        assertEquals(1, store.upsertedMetas.size)
        assertEquals("音楽・サウンド", store.upsertedMetas.first().genre)
        assertEquals("ボカロ", vm.uiState.value.dashboardData!!.topTags.first().label)
        assertFalse(vm.uiState.value.isEnrichingMetadata)
        assertFalse(vm.uiState.value.metadataEnrichmentFailed)
    }

    @Test
    fun `API補完失敗時はDB表示を維持し再試行で回復する`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val store = FakeStatsStore().apply {
            dateRange = PlaybackStatsDateRange(today.minusDays(5), today)
            totalsHandler = { _, _ -> listOf(PlaybackStatsTotal("sm1", 60_000L, 3), PlaybackStatsTotal("sm2", 120_000L, 1)) }
            summariesHandler = { _, _ -> listOf(PlaybackStatsDailyHourSummary(today, 22, 180_000L, 4, 2)) }
        }
        var shouldFail = true
        val videoRepo = FakeStatsVideoRepository().apply {
            handler = { ids ->
                if (shouldFail) {
                    Result.failure(IOException("offline"))
                } else {
                    Result.success(ids.map {
                        VideoSummary(
                            contentId = it, title = "回復_$it", viewCounter = 1, commentCounter = 0,
                            likeCounter = 0, mylistCounter = 0, lengthSeconds = 60, thumbnailUrl = "",
                            startTime = "", genre = "ゲーム", tags = listOf("回復タグ"),
                        )
                    })
                }
            }
        }
        val vm = PlaybackStatsViewModel(store, FakeStatsLibraryRepository(), videoRepo, { today }, dispatcher, TestScope(dispatcher))

        vm.openDashboard()
        advanceUntilIdle()

        assertNotNull(vm.uiState.value.dashboardData)
        assertEquals(180_000L, vm.uiState.value.dashboardData!!.summary.totalWatchDurationMs)
        assertTrue(vm.uiState.value.metadataEnrichmentFailed)
        assertFalse(vm.uiState.value.isEnrichingMetadata)

        // ランキング並び順切替（DB 再読込なし）
        vm.selectRankingSort(PlaybackStatsRankingSort.PLAY_COUNT)
        advanceUntilIdle()
        assertEquals("sm1", vm.uiState.value.dashboardData!!.videoRanking.first().videoId)

        // 再試行で回復
        shouldFail = false
        vm.retryMetadataEnrichment()
        advanceUntilIdle()
        assertFalse(vm.uiState.value.metadataEnrichmentFailed)
        assertEquals("回復タグ", vm.uiState.value.dashboardData!!.topTags.first().label)
    }

    @Test
    fun `期間切替のキャンセル競合で旧期間の結果が最新期間を上書きしない`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val slowWeek = CompletableDeferred<List<PlaybackStatsTotal>>()
        val store = FakeStatsStore().apply {
            dateRange = PlaybackStatsDateRange(LocalDate.of(2026, 1, 1), today)
            totalsHandler = { start, end ->
                when {
                    start.plusDays(6) == end -> slowWeek.await()
                    else -> listOf(PlaybackStatsTotal("smYear", 500_000L, 10))
                }
            }
            summariesHandler = { _, _ -> emptyList() }
        }
        val vm = PlaybackStatsViewModel(store, FakeStatsLibraryRepository(), FakeStatsVideoRepository(), { today }, dispatcher, TestScope(dispatcher))

        vm.selectPeriodKind(PlaybackStatsPeriodKind.WEEK)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.isLoading)

        vm.selectPeriodKind(PlaybackStatsPeriodKind.YEAR)
        advanceUntilIdle()
        assertEquals(PlaybackStatsPeriodKind.YEAR, vm.uiState.value.dashboardData!!.period.kind)
        assertEquals(500_000L, vm.uiState.value.dashboardData!!.summary.totalWatchDurationMs)

        // 遅れて完了した旧期間の結果は無視される
        slowWeek.complete(listOf(PlaybackStatsTotal("smOldWeek", 1_000L, 1)))
        advanceUntilIdle()
        assertEquals(PlaybackStatsPeriodKind.YEAR, vm.uiState.value.dashboardData!!.period.kind)
        assertEquals(500_000L, vm.uiState.value.dashboardData!!.summary.totalWatchDurationMs)
    }
}

private class FakeStatsStore : PlaybackStatsStore {
    var dateRange: PlaybackStatsDateRange? = null
    var totalsHandler: suspend (LocalDate, LocalDate) -> List<PlaybackStatsTotal> = { _, _ -> emptyList() }
    var summariesHandler: suspend (LocalDate, LocalDate) -> List<PlaybackStatsDailyHourSummary> = { _, _ -> emptyList() }
    val metas = LinkedHashMap<String, PlaybackStatsVideoMeta>()
    val upsertedMetas = mutableListOf<PlaybackStatsVideoMeta>()

    override suspend fun addDeltas(deltas: List<PlaybackStatsDelta>) = Unit
    override suspend fun getTotalsByPeriod(startDate: LocalDate, endDate: LocalDate) = totalsHandler(startDate, endDate)
    override suspend fun getDailyHourSummariesByPeriod(startDate: LocalDate, endDate: LocalDate) = summariesHandler(startDate, endDate)
    override suspend fun getDateRange(): PlaybackStatsDateRange? = dateRange
    override suspend fun getFirstWatchedDates(videoIds: Collection<String>) = videoIds.associateWith { LocalDate.of(2026, 12, 20) }
    override suspend fun upsertVideoMetas(metas: List<PlaybackStatsVideoMeta>) {
        upsertedMetas.addAll(metas)
        metas.forEach { this.metas[it.videoId] = it }
    }
    override suspend fun getVideoMetas(videoIds: Collection<String>) = metas.filterKeys { it in videoIds }
    override suspend fun deleteByVideoIds(videoIds: Collection<String>) = 0
    override suspend fun clearAll() = 0
}

private class FakeStatsLibraryRepository(
    private val history: List<WatchHistoryItem> = emptyList(),
) : LibraryRepository by unusedStatsProxy() {
    override fun getWatchHistory(): Flow<List<WatchHistoryItem>> = flowOf(history)
}

private class FakeStatsVideoRepository : VideoRepository by unusedStatsProxy() {
    val requestedBatches = mutableListOf<List<String>>()
    var handler: suspend (List<String>) -> Result<List<VideoSummary>> = { Result.success(emptyList()) }
    override suspend fun getVideoSummaries(videoIds: List<String>): Result<List<VideoSummary>> {
        requestedBatches.add(videoIds)
        return handler(videoIds)
    }
}

private inline fun <reified T> unusedStatsProxy(): T {
    val type = T::class.java
    return type.cast(Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, _ ->
        fail("想定外のメソッド呼び出し: ${method.name}")
    })!!
}
