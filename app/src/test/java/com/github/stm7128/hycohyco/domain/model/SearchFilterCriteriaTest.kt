package com.github.stm7128.hycohyco.domain.model

import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchFilterCriteriaTest {
    @Test
    fun `投稿日時の下限は東京時刻で算出する`() {
        val now = ZonedDateTime.parse("2025-03-31T18:30:00Z")
        assertEquals(
            listOf(
                null,
                "2025-03-31T03:30:00+09:00",
                "2025-03-25T03:30:00+09:00",
                "2025-03-02T03:30:00+09:00",
                "2024-04-01T03:30:00+09:00"
            ),
            PostedDateRange.entries.map { it.startTimeGteIso(now) }
        )
    }

    @Test
    fun `動画時間と最低再生数を API の境界値に対応付ける`() {
        assertEquals(
            listOf(null to null, null to 300, 300 to 1200, 1200 to null),
            VideoDurationRange.entries.map { it.minSeconds to it.maxSeconds }
        )
        assertEquals(
            listOf(null, 1_000, 10_000, 50_000, 100_000),
            MinViewCountFilter.entries.map { it.minCount }
        )
    }

    @Test
    fun `動画時間に上下限があっても適用項目は一件として数える`() {
        val empty = SearchFilterCriteria()
        val durationOnly = empty.copy(duration = VideoDurationRange.FIVE_TO_20_MIN)
        val dateAndDuration = durationOnly.copy(postedDate = PostedDateRange.WITHIN_1_WEEK)
        val all = dateAndDuration.copy(minViewCount = MinViewCountFilter.AT_LEAST_1K)

        assertEquals(listOf(0, 1, 2, 3), listOf(empty, durationOnly, dateAndDuration, all).map { it.activeCount })
        assertFalse(empty.isActive)
        assertTrue(all.isActive)
    }
}
