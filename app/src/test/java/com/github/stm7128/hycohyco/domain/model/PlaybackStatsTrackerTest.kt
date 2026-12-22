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
            listOf(PlaybackStatsDelta(LocalDate.of(2026, 12, 22), "sm1", 10_000L, 1)),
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
            listOf(PlaybackStatsDelta(LocalDate.of(2026, 12, 22), "sm2", 2_000L, 0)),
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
            listOf(PlaybackStatsDelta(LocalDate.of(2026, 12, 22), "sm3", 15_000L, 1)),
            deltas,
        )
    }

    @Test
    fun `5秒未満の動画は先頭から自然終了で1回加算する`() {
        val tracker = tracker()
        val baseWall = epochMs(2026, 12, 22, 12, 0, 0)
        tracker.openVideo("smShort", durationMs = 3_000L, sample = PlaybackStatsClockSample(0L, baseWall))
        tracker.onPlayingChanged(true, PlaybackStatsClockSample(0L, baseWall))
        tracker.onEnded(PlaybackStatsClockSample(3_000L, baseWall + 3_000L))

        val deltas = tracker.drainPendingDeltas()
        assertEquals(
            listOf(PlaybackStatsDelta(LocalDate.of(2026, 12, 22), "smShort", 3_000L, 1)),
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
            listOf(PlaybackStatsDelta(LocalDate.of(2026, 12, 22), "smLoop", 6_000L, 1)),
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
                PlaybackStatsDelta(LocalDate.of(2026, 12, 22), "smSeek", 300L, 0),
                PlaybackStatsDelta(LocalDate.of(2026, 12, 22), "smMid", 1_000L, 0),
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
            listOf(PlaybackStatsDelta(LocalDate.of(2026, 12, 22), "sm5s", 2_000L, 0)),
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
            listOf(PlaybackStatsDelta(LocalDate.of(2026, 12, 22), "smLate", 3_500L, 1)),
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
                PlaybackStatsDelta(LocalDate.of(2026, 12, 22), "smA", 15_000L, 3),
                PlaybackStatsDelta(LocalDate.of(2026, 12, 22), "smB", 2_000L, 0),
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
            listOf(PlaybackStatsDelta(LocalDate.of(2026, 12, 22), "smPrev", 3_000L, 0)),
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
                PlaybackStatsDelta(LocalDate.of(2026, 12, 22), "smNextDay", 3_000L, 0),
                PlaybackStatsDelta(LocalDate.of(2026, 12, 23), "smNextDay", 2_000L, 1),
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
                PlaybackStatsDelta(LocalDate.of(2026, 12, 22), "smPrevDay", 6_000L, 1),
                PlaybackStatsDelta(LocalDate.of(2026, 12, 23), "smPrevDay", 4_000L, 0),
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
            listOf(PlaybackStatsDelta(LocalDate.of(2026, 12, 22), "smRetry", 7_000L, 1)),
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
                PlaybackStatsDelta(LocalDate.of(2026, 12, 22), "smMidnight", 5_000L, 0),
                PlaybackStatsDelta(LocalDate.of(2026, 12, 23), "smMidnight", 0L, 1),
            ),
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
                PlaybackStatsDelta(LocalDate.of(2026, 12, 22), "smTinySeek", 20L, 0),
                PlaybackStatsDelta(LocalDate.of(2026, 12, 22), "smTinyStart", 50L, 0),
                PlaybackStatsDelta(LocalDate.of(2026, 12, 22), "smTinyFull", 200L, 1),
            ),
            deltas,
        )
    }
}
