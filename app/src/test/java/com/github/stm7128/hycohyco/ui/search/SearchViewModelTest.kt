package com.github.stm7128.hycohyco.ui.search

import com.github.stm7128.hycohyco.domain.model.MinViewCountFilter
import com.github.stm7128.hycohyco.domain.model.OwnerProfile
import com.github.stm7128.hycohyco.domain.model.SearchFilterCriteria
import com.github.stm7128.hycohyco.domain.model.SearchHistoryItem
import com.github.stm7128.hycohyco.domain.model.SearchSort
import com.github.stm7128.hycohyco.domain.model.SearchTarget
import com.github.stm7128.hycohyco.domain.model.UserSearchPage
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.repository.CloudLibraryMutationEvent
import com.github.stm7128.hycohyco.domain.repository.CloudLibraryRepository
import com.github.stm7128.hycohyco.domain.repository.LibraryRepository
import com.github.stm7128.hycohyco.domain.repository.VideoRepository
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import java.io.IOException
import java.lang.reflect.Proxy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class SearchViewModelTest {
    @Test
    fun `動画の追加取得と更新は編集中の語を使わない`() = runBlocking {
        val video = VideoSearchStub()
        val model = viewModel(video)
        val filter = SearchFilterCriteria(minViewCount = MinViewCountFilter.AT_LEAST_1K)
        model.onQueryChange("検索済み")
        model.applyFilterCriteria(filter)
        yield()

        model.onQueryChange("編集中")
        model.loadNextPage()
        yield()
        assertEquals(60, (model.uiState.value as SearchUiState.Success).videos.size)
        model.refresh()
        yield()

        val first = VideoRequest("検索済み", SearchTarget.KEYWORD, SearchSort.VIEW_COUNT, 0, filter)
        assertEquals(listOf(first, first.copy(offset = 30), first), video.requests)
        assertEquals("編集中", model.query.value)
    }

    @Test
    fun `対象外では条件を保持しタグ検索へ戻ると適用する`() = runBlocking {
        val video = VideoSearchStub()
        val model = viewModel(video)
        val filter = SearchFilterCriteria(minViewCount = MinViewCountFilter.AT_LEAST_10K)
        model.applyFilterCriteria(filter)
        yield()
        assertEquals(SearchUiState.Idle, model.uiState.value)
        model.onTargetChange(SearchTarget.USER)
        model.onQueryChange("タグ")
        model.onTargetChange(SearchTarget.SHORTS)
        yield()
        model.applyFilterCriteria(filter)
        yield()
        assertEquals(1, video.shortRequests.size)
        assertEquals(filter, model.filterCriteria.value)

        model.onTargetChange(SearchTarget.TAG_EXACT)
        yield()
        assertEquals(filter, video.requests.single().filter)
        model.applyFilterCriteria(SearchFilterCriteria())
        yield()
        assertFalse(video.requests.last().filter.isActive)
    }

    @Test
    fun `ショートの追加取得と更新は確定した並び順とタグ条件を使う`() = runBlocking {
        val video = VideoSearchStub()
        val model = viewModel(video)
        val sort = SearchSort.entries.first { it != SearchSort.VIEW_COUNT }
        model.onSortChange(sort)
        model.searchTag("タグ名", isShorts = true)
        yield()

        model.onQueryChange("手入力")
        model.loadNextPage()
        yield()
        model.refresh()
        yield()

        val first = ShortRequest("タグ名", sort, 1, true)
        assertEquals(listOf(first, first.copy(page = 2), first), video.shortRequests)
    }

    @Test
    fun `更新失敗は表示済みの動画と次のオフセットを保持する`() = runBlocking {
        val video = VideoSearchStub()
        val model = viewModel(video)
        model.onQueryChange("検索済み")
        model.search()
        yield()
        model.loadNextPage()
        yield()
        val results = model.uiState.value as SearchUiState.Success

        video.shouldFail = true
        model.onQueryChange("")
        model.refresh()
        yield()
        val failed = model.uiState.value as SearchUiState.Success
        assertSame(results.videos, failed.videos)
        assertEquals(SearchListError.REFRESH, failed.listError)
        assertFalse(model.isRefreshing.value)
        assertFalse(failed.isLoadingMore)

        video.shouldFail = false
        model.loadNextPage()
        yield()
        assertEquals(60, video.requests.last().offset)
        model.refresh()
        yield()
        assertEquals(listOf(0, 30, 0, 60, 0), video.requests.map { it.offset })
        assertEquals(listOf("検索済み"), video.requests.map { it.query }.distinct())
        assertNull((model.uiState.value as SearchUiState.Success).listError)
    }

    @Test
    fun `動画の追加取得に失敗しても同じページを再試行できる`() = runBlocking {
        val video = VideoSearchStub()
        val model = viewModel(video)
        model.onQueryChange("動画")
        model.search()
        yield()
        val first = model.uiState.value as SearchUiState.Success

        video.shouldFail = true
        model.loadNextPage()
        yield()
        val failed = model.uiState.value as SearchUiState.Success
        assertSame(first.videos, failed.videos)
        assertEquals(SearchListError.NEXT_PAGE, failed.listError)
        assertFalse(failed.isLoadingMore)

        video.shouldFail = false
        model.onQueryChange("別の語")
        model.loadNextPage()
        yield()
        assertEquals(listOf(0, 30, 30), video.requests.map { it.offset })
        val retried = model.uiState.value as SearchUiState.Success
        assertNull(retried.listError)
        assertEquals(60, retried.videos.size)
    }

    @Test
    fun `ユーザー検索の追加取得と更新は失敗した操作を同じ条件で再試行できる`() = runBlocking {
        val cloud = UserSearchStub()
        val model = viewModel(VideoSearchStub(), cloud)
        model.onTargetChange(SearchTarget.USER)
        model.onQueryChange("ユーザー")
        model.search()
        yield()
        model.onQueryChange("編集中")
        cloud.shouldFail = true
        model.loadNextPage()
        yield()
        val failed = model.uiState.value as SearchUiState.UserSuccess
        assertEquals(listOf(1L), failed.users.map { it.id })
        assertEquals(SearchListError.NEXT_PAGE, failed.listError)
        assertFalse(failed.isLoadingMore)

        cloud.shouldFail = false
        model.loadNextPage()
        yield()
        assertEquals(listOf(1L, 2L), (model.uiState.value as SearchUiState.UserSuccess).users.map { it.id })
        cloud.shouldFail = true
        model.refresh()
        yield()
        val refreshFailed = model.uiState.value as SearchUiState.UserSuccess
        assertEquals(listOf(1L, 2L), refreshFailed.users.map { it.id })
        assertEquals(SearchListError.REFRESH, refreshFailed.listError)
        assertFalse(model.isRefreshing.value)

        cloud.shouldFail = false
        model.refresh()
        yield()
        assertEquals(listOf(0, 25, 25, 0, 0), cloud.requests.map { it.second })
        assertEquals(listOf("ユーザー"), cloud.requests.map { it.first }.distinct())
        assertNull((model.uiState.value as SearchUiState.UserSuccess).listError)
    }

    @Test
    fun `追加取得中に次を検索すると古い結果は反映されない`() = runBlocking {
        val video = VideoSearchStub()
        val model = viewModel(video)
        model.onQueryChange("最初")
        model.search()
        yield()

        val pendingPage = CompletableDeferred<Unit>()
        video.nextPageGate = pendingPage
        model.loadNextPage()
        yield()
        model.onQueryChange("次")
        model.search()
        yield()
        pendingPage.complete(Unit)
        yield()

        val results = model.uiState.value as SearchUiState.Success
        assertEquals(30, results.videos.size)
        assertEquals(listOf("次"), results.videos.map { it.title }.distinct())
        assertNull(results.listError)
    }

    private fun CoroutineScope.viewModel(
        video: VideoSearchStub,
        cloud: UserSearchStub = UserSearchStub()
    ): SearchViewModel {
        val library = object : LibraryRepository by unusedRepository<LibraryRepository>() {
            override fun getSearchHistory() = emptyFlow<List<SearchHistoryItem>>()
            override suspend fun recordSearch(keyword: String) = Unit
        }
        return SearchViewModel(video, library, cloud, requestScope = this)
    }

    private data class VideoRequest(
        val query: String, val target: SearchTarget, val sort: SearchSort, val offset: Int,
        val filter: SearchFilterCriteria
    )
    private data class ShortRequest(val query: String, val sort: SearchSort, val page: Int, val isTagSearch: Boolean)

    private class VideoSearchStub : VideoRepository by unusedRepository<VideoRepository>() {
        val requests = mutableListOf<VideoRequest>()
        val shortRequests = mutableListOf<ShortRequest>()
        var shouldFail = false
        var nextPageGate: CompletableDeferred<Unit>? = null

        override suspend fun searchVideos(
            query: String, target: SearchTarget, sort: SearchSort, offset: Int, limit: Int,
            filter: SearchFilterCriteria
        ): Result<List<VideoSummary>> {
            requests += VideoRequest(query, target, sort, offset, filter)
            if (offset > 0) nextPageGate?.await()
            return videos(query, offset, limit)
        }

        override suspend fun searchShorts(
            query: String, sort: SearchSort, page: Int, pageSize: Int, isTagSearch: Boolean,
            expectedSession: SessionRequestGuard?,
        ): Result<List<VideoSummary>> {
            shortRequests += ShortRequest(query, sort, page, isTagSearch)
            return videos(query, (page - 1) * pageSize, pageSize)
        }

        private fun videos(query: String, offset: Int, limit: Int): Result<List<VideoSummary>> {
            if (shouldFail) return Result.failure(IOException("通信失敗"))
            return Result.success(List(limit) { index ->
                VideoSummary(
                    contentId = "sm${offset + index}", title = query, viewCounter = 0,
                    commentCounter = 0, likeCounter = 0, mylistCounter = 0,
                    lengthSeconds = 0, thumbnailUrl = "", startTime = ""
                )
            })
        }
    }

    private class UserSearchStub : CloudLibraryRepository by unusedRepository<CloudLibraryRepository>() {
        override val cloudMutations: Flow<CloudLibraryMutationEvent> = emptyFlow()
        val requests = mutableListOf<Pair<String, Int>>()
        var shouldFail = false

        override suspend fun searchUsers(keyword: String, offset: Int): Result<UserSearchPage> {
            requests += keyword to offset
            if (shouldFail) return Result.failure(IOException("通信失敗"))
            val user = OwnerProfile(if (offset == 0) 1L else 2L, nickname = keyword)
            return Result.success(UserSearchPage(listOf(user), hasMore = offset == 0, nextOffset = offset + 25))
        }
    }
}

/** 各テストで明示的に用意した Repository 操作だけを許可する。 */
private inline fun <reified T> unusedRepository(): T {
    val type = T::class.java
    return type.cast(Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, _ ->
        error("想定外の Repository 操作：${method.name}")
    })!!
}
