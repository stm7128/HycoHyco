package com.github.stm7128.hycohyco.ui.player

import com.github.stm7128.hycohyco.domain.model.VideoSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaybackQueueBuilderTest {

    private fun video(
        id: String,
        title: String = "タイトル_$id",
        contentType: String = "official",
    ) = VideoSummary(
        contentId = id,
        title = title,
        viewCounter = 100,
        commentCounter = 10,
        likeCounter = 5,
        mylistCounter = 2,
        lengthSeconds = 120,
        thumbnailUrl = "https://example.com/$id.jpg",
        startTime = "2026-01-01T00:00:00+09:00",
        ownerName = "投稿者",
        contentType = contentType,
    )

    @Test
    fun `通常動画一覧からショート・空ID・重複を除外し表示順とメタデータを保持する`() {
        val v1 = video("sm1", title = "最初")
        val shortByType = video("sm2", contentType = "short")
        val shortById = video("ss3")
        val blank = video("   ")
        val v1Dup = video("sm1", title = "重複")
        val v4 = video("sm4", title = "中間")
        val v5 = video("sm5", title = "末尾")

        val plan = buildPlaybackQueuePlan(
            videos = listOf(v1, shortByType, shortById, blank, v1Dup, v4, v5),
            selectedVideo = v4,
            origin = PlaybackQueueOrigin.COLLECTION_AUTO,
        )!!

        assertEquals(listOf("sm1", "sm4", "sm5"), plan.queueIds)
        assertEquals("sm4", plan.startVideoId)
        assertEquals(1, plan.startIndex)
        assertEquals(PlaybackQueueOrigin.COLLECTION_AUTO, plan.origin)
        assertEquals("最初", plan.initialSummaries["sm1"]?.title)
        assertEquals("中間", plan.initialSummaries["sm4"]?.title)
        assertEquals("末尾", plan.initialSummaries["sm5"]?.title)
        assertEquals(3, plan.initialSummaries.size)
    }

    @Test
    fun `先頭・末尾・逆順ソート・1件のみの境界が正しく解決される`() {
        val a = video("sm10")
        val b = video("sm20")
        val c = video("sm30")

        val headPlan = buildPlaybackQueuePlan(listOf(c, b, a), c)!!
        assertEquals(listOf("sm30", "sm20", "sm10"), headPlan.queueIds)
        assertEquals(0, headPlan.startIndex)

        val tailPlan = buildPlaybackQueuePlan(listOf(c, b, a), a)!!
        assertEquals(2, tailPlan.startIndex)

        val singlePlan = buildPlaybackQueuePlan(listOf(b), b)!!
        assertEquals(listOf("sm20"), singlePlan.queueIds)
        assertEquals(0, singlePlan.startIndex)
    }

    @Test
    fun `空一覧・全件ショート・選択動画不在・ID由来ショートの無効ケースはnullを返す`() {
        val s1 = video("ss1")
        val s2 = video("sm2", contentType = "short")
        val normal = video("sm9")

        assertNull(buildPlaybackQueuePlan(emptyList(), normal))
        assertNull(buildPlaybackQueuePlan(listOf(s1, s2), s1))
        assertNull(buildPlaybackQueuePlan(listOf(s1, s2), s2))
        assertNull(buildPlaybackQueuePlan(listOf(video("sm1")), normal))
        assertNull(buildPlaybackQueuePlan(listOf(normal), video("   ")))
    }

    @Test
    fun `IDリストからの構築も空IDと重複を除去して開始インデックスを補正する`() {
        val plan = buildPlaybackQueuePlanFromIds(
            videoIds = listOf("sm1", "", "sm1", "sm2", "sm3"),
            startIndex = 3,
            origin = PlaybackQueueOrigin.PLAYLIST,
        )!!
        assertEquals(listOf("sm1", "sm2", "sm3"), plan.queueIds)
        assertEquals("sm2", plan.startVideoId)
        assertEquals(1, plan.startIndex)
    }
}
