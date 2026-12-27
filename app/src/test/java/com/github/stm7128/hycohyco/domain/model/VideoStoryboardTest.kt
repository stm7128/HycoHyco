package com.github.stm7128.hycohyco.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VideoStoryboardTest {

    private fun sampleStoryboard(
        sheetUrls: List<String> = listOf(
            "https://asset.domand.nicovideo.jp/sb/0.jpg",
            "https://asset.domand.nicovideo.jp/sb/1.jpg",
        ),
        intervalMs: Long = 5000L,
        columns: Int = 3,
        rows: Int = 2,
        thumbnailWidth: Int = 160,
        thumbnailHeight: Int = 90,
    ) = VideoStoryboard(
        videoId = "sm9",
        thumbnailWidth = thumbnailWidth,
        thumbnailHeight = thumbnailHeight,
        columns = columns,
        rows = rows,
        intervalMs = intervalMs,
        sheetUrls = sheetUrls,
        domandBidCookie = "domand_bid=abc",
    )

    @Test
    fun `resolveFrame は複数シート跨ぎと行列座標を正しく算出する`() {
        val sb = sampleStoryboard()

        // 0ms -> sheet 0, col 0, row 0
        assertEquals(
            StoryboardFrameSpec(0, sb.sheetUrls[0], 0, 0, 160, 90),
            sb.resolveFrame(0L)
        )
        // 5000ms -> frame 1 -> sheet 0, col 1, row 0
        assertEquals(
            StoryboardFrameSpec(0, sb.sheetUrls[0], 160, 0, 160, 90),
            sb.resolveFrame(5_000L)
        )
        // 15000ms -> frame 3 -> sheet 0, col 0, row 1
        assertEquals(
            StoryboardFrameSpec(0, sb.sheetUrls[0], 0, 90, 160, 90),
            sb.resolveFrame(15_000L)
        )
        // 29999ms -> frame 5 -> sheet 0, col 2, row 1
        assertEquals(
            StoryboardFrameSpec(0, sb.sheetUrls[0], 320, 90, 160, 90),
            sb.resolveFrame(29_999L)
        )
        // 30000ms -> frame 6 -> sheet 1, col 0, row 0
        assertEquals(
            StoryboardFrameSpec(1, sb.sheetUrls[1], 0, 0, 160, 90),
            sb.resolveFrame(30_000L)
        )
        // 45000ms -> frame 9 -> sheet 1, col 0, row 1
        assertEquals(
            StoryboardFrameSpec(1, sb.sheetUrls[1], 0, 90, 160, 90),
            sb.resolveFrame(45_000L)
        )
    }

    @Test
    fun `resolveFrame は負の時刻と末尾超過を境界へクランプする`() {
        val sb = sampleStoryboard()

        assertEquals(
            StoryboardFrameSpec(0, sb.sheetUrls[0], 0, 0, 160, 90),
            sb.resolveFrame(-10_000L)
        )
        // 2 シート × 3 列 × 2 行 = 12 フレーム -> 最大インデックス 11 (sheet 1, col 2, row 1)
        assertEquals(
            StoryboardFrameSpec(1, sb.sheetUrls[1], 320, 90, 160, 90),
            sb.resolveFrame(999_999L)
        )
    }

    @Test
    fun `resolveFrame は不正な寸法・間隔・空配列で null を返す`() {
        assertNull(sampleStoryboard(intervalMs = 0L).resolveFrame(1000L))
        assertNull(sampleStoryboard(intervalMs = -500L).resolveFrame(1000L))
        assertNull(sampleStoryboard(columns = 0).resolveFrame(1000L))
        assertNull(sampleStoryboard(rows = 0).resolveFrame(1000L))
        assertNull(sampleStoryboard(thumbnailWidth = 0).resolveFrame(1000L))
        assertNull(sampleStoryboard(thumbnailHeight = -1).resolveFrame(1000L))
        assertNull(sampleStoryboard(sheetUrls = emptyList()).resolveFrame(1000L))
    }

    @Test
    fun `resolveStoryboardSheetUrl は相対URLと絶対URLを正しく解決し非HTTPSを拒否する`() {
        val base = "https://asset.domand.nicovideo.jp/storyboards/abc/storyboard.json"

        assertEquals(
            "https://asset.domand.nicovideo.jp/storyboards/abc/sheet_0.jpg",
            resolveStoryboardSheetUrl(base, "sheet_0.jpg")
        )
        assertEquals(
            "https://asset.domand.nicovideo.jp/storyboards/abc/images/0.jpg",
            resolveStoryboardSheetUrl(base, "./images/0.jpg")
        )
        assertEquals(
            "https://asset.domand.nicovideo.jp/other/sheet_1.jpg",
            resolveStoryboardSheetUrl(base, "https://asset.domand.nicovideo.jp/other/sheet_1.jpg")
        )
        assertNull(resolveStoryboardSheetUrl(base, "http://asset.domand.nicovideo.jp/sheet_0.jpg"))
        assertNull(resolveStoryboardSheetUrl(base, ""))
        assertNull(resolveStoryboardSheetUrl("", "sheet_0.jpg"))
    }

    @Test
    fun `resolveStoryboardSheetUrl は同一オリジンの相対シートURLへマニフェストの署名クエリを引き継ぐ`() {
        val signedBase = "https://asset.domand.nicovideo.jp/sb/storyboard.json?Policy=abc&Signature=def&Key-Pair-Id=K1"

        assertEquals(
            "https://asset.domand.nicovideo.jp/sb/001.jpg?Policy=abc&Signature=def&Key-Pair-Id=K1",
            resolveStoryboardSheetUrl(signedBase, "001.jpg")
        )
        assertEquals(
            "https://asset.domand.nicovideo.jp/sb/002.jpg?custom=1",
            resolveStoryboardSheetUrl(signedBase, "002.jpg?custom=1")
        )
        assertEquals(
            "https://other.domand.nicovideo.jp/001.jpg",
            resolveStoryboardSheetUrl(signedBase, "https://other.domand.nicovideo.jp/001.jpg")
        )
    }
}
