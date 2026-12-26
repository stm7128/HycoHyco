package com.github.stm7128.hycohyco.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class PlaybackStatsShortVideoTest {

    private val tokyo: ZoneId = ZoneId.of("Asia/Tokyo")

    private fun tracker() = PlaybackStatsTracker(zoneIdProvider = { tokyo })

    private fun epochMs(year: Int, month: Int, day: Int, hour: Int, minute: Int, second: Int): Long =
        LocalDateTime.of(year, month, day, hour, minute, second).atZone(tokyo).toInstant().toEpochMilli()

    @Test
    fun `5秒未満の動画は先頭から自然終了で1回加算する`() {
        val tracker = tracker()
        val baseWall = epochMs(2026, 12, 22, 12, 0, 0)
        tracker.openVideo("smShort", durationMs = 3_000L, sample = PlaybackStatsClockSample(0L, baseWall))
        tracker.onPlayingChanged(true, PlaybackStatsClockSample(0L, baseWall))
        tracker.onEnded(PlaybackStatsClockSample(3_000L, baseWall + 3_000L))

        val deltas = tracker.drainPendingDeltas()
        assertEquals(
            listOf(PlaybackStatsDelta(LocalDate.of(2026, 12, 22), "smShort", 3_000L, 1, hour = 12)),
            deltas,
        )
    }

    @Test
    fun `5秒未満の動画は初回ループ到達で1回だけ加算し2回目以降や5秒到達で重複しない`() {
        val tracker = tracker()
        val baseWall = epochMs(2026, 12, 22, 12, 0, 0)
        tracker.openVideo("smLoop", durationMs = 3_000L, sample = PlaybackStatsClockSample(0L, baseWall))
        tracker.onPlayingChanged(true, PlaybackStatsClockSample(0L, baseWall))
        // 2倍速想定で 1.5 秒の実再生で初回ループに到達しても 1 回
        tracker.onLoopCompleted(PlaybackStatsClockSample(1_500L, baseWall + 1_500L))
        tracker.onLoopCompleted(PlaybackStatsClockSample(3_000L, baseWall + 3_000L))
        tracker.onTick(PlaybackStatsClockSample(6_000L, baseWall + 6_000L))

        val deltas = tracker.drainPendingDeltas()
        assertEquals(
            listOf(PlaybackStatsDelta(LocalDate.of(2026, 12, 22), "smLoop", 6_000L, 1, hour = 12)),
            deltas,
        )
    }

    @Test
    fun `5秒未満の動画で末尾シークや途中開始だけでは回数に加算しない`() {
        val tracker = tracker()
        val baseWall = epochMs(2026, 12, 22, 12, 0, 0)
        tracker.openVideo("smSeek", durationMs = 3_000L, sample = PlaybackStatsClockSample(0L, baseWall))
        tracker.onPlayingChanged(true, PlaybackStatsClockSample(0L, baseWall))
        tracker.onSeek(2_900L, PlaybackStatsClockSample(200L, baseWall + 200L))
        tracker.onEnded(PlaybackStatsClockSample(300L, baseWall + 300L))

        tracker.openVideo(
            "smMid",
            durationMs = 3_000L,
            sample = PlaybackStatsClockSample(1_000L, baseWall + 1_000L),
            startPositionMs = 2_000L,
        )
        tracker.onPlayingChanged(true, PlaybackStatsClockSample(1_000L, baseWall + 1_000L))
        tracker.onEnded(PlaybackStatsClockSample(2_000L, baseWall + 2_000L))

        // 先頭へシーク直後に実再生 0ms で終了した場合も加算しない
        tracker.openVideo("smZero", durationMs = 3_000L, sample = PlaybackStatsClockSample(3_000L, baseWall + 3_000L))
        tracker.onSeek(0L, PlaybackStatsClockSample(3_000L, baseWall + 3_000L))
        tracker.onEnded(PlaybackStatsClockSample(3_000L, baseWall + 3_000L))

        val deltas = tracker.drainPendingDeltas()
        assertEquals(
            listOf(
                PlaybackStatsDelta(LocalDate.of(2026, 12, 22), "smSeek", 300L, 0, hour = 12),
                PlaybackStatsDelta(LocalDate.of(2026, 12, 22), "smMid", 1_000L, 0, hour = 12),
            ),
            deltas,
        )
    }

    @Test
    fun `ちょうど5秒の動画は2秒時点の終了では加算しない`() {
        val tracker = tracker()
        val baseWall = epochMs(2026, 12, 22, 12, 0, 0)
        tracker.openVideo("sm5s", durationMs = 5_000L, sample = PlaybackStatsClockSample(0L, baseWall))
        tracker.onPlayingChanged(true, PlaybackStatsClockSample(0L, baseWall))
        tracker.onEnded(PlaybackStatsClockSample(2_000L, baseWall + 2_000L))

        val deltas = tracker.drainPendingDeltas()
        assertEquals(
            listOf(PlaybackStatsDelta(LocalDate.of(2026, 12, 22), "sm5s", 2_000L, 0, hour = 12)),
            deltas,
        )
    }

    @Test
    fun `尺が後から確定した5秒未満動画も自然終了で1回加算する`() {
        val tracker = tracker()
        val baseWall = epochMs(2026, 12, 22, 12, 0, 0)
        tracker.openVideo("smLate", durationMs = 0L, sample = PlaybackStatsClockSample(0L, baseWall))
        tracker.onPlayingChanged(true, PlaybackStatsClockSample(0L, baseWall))
        tracker.updateDuration(3_500L)
        tracker.onEnded(PlaybackStatsClockSample(3_500L, baseWall + 3_500L))

        val deltas = tracker.drainPendingDeltas()
        assertEquals(
            listOf(PlaybackStatsDelta(LocalDate.of(2026, 12, 22), "smLate", 3_500L, 1, hour = 12)),
            deltas,
        )
    }

    @Test
    fun `250ms以下の極短尺動画では末尾シークや途中開始で完走判定しない`() {
        val tracker = tracker()
        val baseWall = epochMs(2026, 12, 22, 12, 0, 0)
        // 250ms の動画で末尾シーク後に自然終了しても加算しない
        tracker.openVideo("smTinySeek", durationMs = 250L, sample = PlaybackStatsClockSample(0L, baseWall))
        tracker.onPlayingChanged(true, PlaybackStatsClockSample(0L, baseWall))
        tracker.onSeek(250L, PlaybackStatsClockSample(10L, baseWall + 10L))
        tracker.onEnded(PlaybackStatsClockSample(20L, baseWall + 20L))

        // 200ms の動画で末尾から開始して自然終了しても加算しない
        tracker.openVideo(
            "smTinyStart",
            durationMs = 200L,
            sample = PlaybackStatsClockSample(100L, baseWall + 100L),
            startPositionMs = 200L,
        )
        tracker.onPlayingChanged(true, PlaybackStatsClockSample(100L, baseWall + 100L))
        tracker.onEnded(PlaybackStatsClockSample(150L, baseWall + 150L))

        // 200ms の動画で先頭(0ms)から実再生して自然終了した場合は1回加算する
        tracker.openVideo("smTinyFull", durationMs = 200L, sample = PlaybackStatsClockSample(200L, baseWall + 200L))
        tracker.onPlayingChanged(true, PlaybackStatsClockSample(200L, baseWall + 200L))
        tracker.onEnded(PlaybackStatsClockSample(400L, baseWall + 400L))

        val deltas = tracker.drainPendingDeltas()
        assertEquals(
            listOf(
                PlaybackStatsDelta(LocalDate.of(2026, 12, 22), "smTinySeek", 20L, 0, hour = 12),
                PlaybackStatsDelta(LocalDate.of(2026, 12, 22), "smTinyStart", 50L, 0, hour = 12),
                PlaybackStatsDelta(LocalDate.of(2026, 12, 22), "smTinyFull", 200L, 1, hour = 12),
            ),
            deltas,
        )
    }

    @Test
    fun `動画尺が後から250ms以下と確定した場合に開始位置を再評価する`() {
        val tracker = tracker()
        val baseWall = epochMs(2026, 12, 22, 12, 0, 0)
        // 尺不明で 190ms 地点から開始 → 200ms と確定 → 10ms 再生して終了しても加算しない
        tracker.openVideo(
            "smTinyLate",
            durationMs = 0L,
            sample = PlaybackStatsClockSample(0L, baseWall),
            startPositionMs = 190L,
        )
        tracker.onPlayingChanged(true, PlaybackStatsClockSample(0L, baseWall))
        tracker.updateDuration(200L)
        tracker.onEnded(PlaybackStatsClockSample(10L, baseWall + 10L))

        val deltas = tracker.drainPendingDeltas()
        assertEquals(
            listOf(PlaybackStatsDelta(LocalDate.of(2026, 12, 22), "smTinyLate", 10L, 0, hour = 12)),
            deltas,
        )
    }
}
