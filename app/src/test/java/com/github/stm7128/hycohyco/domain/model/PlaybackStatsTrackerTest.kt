package com.github.stm7128.hycohyco.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class PlaybackStatsTrackerTest {

    private val tokyo: ZoneId = ZoneId.of("Asia/Tokyo")

    private fun tracker() = PlaybackStatsTracker(zoneIdProvider = { tokyo })

    private fun epochMs(year: Int, month: Int, day: Int, hour: Int, minute: Int, second: Int): Long =
        LocalDateTime.of(year, month, day, hour, minute, second).atZone(tokyo).toInstant().toEpochMilli()

    @Test
    fun `2倍速でも実経過時間を計測し累計5秒で1回だけ加算する`() {
        val tracker = tracker()
        val baseWall = epochMs(2026, 12, 22, 12, 0, 0)
        tracker.openVideo("sm1", durationMs = 60_000L, sample = PlaybackStatsClockSample(0L, baseWall))
        tracker.onPlayingChanged(true, PlaybackStatsClockSample(1_000L, baseWall + 1_000L))
        // 再生速度には依存せず単調時計の 10 秒をそのまま記録する
        tracker.onTick(PlaybackStatsClockSample(11_000L, baseWall + 11_000L))

        val deltas = tracker.drainPendingDeltas()
        assertEquals(
            listOf(PlaybackStatsDelta(LocalDate.of(2026, 12, 22), "sm1", 10_000L, 1, hour = 12)),
            deltas,
        )
    }

    @Test
    fun `2秒でスキップした場合は時間のみ記録し再生回数は0回`() {
        val tracker = tracker()
        val baseWall = epochMs(2026, 12, 22, 12, 0, 0)
        tracker.openVideo("sm2", durationMs = 60_000L, sample = PlaybackStatsClockSample(0L, baseWall))
        tracker.onPlayingChanged(true, PlaybackStatsClockSample(0L, baseWall))
        tracker.closeSession(PlaybackStatsClockSample(2_000L, baseWall + 2_000L))

        val deltas = tracker.drainPendingDeltas()
        assertEquals(
            listOf(PlaybackStatsDelta(LocalDate.of(2026, 12, 22), "sm2", 2_000L, 0, hour = 12)),
            deltas,
        )
    }

    @Test
    fun `3秒と一時停止と2秒で累計5秒となり1回だけ加算する`() {
        val tracker = tracker()
        val baseWall = epochMs(2026, 12, 22, 12, 0, 0)
        tracker.openVideo("sm3", durationMs = 60_000L, sample = PlaybackStatsClockSample(0L, baseWall))
        tracker.onPlayingChanged(true, PlaybackStatsClockSample(0L, baseWall))
        tracker.onPlayingChanged(false, PlaybackStatsClockSample(3_000L, baseWall + 3_000L))
        // 一時停止中の 10 秒は加算しない
        tracker.onPlayingChanged(true, PlaybackStatsClockSample(13_000L, baseWall + 13_000L))
        tracker.onTick(PlaybackStatsClockSample(15_000L, baseWall + 15_000L))
        // さらに再生しても同一セッション中は重複カウントしない
        tracker.onTick(PlaybackStatsClockSample(25_000L, baseWall + 25_000L))

        val deltas = tracker.drainPendingDeltas()
        assertEquals(
            listOf(PlaybackStatsDelta(LocalDate.of(2026, 12, 22), "sm3", 15_000L, 1, hour = 12)),
            deltas,
        )
    }

    @Test
    fun `AからBを経てAへ戻るか明示的に開き直すと再度カウントできる`() {
        val tracker = tracker()
        val baseWall = epochMs(2026, 12, 22, 12, 0, 0)
        tracker.openVideo("smA", 60_000L, PlaybackStatsClockSample(0L, baseWall))
        tracker.onPlayingChanged(true, PlaybackStatsClockSample(0L, baseWall))
        tracker.onTick(PlaybackStatsClockSample(5_000L, baseWall + 5_000L))

        tracker.openVideo("smB", 60_000L, PlaybackStatsClockSample(5_000L, baseWall + 5_000L))
        tracker.onPlayingChanged(true, PlaybackStatsClockSample(5_000L, baseWall + 5_000L))
        tracker.onTick(PlaybackStatsClockSample(7_000L, baseWall + 7_000L))

        tracker.openVideo("smA", 60_000L, PlaybackStatsClockSample(7_000L, baseWall + 7_000L))
        tracker.onPlayingChanged(true, PlaybackStatsClockSample(7_000L, baseWall + 7_000L))
        tracker.onTick(PlaybackStatsClockSample(12_000L, baseWall + 12_000L))

        tracker.openVideo("smA", 60_000L, PlaybackStatsClockSample(12_000L, baseWall + 12_000L))
        tracker.onPlayingChanged(true, PlaybackStatsClockSample(12_000L, baseWall + 12_000L))
        tracker.onTick(PlaybackStatsClockSample(17_000L, baseWall + 17_000L))

        val deltas = tracker.drainPendingDeltas()
        assertEquals(
            listOf(
                PlaybackStatsDelta(LocalDate.of(2026, 12, 22), "smA", 15_000L, 3, hour = 12),
                PlaybackStatsDelta(LocalDate.of(2026, 12, 22), "smB", 2_000L, 0, hour = 12),
            ),
            deltas,
        )
    }

    @Test
    fun `動画ID不明時は記録せず直前のIDを流用しない`() {
        val tracker = tracker()
        val baseWall = epochMs(2026, 12, 22, 12, 0, 0)
        tracker.openVideo("smPrev", 60_000L, PlaybackStatsClockSample(0L, baseWall))
        tracker.onPlayingChanged(true, PlaybackStatsClockSample(0L, baseWall))
        tracker.openVideo("  ", 60_000L, PlaybackStatsClockSample(3_000L, baseWall + 3_000L))
        tracker.onPlayingChanged(true, PlaybackStatsClockSample(3_000L, baseWall + 3_000L))
        tracker.onTick(PlaybackStatsClockSample(10_000L, baseWall + 10_000L))
        tracker.onEnded(PlaybackStatsClockSample(11_000L, baseWall + 11_000L))

        val deltas = tracker.drainPendingDeltas()
        assertEquals(
            listOf(PlaybackStatsDelta(LocalDate.of(2026, 12, 22), "smPrev", 3_000L, 0, hour = 12)),
            deltas,
        )
    }

    @Test
    fun `日付境界で時間を分割し再生回数は条件成立日に付与する`() {
        val tracker = tracker()
        val startWall = epochMs(2026, 12, 22, 23, 59, 57)
        tracker.openVideo("smNextDay", 60_000L, PlaybackStatsClockSample(0L, startWall))
        tracker.onPlayingChanged(true, PlaybackStatsClockSample(0L, startWall))
        tracker.onTick(PlaybackStatsClockSample(5_000L, startWall + 5_000L))
        tracker.closeSession(PlaybackStatsClockSample(5_000L, startWall + 5_000L))

        val nextDayDeltas = tracker.drainPendingDeltas()
        assertEquals(
            listOf(
                PlaybackStatsDelta(LocalDate.of(2026, 12, 22), "smNextDay", 3_000L, 0, hour = 23),
                PlaybackStatsDelta(LocalDate.of(2026, 12, 23), "smNextDay", 2_000L, 1, hour = 0),
            ),
            nextDayDeltas,
        )

        val sameDayWall = epochMs(2026, 12, 22, 23, 59, 54)
        tracker.openVideo("smPrevDay", 60_000L, PlaybackStatsClockSample(10_000L, sameDayWall))
        tracker.onPlayingChanged(true, PlaybackStatsClockSample(10_000L, sameDayWall))
        tracker.onTick(PlaybackStatsClockSample(20_000L, sameDayWall + 10_000L))

        val prevDayDeltas = tracker.drainPendingDeltas()
        assertEquals(
            listOf(
                PlaybackStatsDelta(LocalDate.of(2026, 12, 22), "smPrevDay", 6_000L, 1, hour = 23),
                PlaybackStatsDelta(LocalDate.of(2026, 12, 23), "smPrevDay", 4_000L, 0, hour = 0),
            ),
            prevDayDeltas,
        )
    }

    @Test
    fun `壁時計の急変や単調時計の逆行で経過時間を増減させない`() {
        val tracker = tracker()
        val baseWall = epochMs(2026, 12, 22, 12, 0, 0)
        tracker.openVideo("smClock", 60_000L, PlaybackStatsClockSample(0L, baseWall))
        tracker.onPlayingChanged(true, PlaybackStatsClockSample(0L, baseWall))
        // 壁時計が 1 日進んでも実経過は 5 秒のみ
        tracker.onTick(PlaybackStatsClockSample(5_000L, baseWall + 86_405_000L))
        // 壁時計が 2 日戻っても実経過は 2 秒のみ
        tracker.onTick(PlaybackStatsClockSample(7_000L, baseWall - 86_400_000L))
        // 単調時計の逆行は無視する
        tracker.onTick(PlaybackStatsClockSample(6_000L, baseWall - 86_399_000L))

        val deltas = tracker.drainPendingDeltas()
        assertEquals(7_000L, deltas.sumOf { it.watchDurationMs })
        assertEquals(1, deltas.sumOf { it.playCount })
    }

    @Test
    fun `未保存差分の取り出しと保存失敗時の復元で欠損しない`() {
        val tracker = tracker()
        val baseWall = epochMs(2026, 12, 22, 12, 0, 0)
        tracker.openVideo("smRetry", 60_000L, PlaybackStatsClockSample(0L, baseWall))
        tracker.onPlayingChanged(true, PlaybackStatsClockSample(0L, baseWall))
        val first = tracker.drainPendingDeltas(PlaybackStatsClockSample(4_000L, baseWall + 4_000L))
        assertTrue(tracker.drainPendingDeltas().isEmpty())

        tracker.onTick(PlaybackStatsClockSample(7_000L, baseWall + 7_000L))
        tracker.restorePendingDeltas(first)

        assertEquals(
            listOf(PlaybackStatsDelta(LocalDate.of(2026, 12, 22), "smRetry", 7_000L, 1, hour = 12)),
            tracker.drainPendingDeltas(),
        )
    }

    @Test
    fun `累計5秒の到達時刻が午前0時ちょうどの場合は再生回数を翌日に計上する`() {
        val tracker = tracker()
        val startWall = epochMs(2026, 12, 22, 23, 59, 55)
        tracker.openVideo("smMidnight", 60_000L, PlaybackStatsClockSample(0L, startWall))
        tracker.onPlayingChanged(true, PlaybackStatsClockSample(0L, startWall))
        tracker.onTick(PlaybackStatsClockSample(5_000L, startWall + 5_000L))
        tracker.closeSession(PlaybackStatsClockSample(5_000L, startWall + 5_000L))

        val deltas = tracker.drainPendingDeltas()
        assertEquals(
            listOf(
                PlaybackStatsDelta(LocalDate.of(2026, 12, 22), "smMidnight", 5_000L, 0, hour = 23),
                PlaybackStatsDelta(LocalDate.of(2026, 12, 23), "smMidnight", 0L, 1, hour = 0),
            ),
            deltas,
        )
    }

    @Test
    fun `同一日の1時間境界で視聴時間を分割し再生回数は成立時間帯へ計上する`() {
        val tracker = tracker()
        val startWall = epochMs(2026, 12, 22, 13, 59, 57)
        tracker.openVideo("smHour", 60_000L, PlaybackStatsClockSample(0L, startWall))
        tracker.onPlayingChanged(true, PlaybackStatsClockSample(0L, startWall))
        tracker.onTick(PlaybackStatsClockSample(5_000L, startWall + 5_000L))
        tracker.closeSession(PlaybackStatsClockSample(5_000L, startWall + 5_000L))
        assertEquals(
            listOf(
                PlaybackStatsDelta(LocalDate.of(2026, 12, 22), "smHour", 3_000L, 0, hour = 13),
                PlaybackStatsDelta(LocalDate.of(2026, 12, 22), "smHour", 2_000L, 1, hour = 14),
            ),
            tracker.drainPendingDeltas(),
        )

        val exactStart = epochMs(2026, 12, 22, 13, 59, 55)
        tracker.openVideo("smHourExact", 60_000L, PlaybackStatsClockSample(10_000L, exactStart))
        tracker.onPlayingChanged(true, PlaybackStatsClockSample(10_000L, exactStart))
        tracker.onTick(PlaybackStatsClockSample(15_000L, exactStart + 5_000L))
        tracker.closeSession(PlaybackStatsClockSample(15_000L, exactStart + 5_000L))
        assertEquals(
            listOf(
                PlaybackStatsDelta(LocalDate.of(2026, 12, 22), "smHourExact", 5_000L, 0, hour = 13),
                PlaybackStatsDelta(LocalDate.of(2026, 12, 22), "smHourExact", 0L, 1, hour = 14),
            ),
            tracker.drainPendingDeltas(),
        )
    }

    @Test
    fun `複数時間にまたがる視聴とサマータイム切替でも負値や重複なく分割する`() {
        val tracker = tracker()
        val startWall = epochMs(2026, 12, 22, 10, 30, 0)
        val totalMs = 2L * 3_600_000L
        tracker.openVideo("smSpan", totalMs, PlaybackStatsClockSample(0L, startWall))
        tracker.onPlayingChanged(true, PlaybackStatsClockSample(0L, startWall))
        tracker.onTick(PlaybackStatsClockSample(totalMs, startWall + totalMs))
        assertEquals(
            listOf(
                PlaybackStatsDelta(LocalDate.of(2026, 12, 22), "smSpan", 1_800_000L, 1, hour = 10),
                PlaybackStatsDelta(LocalDate.of(2026, 12, 22), "smSpan", 3_600_000L, 0, hour = 11),
                PlaybackStatsDelta(LocalDate.of(2026, 12, 22), "smSpan", 1_800_000L, 0, hour = 12),
            ),
            tracker.drainPendingDeltas(),
        )

        val ny = ZoneId.of("America/New_York")
        val dstTracker = PlaybackStatsTracker(zoneIdProvider = { ny })
        // 夏時間開始: 01:59:55 EST -> +10s -> 03:00:05 EDT
        val springStart = LocalDateTime.of(2026, 3, 8, 1, 59, 55).atZone(ny).toInstant().toEpochMilli()
        dstTracker.openVideo("smSpring", 60_000L, PlaybackStatsClockSample(0L, springStart))
        dstTracker.onPlayingChanged(true, PlaybackStatsClockSample(0L, springStart))
        dstTracker.onTick(PlaybackStatsClockSample(10_000L, springStart + 10_000L))
        dstTracker.closeSession(PlaybackStatsClockSample(10_000L, springStart + 10_000L))
        assertEquals(
            listOf(
                PlaybackStatsDelta(LocalDate.of(2026, 3, 8), "smSpring", 5_000L, 0, hour = 1),
                PlaybackStatsDelta(LocalDate.of(2026, 3, 8), "smSpring", 5_000L, 1, hour = 3),
            ),
            dstTracker.drainPendingDeltas(),
        )

        // 夏時間終了: 01:59:55 EDT -> +10s -> 01:00:05 EST
        val fallStart = LocalDateTime.of(2026, 11, 1, 1, 59, 55).atZone(ny).toInstant().toEpochMilli() - 3_600_000L
        dstTracker.openVideo("smFall", 60_000L, PlaybackStatsClockSample(20_000L, fallStart))
        dstTracker.onPlayingChanged(true, PlaybackStatsClockSample(20_000L, fallStart))
        dstTracker.onTick(PlaybackStatsClockSample(30_000L, fallStart + 10_000L))
        dstTracker.closeSession(PlaybackStatsClockSample(30_000L, fallStart + 10_000L))
        val fallDeltas = dstTracker.drainPendingDeltas()
        assertEquals(10_000L, fallDeltas.sumOf { it.watchDurationMs })
        assertEquals(1, fallDeltas.sumOf { it.playCount })
        assertTrue(fallDeltas.all { it.watchDurationMs >= 0L })
    }
}
