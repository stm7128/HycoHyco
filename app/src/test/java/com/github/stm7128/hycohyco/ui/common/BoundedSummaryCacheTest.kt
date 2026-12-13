package com.github.stm7128.hycohyco.ui.common

import com.github.stm7128.hycohyco.domain.model.VideoSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BoundedSummaryCacheTest {

    @Test
    fun `上限超過時はアクセス順で最も古いエントリが追い出される`() {
        val cache = BoundedSummaryCache<String>(maxEntries = 3)
        cache["sm1"] = "v1"
        cache["sm2"] = "v2"
        cache["sm3"] = "v3"
        assertEquals(3, cache.size)

        // sm1 を参照して最新利用順へ更新したあと sm4 を追加すると sm2 が追い出される
        assertEquals("v1", cache["sm1"])
        cache["sm4"] = "v4"

        assertEquals(3, cache.size)
        assertTrue(cache.containsKey("sm1"))
        assertFalse(cache.containsKey("sm2"))
        assertTrue(cache.containsKey("sm3"))
        assertTrue(cache.containsKey("sm4"))
    }

    @Test
    fun `無効化 API で対象キーやキー集合や全件を削除できる`() {
        val cache = BoundedSummaryCache<VideoSummary>(maxEntries = 10)
        cache.put("sm1", summary("sm1"))
        cache.put("sm2", summary("sm2"))
        cache.put("sm3", summary("sm3"))

        assertEquals("sm2", cache.invalidate("sm2")?.contentId)
        assertNull(cache["sm2"])
        assertEquals(listOf("sm1", "sm3"), cache.snapshotKeys())

        cache.put("sm4", summary("sm4"))
        cache.invalidateAll(listOf("sm1", "sm4"))
        assertEquals(listOf("sm3"), cache.snapshotKeys())

        cache.clear()
        assertEquals(0, cache.size)
        assertNull(cache["sm3"])
    }

    @Test(expected = IllegalArgumentException::class)
    fun `上限件数に 0 以下を指定すると例外を送出する`() {
        BoundedSummaryCache<String>(maxEntries = 0)
    }

    private fun summary(id: String) = VideoSummary(
        contentId = id, title = id, viewCounter = 1, commentCounter = 0,
        likeCounter = 0, mylistCounter = 0, lengthSeconds = 60, thumbnailUrl = "", startTime = "",
    )
}