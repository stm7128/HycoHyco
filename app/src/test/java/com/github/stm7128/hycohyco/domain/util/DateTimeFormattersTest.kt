package com.github.stm7128.hycohyco.domain.util

import com.github.stm7128.hycohyco.domain.model.DownloadedVideoItem
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * DateTimeFormatters および再生時間フォーマット委譲先の単体テスト
 */
class DateTimeFormattersTest {

    @Test
    fun formatDurationSeconds_handlesZeroNegativeUnderAndOverOneHour() {
        assertEquals("00:00", DateTimeFormatters.formatDurationSeconds(-3600L))
        assertEquals("00:00", DateTimeFormatters.formatDurationSeconds(-1L))
        assertEquals("00:00", DateTimeFormatters.formatDurationSeconds(0L))
        assertEquals("00:05", DateTimeFormatters.formatDurationSeconds(5L))
        assertEquals("01:05", DateTimeFormatters.formatDurationSeconds(65L))
        assertEquals("59:59", DateTimeFormatters.formatDurationSeconds(3599L))
        assertEquals("1:00:00", DateTimeFormatters.formatDurationSeconds(3600L))
        assertEquals("1:01:01", DateTimeFormatters.formatDurationSeconds(3661L))
        assertEquals("12:34:56", DateTimeFormatters.formatDurationSeconds(45296L))
        assertEquals("100:00:00", DateTimeFormatters.formatDurationSeconds(360000L))
    }

    @Test
    fun formatDurationMs_truncatesMillisAndHandlesBoundaries() {
        assertEquals("00:00", DateTimeFormatters.formatDurationMs(-10_000L))
        assertEquals("00:00", DateTimeFormatters.formatDurationMs(-1L))
        assertEquals("00:00", DateTimeFormatters.formatDurationMs(0L))
        assertEquals("00:00", DateTimeFormatters.formatDurationMs(999L))
        assertEquals("00:01", DateTimeFormatters.formatDurationMs(1_000L))
        assertEquals("01:05", DateTimeFormatters.formatDurationMs(65_999L))
        assertEquals("59:59", DateTimeFormatters.formatDurationMs(3_599_999L))
        assertEquals("1:00:00", DateTimeFormatters.formatDurationMs(3_600_000L))
        assertEquals("1:01:01", DateTimeFormatters.formatDurationMs(3_661_500L))
    }

    @Test
    fun videoModels_delegateFormattedDurationConsistently() {
        val summaryShort = createVideoSummary(lengthSeconds = 255)
        val summaryLong = createVideoSummary(lengthSeconds = 3665)
        val summaryNegative = createVideoSummary(lengthSeconds = -5)

        assertEquals("04:15", summaryShort.formattedDuration)
        assertEquals("1:01:05", summaryLong.formattedDuration)
        assertEquals("00:00", summaryNegative.formattedDuration)

        val downloadedShort = DownloadedVideoItem(videoId = "sm1", title = "短尺", durationMs = 255_999L)
        val downloadedLong = DownloadedVideoItem(videoId = "sm2", title = "長尺", durationMs = 3_665_000L)
        val downloadedNegative = DownloadedVideoItem(videoId = "sm3", title = "負値", durationMs = -1_000L)

        assertEquals("04:15", downloadedShort.formattedDuration)
        assertEquals("1:01:05", downloadedLong.formattedDuration)
        assertEquals("00:00", downloadedNegative.formattedDuration)
    }

    @Test
    fun formatEpochMillisToDateTime_formatsValidAndReturnsEmptyForNonPositive() {
        assertEquals("", DateTimeFormatters.formatEpochMillisToDateTime(0L))
        assertEquals("", DateTimeFormatters.formatEpochMillisToDateTime(-1000L))

        val millis = 1_700_000_000_000L
        val expected = DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm", Locale.ROOT)
            .withZone(ZoneId.systemDefault())
            .format(Instant.ofEpochMilli(millis))
        assertEquals(expected, DateTimeFormatters.formatEpochMillisToDateTime(millis))
    }

    private fun createVideoSummary(lengthSeconds: Int): VideoSummary = VideoSummary(
        contentId = "sm9",
        title = "テスト動画",
        viewCounter = 0,
        commentCounter = 0,
        likeCounter = 0,
        mylistCounter = 0,
        lengthSeconds = lengthSeconds,
        thumbnailUrl = "",
        startTime = ""
    )
}
