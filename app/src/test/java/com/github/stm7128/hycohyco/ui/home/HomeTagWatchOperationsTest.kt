package com.github.stm7128.hycohyco.ui.home

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.github.stm7128.hycohyco.data.local.WatchedTagPreferencesDataSource
import com.github.stm7128.hycohyco.domain.model.HomeMode
import com.github.stm7128.hycohyco.domain.model.HomeTabLayout
import com.github.stm7128.hycohyco.domain.model.SearchFilterCriteria
import com.github.stm7128.hycohyco.domain.model.SearchSort
import com.github.stm7128.hycohyco.domain.model.SearchTarget
import com.github.stm7128.hycohyco.domain.model.TagWatchSortOption
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.repository.VideoRepository
import java.io.IOException
import java.lang.reflect.Proxy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * [HomeTagWatchOperations] の状態整合・combine 購読一本化・重複排除・例外保護テスト。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeTagWatchOperationsTest {

    @Test
    fun `タグ切替とソート切替で旧一覧とhasMoreとoffsetを初期化し失敗時にエラーを表示する`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val vmScope = CoroutineScope(SupervisorJob() + dispatcher)
        try {
            val store = ControllablePreferencesDataStore()
            val prefs = WatchedTagPreferencesDataSource(store)
            prefs.replaceTags(listOf("音楽", "ゲーム"))
            val repo = FakeTagWatchVideoRepository()
            val themeRepo = FakeHomeThemeRepository()
            val vm = HomeViewModel(
                videoRepository = repo,
                themeRepository = themeRepo,
                requestScope = vmScope,
                watchedTagPreferences = prefs,
            )
            themeRepo.emitLayout(HomeTabLayout(defaultHomeMode = HomeMode.TAG_WATCH))
            repo.nextResult = Result.success(List(30) { testHomeSummary("sm$it") })
            advanceUntilIdle()

            assertEquals(30, vm.tagWatchUiState.value.videos.size)
            assertTrue(vm.tagWatchUiState.value.hasMore)
            assertEquals(30, vm.tagWatchOffset)

            // 取得失敗を返す状態で別タグへ切り替え -> 旧一覧・hasMore・offset が残り続けずエラー表示になる
            val deferred = CompletableDeferred<Result<List<VideoSummary>>>()
            repo.pending = deferred
            vm.selectWatchTag("ゲーム")

            val loadingState = vm.tagWatchUiState.value
            assertTrue(loadingState.videos.isEmpty())
            assertFalse(loadingState.hasMore)
            assertTrue(loadingState.isLoading)
            assertEquals(0, vm.tagWatchOffset)

            deferred.complete(Result.failure(IOException("通信失敗")))
            advanceUntilIdle()

            val errorState = vm.tagWatchUiState.value
            assertTrue(errorState.videos.isEmpty())
            assertFalse(errorState.hasMore)
            assertEquals("通信失敗", errorState.errorMessage)
        } finally {
            vmScope.cancel()
        }
    }

    @Test
    fun `初回取得で重複contentIdを排除し次ページを重複なく結合する`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val vmScope = CoroutineScope(SupervisorJob() + dispatcher)
        try {
            val store = ControllablePreferencesDataStore()
            val prefs = WatchedTagPreferencesDataSource(store)
            prefs.replaceTags(listOf("VOCALOID"))
            val repo = FakeTagWatchVideoRepository()
            repo.nextResult = Result.success(
                List(29) { idx -> testHomeSummary("sm$idx") } + testHomeSummary("sm0")
            )
            val themeRepo = FakeHomeThemeRepository()
            val vm = HomeViewModel(
                videoRepository = repo,
                themeRepository = themeRepo,
                requestScope = vmScope,
                watchedTagPreferences = prefs,
            )
            themeRepo.emitLayout(HomeTabLayout(defaultHomeMode = HomeMode.TAG_WATCH))
            advanceUntilIdle()

            assertEquals(29, vm.tagWatchUiState.value.videos.size)
            assertEquals(30, vm.tagWatchOffset)
            assertTrue(vm.tagWatchUiState.value.hasMore)

            repo.nextResult = Result.success(listOf(testHomeSummary("sm2"), testHomeSummary("sm100")))
            vm.loadNextTagWatchPage()
            advanceUntilIdle()

            assertEquals(30, vm.tagWatchUiState.value.videos.size)
            assertEquals(32, vm.tagWatchOffset)
            assertFalse(vm.tagWatchUiState.value.hasMore)
            assertEquals(listOf(0, 30), repo.requestedOffsets)
        } finally {
            vmScope.cancel()
        }
    }

    @Test
    fun `NEWEST以外のソート保存時でもcombine一本化により起動直後の二重取得が起きない`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val vmScope = CoroutineScope(SupervisorJob() + dispatcher)
        try {
            val store = ControllablePreferencesDataStore()
            val prefs = WatchedTagPreferencesDataSource(store)
            prefs.replaceTags(listOf("音楽"))
            prefs.setSortOption(TagWatchSortOption.MOST_VIEWED)
            val repo = FakeTagWatchVideoRepository()
            val themeRepo = FakeHomeThemeRepository()
            val vm = HomeViewModel(
                videoRepository = repo,
                themeRepository = themeRepo,
                requestScope = vmScope,
                watchedTagPreferences = prefs,
            )
            themeRepo.emitLayout(HomeTabLayout(defaultHomeMode = HomeMode.TAG_WATCH))
            advanceUntilIdle()

            assertEquals(1, repo.searchCalls)
            assertEquals(TagWatchSortOption.MOST_VIEWED, vm.tagWatchUiState.value.sortOption)
            assertEquals(SearchSort.VIEW_COUNT, repo.lastSort)
        } finally {
            vmScope.cancel()
        }
    }

    @Test
    fun `空リストからのaddWatchedTagでも重複取得せず1回だけ読み込む`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val vmScope = CoroutineScope(SupervisorJob() + dispatcher)
        try {
            val store = ControllablePreferencesDataStore()
            val prefs = WatchedTagPreferencesDataSource(store)
            val repo = FakeTagWatchVideoRepository()
            val themeRepo = FakeHomeThemeRepository()
            val vm = HomeViewModel(
                videoRepository = repo,
                themeRepository = themeRepo,
                requestScope = vmScope,
                watchedTagPreferences = prefs,
            )
            themeRepo.emitLayout(HomeTabLayout(defaultHomeMode = HomeMode.TAG_WATCH))
            advanceUntilIdle()
            assertEquals(0, repo.searchCalls)

            vm.addWatchedTag("解説動画")
            advanceUntilIdle()

            assertEquals("解説動画", vm.tagWatchUiState.value.selectedTag)
            assertEquals(1, repo.searchCalls)
        } finally {
            vmScope.cancel()
        }
    }

    @Test
    fun `DataStore書込例外時でもクラッシュせずフィードバックメッセージへ通知する`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val vmScope = CoroutineScope(SupervisorJob() + dispatcher)
        try {
            val store = ControllablePreferencesDataStore()
            val prefs = WatchedTagPreferencesDataSource(store)
            prefs.replaceTags(listOf("音楽"))
            val repo = FakeTagWatchVideoRepository()
            val themeRepo = FakeHomeThemeRepository()
            val vm = HomeViewModel(
                videoRepository = repo,
                themeRepository = themeRepo,
                requestScope = vmScope,
                watchedTagPreferences = prefs,
            )
            themeRepo.emitLayout(HomeTabLayout(defaultHomeMode = HomeMode.TAG_WATCH))
            advanceUntilIdle()

            store.failWrites = true
            vm.addWatchedTag("新規タグ")
            advanceUntilIdle()
            assertNotNull(vm.tagWatchUiState.value.feedbackMessage)

            vm.clearTagWatchFeedback()
            vm.selectTagWatchSort(TagWatchSortOption.MOST_LIKED)
            advanceUntilIdle()
            assertNotNull(vm.tagWatchUiState.value.feedbackMessage)

            vm.clearTagWatchFeedback()
            vm.removeWatchedTag("音楽")
            advanceUntilIdle()
            assertNotNull(vm.tagWatchUiState.value.feedbackMessage)

            vm.clearTagWatchFeedback()
            vm.moveWatchedTag(0, 0)
            advanceUntilIdle()
            assertNotNull(vm.tagWatchUiState.value.feedbackMessage)
        } finally {
            vmScope.cancel()
        }
    }

    private class FakeTagWatchVideoRepository : VideoRepository by unusedVideoProxy() {
        var searchCalls = 0
        var lastSort: SearchSort? = null
        val requestedOffsets = mutableListOf<Int>()
        var nextResult: Result<List<VideoSummary>> = Result.success(listOf(testHomeSummary("sm1")))
        var pending: CompletableDeferred<Result<List<VideoSummary>>>? = null

        override suspend fun searchVideos(
            query: String,
            target: SearchTarget,
            sort: SearchSort,
            offset: Int,
            limit: Int,
            filter: SearchFilterCriteria,
        ): Result<List<VideoSummary>> {
            searchCalls++
            lastSort = sort
            requestedOffsets.add(offset)
            val currentPending = pending
            pending = null
            return currentPending?.await() ?: nextResult
        }
    }

    private class ControllablePreferencesDataStore : DataStore<Preferences> {
        private val mutex = Mutex()
        private val flow = MutableStateFlow(emptyPreferences())
        var failWrites = false
        override val data: Flow<Preferences> = flow
        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
            mutex.withLock {
                if (failWrites) throw IOException("disk full")
                transform(flow.value).also { flow.value = it }
            }
    }

    private companion object {
        fun unusedVideoProxy(): VideoRepository {
            val type = VideoRepository::class.java
            return type.cast(Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, _ ->
                fail("想定外のメソッド呼び出し: ${method.name}")
            })!!
        }
    }
}
