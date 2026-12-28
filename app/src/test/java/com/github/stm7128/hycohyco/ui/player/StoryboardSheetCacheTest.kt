package com.github.stm7128.hycohyco.ui.player

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.colorspace.ColorSpace
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import com.github.stm7128.hycohyco.domain.model.VideoStoryboard
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class StoryboardSheetCacheTest {

    private class FakeImageBitmap(
        override val width: Int = 100,
        override val height: Int = 100,
    ) : ImageBitmap {
        override val config: ImageBitmapConfig = ImageBitmapConfig.Rgb565
        override val colorSpace: ColorSpace = ColorSpaces.Srgb
        override val hasAlpha: Boolean = false
        override fun readPixels(
            buffer: IntArray,
            startX: Int,
            startY: Int,
            width: Int,
            height: Int,
            bufferOffset: Int,
            stride: Int,
        ) = Unit
        override fun prepareToDraw() = Unit
    }

    private fun createStoryboard(
        sheetCount: Int = 8,
        cookie: String = "domand_bid=old",
        urlPrefix: String = "https://example.com/sheet_",
    ): VideoStoryboard = VideoStoryboard(
        videoId = "sm1",
        thumbnailWidth = 160,
        thumbnailHeight = 90,
        columns = 10,
        rows = 10,
        intervalMs = 1_000L,
        sheetUrls = List(sheetCount) { "$urlPrefix$it.jpg" },
        domandBidCookie = cookie,
    )

    @Test
    fun `LRUは6シートを超えると最も古いシートを追い出す`() = runTest {
        val dispatcher = kotlinx.coroutines.test.StandardTestDispatcher(testScheduler)
        val cache = StoryboardSheetCache(
            storyboard = createStoryboard(sheetCount = 8),
            loadSheetBytes = { url, _ -> url.toByteArray() },
            scope = this,
            decodeSheet = { FakeImageBitmap() },
            ioDispatcher = dispatcher,
        )

        for (i in 0..6) {
            cache.requestSheet(i, prefetchNeighbors = false)
            advanceUntilIdle()
        }

        assertNull(cache.getSheet(0))
        for (i in 1..6) {
            assertNotNull("sheet $i should remain cached", cache.getSheet(i))
        }
    }

    @Test
    fun `同一シートの重複要求は1回の通信に抑止される`() = runTest {
        val dispatcher = kotlinx.coroutines.test.StandardTestDispatcher(testScheduler)
        val calls = AtomicInteger(0)
        val cache = StoryboardSheetCache(
            storyboard = createStoryboard(sheetCount = 3),
            loadSheetBytes = { _, _ ->
                calls.incrementAndGet()
                byteArrayOf(1, 2, 3)
            },
            scope = this,
            decodeSheet = { FakeImageBitmap() },
            ioDispatcher = dispatcher,
        )

        cache.requestSheet(0, prefetchNeighbors = false)
        cache.requestSheet(0, prefetchNeighbors = false)
        runCurrent()
        assertEquals(1, calls.get())
        advanceUntilIdle()
        assertEquals(1, calls.get())
        assertNotNull(cache.getSheet(0))
    }

    @Test
    fun `clearは進行中ジョブをキャンセルしキャッシュを破棄する`() = runTest {
        val dispatcher = kotlinx.coroutines.test.StandardTestDispatcher(testScheduler)
        var cancelled = false
        val cache = StoryboardSheetCache(
            storyboard = createStoryboard(sheetCount = 2),
            loadSheetBytes = { _, _ ->
                try {
                    awaitCancellation()
                } finally {
                    cancelled = true
                }
            },
            scope = this,
            decodeSheet = { FakeImageBitmap() },
            ioDispatcher = dispatcher,
        )

        cache.requestSheet(0, prefetchNeighbors = false)
        runCurrent()
        cache.clear()
        advanceUntilIdle()

        assertTrue(cancelled)
        assertNull(cache.getSheet(0))
    }

    @Test
    fun `画素数上限検証は16M画素以下を許可し超過や非正値を拒否する`() {
        assertTrue(isStoryboardBitmapSizeAllowed(4000, 4000))
        assertFalse(isStoryboardBitmapSizeAllowed(4001, 4000))
        assertFalse(isStoryboardBitmapSizeAllowed(10000, 10000))
        assertFalse(isStoryboardBitmapSizeAllowed(0, 100))
        assertFalse(isStoryboardBitmapSizeAllowed(100, -1))
    }

    @Test
    fun `失敗シートはクールダウン経過後に再試行可能になる`() = runTest {
        val dispatcher = kotlinx.coroutines.test.StandardTestDispatcher(testScheduler)
        var now = 1_000L
        val calls = AtomicInteger(0)
        val cache = StoryboardSheetCache(
            storyboard = createStoryboard(sheetCount = 2),
            loadSheetBytes = { _, _ ->
                if (calls.incrementAndGet() == 1) null else byteArrayOf(1)
            },
            scope = this,
            decodeSheet = { FakeImageBitmap() },
            nowMs = { now },
            ioDispatcher = dispatcher,
        )

        cache.requestSheet(0, prefetchNeighbors = false)
        advanceUntilIdle()
        assertTrue(cache.isSheetFailed(0))
        assertEquals(1, calls.get())

        // クールダウン期間内は再通信しない
        now += StoryboardSheetCache.FAILED_SHEET_RETRY_COOLDOWN_MS - 1L
        cache.requestSheet(0, prefetchNeighbors = false)
        advanceUntilIdle()
        assertEquals(1, calls.get())

        // クールダウン経過後は再試行して成功する
        now += 1L
        assertFalse(cache.isSheetFailed(0))
        cache.requestSheet(0, prefetchNeighbors = false)
        advanceUntilIdle()
        assertEquals(2, calls.get())
        assertNotNull(cache.getSheet(0))
    }

    @Test
    fun `HTTP401や403はマニフェスト再取得を最大1回だけ行い新Cookieで再試行する`() = runTest {
        val dispatcher = kotlinx.coroutines.test.StandardTestDispatcher(testScheduler)
        val refreshCalls = AtomicInteger(0)
        val receivedCookies = mutableListOf<String>()
        val cache = StoryboardSheetCache(
            storyboard = createStoryboard(sheetCount = 2, cookie = "domand_bid=expired"),
            loadSheetBytes = { _, cookie ->
                receivedCookies += cookie
                if (cookie == "domand_bid=expired") {
                    throw StoryboardAuthException(403, "Forbidden")
                }
                byteArrayOf(7, 8, 9)
            },
            scope = this,
            onRefreshStoryboard = {
                refreshCalls.incrementAndGet()
                createStoryboard(sheetCount = 2, cookie = "domand_bid=fresh")
            },
            decodeSheet = { FakeImageBitmap() },
            ioDispatcher = dispatcher,
        )

        cache.requestSheet(0, prefetchNeighbors = false)
        advanceUntilIdle()
        assertEquals(1, refreshCalls.get())
        assertEquals(listOf("domand_bid=expired", "domand_bid=fresh"), receivedCookies)
        assertNotNull(cache.getSheet(0))

        // 別シートが再度 401/403 を返しても 2 回目の再取得は行わない
        val loopRefreshCalls = AtomicInteger(0)
        val loopCache = StoryboardSheetCache(
            storyboard = createStoryboard(sheetCount = 2, cookie = "domand_bid=always_bad"),
            loadSheetBytes = { _, _ -> throw StoryboardAuthException(401, "Unauthorized") },
            scope = this,
            onRefreshStoryboard = {
                loopRefreshCalls.incrementAndGet()
                createStoryboard(sheetCount = 2, cookie = "domand_bid=still_bad")
            },
            decodeSheet = { FakeImageBitmap() },
            ioDispatcher = dispatcher,
        )
        loopCache.requestSheet(0, prefetchNeighbors = false)
        advanceUntilIdle()
        loopCache.requestSheet(1, prefetchNeighbors = false)
        advanceUntilIdle()
        assertEquals(1, loopRefreshCalls.get())
        assertTrue(loopCache.isSheetFailed(0))
        assertTrue(loopCache.isSheetFailed(1))
    }
}
