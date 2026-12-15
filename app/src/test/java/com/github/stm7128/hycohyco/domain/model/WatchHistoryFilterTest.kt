package com.github.stm7128.hycohyco.domain.model

import com.github.stm7128.hycohyco.ui.library.toVideoSummary
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchHistoryFilterTest {

    private val tokyo = ZoneId.of("Asia/Tokyo")
    private val nowMs = ZonedDateTime.of(2026, 12, 15, 14, 0, 0, 0, tokyo).toInstant().toEpochMilli()

    @Test
    fun `種類絞り込みは判別不能な旧履歴をすべてのみに含め長さで推測しない`() {
        val items = listOf(
            item("smOld", durationMs = 20_000L, contentType = WatchHistoryContentType.UNKNOWN),
            item("smLong", durationMs = 120_000L, contentType = WatchHistoryContentType.LONG),
            item("ssShort", durationMs = 20_000L, contentType = WatchHistoryContentType.SHORT),
        )
        assertEquals(3, WatchHistoryQueryEngine.apply(items, WatchHistoryQuery(typeFilter = WatchHistoryTypeFilter.ALL)).size)
        assertEquals(listOf("smLong"), WatchHistoryQueryEngine.apply(items, WatchHistoryQuery(typeFilter = WatchHistoryTypeFilter.LONG)).map { it.videoId })
        assertEquals(listOf("ssShort"), WatchHistoryQueryEngine.apply(items, WatchHistoryQuery(typeFilter = WatchHistoryTypeFilter.SHORT)).map { it.videoId })
    }

    @Test
    fun `視聴進捗絞り込みは95パーセント境界を判定し0秒と長さ不明をすべてのみに含める`() {
        val items = listOf(
            item("smZero", durationMs = 100_000L, positionMs = 0L),
            item("smUnknown", durationMs = 0L, positionMs = 50_000L),
            item("smBelow", durationMs = 100_000L, positionMs = 94_999L),
            item("smExact", durationMs = 100_000L, positionMs = 95_000L),
        )
        assertEquals(
            listOf("smBelow"),
            WatchHistoryQueryEngine.apply(items, WatchHistoryQuery(progressFilter = WatchHistoryProgressFilter.IN_PROGRESS)).map { it.videoId },
        )
        assertEquals(
            listOf("smExact"),
            WatchHistoryQueryEngine.apply(items, WatchHistoryQuery(progressFilter = WatchHistoryProgressFilter.COMPLETED)).map { it.videoId },
        )
    }

    @Test
    fun `期間絞り込みは端末の暦境界で判定しダウンロード済みと由来をAND合成する`() {
        val todayStart = LocalDate.of(2026, 12, 15).atStartOfDay(tokyo).toInstant().toEpochMilli()
        val yesterdayEnd = todayStart - 1L
        val sevenDaysStart = LocalDate.of(2026, 12, 9).atStartOfDay(tokyo).toInstant().toEpochMilli()
        val beforeSevenDays = sevenDaysStart - 1L

        val items = listOf(
            item("smToday", watchedAt = todayStart, origin = WatchHistoryOrigin.CLOUD_IMPORTED),
            item("smYesterday", watchedAt = yesterdayEnd, origin = WatchHistoryOrigin.LOCAL),
            item("sm7Days", watchedAt = sevenDaysStart, origin = WatchHistoryOrigin.CLOUD_IMPORTED),
            item("smOld", watchedAt = beforeSevenDays, origin = WatchHistoryOrigin.CLOUD_IMPORTED),
        )

        assertEquals(
            listOf("smToday"),
            WatchHistoryQueryEngine.apply(items, WatchHistoryQuery(dateFilter = WatchHistoryDateFilter.TODAY), nowEpochMs = nowMs, zoneId = tokyo).map { it.videoId },
        )
        assertEquals(
            listOf("smToday", "smYesterday", "sm7Days"),
            WatchHistoryQueryEngine.apply(items, WatchHistoryQuery(dateFilter = WatchHistoryDateFilter.LAST_7_DAYS), nowEpochMs = nowMs, zoneId = tokyo).map { it.videoId },
        )

        // 期間指定 + ダウンロード済み + 由来 の AND 合成
        val combined = WatchHistoryQueryEngine.apply(
            items = items,
            query = WatchHistoryQuery(
                dateFilter = WatchHistoryDateFilter.CUSTOM_RANGE,
                customStartDate = LocalDate.of(2026, 12, 9),
                customEndDate = LocalDate.of(2026, 12, 15),
                downloadFilter = WatchHistoryDownloadFilter.DOWNLOADED_ONLY,
                originFilter = WatchHistoryOriginFilter.CLOUD_IMPORTED,
            ),
            downloadedVideoIds = setOf("smToday", "smYesterday", "smOld"),
            nowEpochMs = nowMs,
            zoneId = tokyo,
        )
        assertEquals(listOf("smToday"), combined.map { it.videoId })
    }

    @Test
    fun `toVideoSummaryは動画種別を保持し通常とショートを区別する`() {
        val shortSummary = item("sm9", contentType = WatchHistoryContentType.SHORT).toVideoSummary()
        val longSummary = item("sm10", contentType = WatchHistoryContentType.LONG).toVideoSummary()
        assertTrue(shortSummary.isShort)
        assertFalse(longSummary.isShort)
    }

    private fun item(
        videoId: String,
        durationMs: Long = 60_000L,
        positionMs: Long = 0L,
        watchedAt: Long = nowMs,
        contentType: WatchHistoryContentType = WatchHistoryContentType.LONG,
        origin: WatchHistoryOrigin = WatchHistoryOrigin.LOCAL,
    ) = WatchHistoryItem(
        videoId = videoId,
        title = "title-$videoId",
        thumbnailUrl = "",
        durationMs = durationMs,
        lastPositionMs = positionMs,
        lastWatchedAt = watchedAt,
        contentType = contentType,
        origin = origin,
    )
}
