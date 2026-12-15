package com.github.stm7128.hycohyco.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchHistoryMergerTest {

    @Test
    fun `端末のみと取り込みのみを正しく識別し両方nullならnullを返す`() {
        assertNull(WatchHistoryMerger.merge(null, null))

        val local = localItem(videoId = "sm1", watchedAt = 1000L, positionMs = 30_000L, durationMs = 60_000L)
        val mergedLocal = WatchHistoryMerger.merge(local, null)!!
        assertEquals(WatchHistoryOrigin.LOCAL, mergedLocal.origin)
        assertTrue(mergedLocal.hasLocalRecord)
        assertFalse(mergedLocal.hasCloudRecord)
        assertEquals(30_000L, mergedLocal.lastPositionMs)

        val imported = importedRecord(accountId = 1L, videoId = "sm2", watchedAt = 2000L, positionMs = 45_000L, hasPos = true, durationMs = 60_000L)
        val mergedImported = WatchHistoryMerger.merge(null, imported)!!
        assertEquals(WatchHistoryOrigin.CLOUD_IMPORTED, mergedImported.origin)
        assertFalse(mergedImported.hasLocalRecord)
        assertTrue(mergedImported.hasCloudRecord)
        assertEquals(45_000L, mergedImported.lastPositionMs)
    }

    @Test
    fun `同時刻は端末優先で統合し一覧と再開位置が一致する`() {
        val local = localItem(videoId = "sm1", watchedAt = 5000L, positionMs = 20_000L, durationMs = 120_000L, title = "端末タイトル")
        val imported = importedRecord(accountId = 1L, videoId = "sm1", watchedAt = 5000L, positionMs = 80_000L, hasPos = true, durationMs = 120_000L, title = "クラウドタイトル")

        val merged = WatchHistoryMerger.merge(local, imported)!!
        assertEquals(WatchHistoryOrigin.LOCAL, merged.origin)
        assertEquals("端末タイトル", merged.title)
        assertEquals(20_000L, merged.lastPositionMs)
        assertTrue(merged.hasLocalRecord)
        assertTrue(merged.hasCloudRecord)
        assertEquals(merged.lastPositionMs, WatchHistoryMerger.resolveMergedPositionMs(local, imported))
    }

    @Test
    fun `クラウド側が新しければ位置が小さくても巻き戻しとして採用する`() {
        val local = localItem(videoId = "sm1", watchedAt = 1000L, positionMs = 90_000L, durationMs = 120_000L)
        val imported = importedRecord(accountId = 1L, videoId = "sm1", watchedAt = 2000L, positionMs = 15_000L, hasPos = true, durationMs = 120_000L)

        val merged = WatchHistoryMerger.merge(local, imported)!!
        assertEquals(WatchHistoryOrigin.CLOUD_IMPORTED, merged.origin)
        assertEquals(15_000L, merged.lastPositionMs)
    }

    @Test
    fun `位置欠損や0秒で既存の有効再生位置を消去しない`() {
        val local = localItem(videoId = "sm1", watchedAt = 1000L, positionMs = 55_000L, durationMs = 120_000L)
        val missingPos = importedRecord(accountId = 1L, videoId = "sm1", watchedAt = 2000L, positionMs = 0L, hasPos = false, durationMs = 120_000L)
        val zeroPos = importedRecord(accountId = 1L, videoId = "sm1", watchedAt = 2000L, positionMs = 0L, hasPos = true, durationMs = 120_000L)

        assertEquals(55_000L, WatchHistoryMerger.merge(local, missingPos)!!.lastPositionMs)
        assertEquals(55_000L, WatchHistoryMerger.merge(local, zeroPos)!!.lastPositionMs)
    }

    @Test
    fun `動画長超過の位置を補正し空の投稿者名や0のカウンターで既存値を消さない`() {
        val local = localItem(
            videoId = "sm1",
            watchedAt = 1000L,
            positionMs = 10_000L,
            durationMs = 60_000L,
            ownerName = "元投稿者",
            viewCounter = 500,
            contentType = WatchHistoryContentType.LONG,
        )
        val imported = importedRecord(
            accountId = 1L,
            videoId = "sm1",
            watchedAt = 2000L,
            positionMs = 90_000L,
            hasPos = true,
            durationMs = 60_000L,
            ownerName = "",
            viewCounter = 0,
            contentType = WatchHistoryContentType.UNKNOWN,
        )

        val merged = WatchHistoryMerger.merge(local, imported)!!
        assertEquals(60_000L, merged.lastPositionMs)
        assertEquals("元投稿者", merged.ownerName)
        assertEquals(500, merged.viewCounter)
        assertEquals(WatchHistoryContentType.LONG, merged.contentType)
    }

    @Test
    fun `mergeAllは同一動画を1行に統合し視聴日時降順かつvideoId昇順で安定整列する`() {
        val locals = listOf(
            localItem("sm2", watchedAt = 1000L),
            localItem("sm1", watchedAt = 1000L),
        )
        val imported = listOf(
            importedRecord(1L, "sm2", watchedAt = 3000L, positionMs = 12_000L, hasPos = true),
            importedRecord(1L, "sm3", watchedAt = 2000L, positionMs = 0L, hasPos = false),
        )

        val merged = WatchHistoryMerger.mergeAll(locals, imported)
        assertEquals(listOf("sm2", "sm3", "sm1"), merged.map { it.videoId })
    }

    private fun localItem(
        videoId: String,
        watchedAt: Long,
        positionMs: Long = 0L,
        durationMs: Long = 60_000L,
        title: String = "title-$videoId",
        ownerName: String = "owner",
        viewCounter: Int = 10,
        contentType: WatchHistoryContentType = WatchHistoryContentType.UNKNOWN,
    ) = WatchHistoryItem(
        videoId = videoId,
        title = title,
        thumbnailUrl = "https://example.com/$videoId.jpg",
        durationMs = durationMs,
        lastPositionMs = positionMs,
        lastWatchedAt = watchedAt,
        ownerName = ownerName,
        viewCounter = viewCounter,
        contentType = contentType,
    )

    private fun importedRecord(
        accountId: Long,
        videoId: String,
        watchedAt: Long,
        positionMs: Long,
        hasPos: Boolean,
        durationMs: Long = 60_000L,
        title: String = "cloud-$videoId",
        ownerName: String = "cloud-owner",
        viewCounter: Int = 20,
        contentType: WatchHistoryContentType = WatchHistoryContentType.UNKNOWN,
    ) = ImportedWatchHistoryRecord(
        accountId = accountId,
        videoId = videoId,
        title = title,
        thumbnailUrl = "https://example.com/$videoId.jpg",
        durationMs = durationMs,
        lastPositionMs = positionMs,
        hasPlaybackPosition = hasPos,
        lastWatchedAt = watchedAt,
        ownerName = ownerName,
        contentType = contentType,
        viewCounter = viewCounter,
    )
}
