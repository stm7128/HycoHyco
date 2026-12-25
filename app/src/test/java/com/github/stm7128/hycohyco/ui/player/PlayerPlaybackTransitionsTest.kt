package com.github.stm7128.hycohyco.ui.player

import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.player.SleepTimerMode
import com.github.stm7128.hycohyco.player.model.PlaybackState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerPlaybackTransitionsTest {

    private fun summary(id: String, title: String) = VideoSummary(
        contentId = id,
        title = title,
        viewCounter = 0,
        commentCounter = 0,
        likeCounter = 0,
        mylistCounter = 0,
        lengthSeconds = 60,
        thumbnailUrl = "",
        startTime = "",
        ownerName = "投稿者",
    )

    @Test
    fun `単発再生時は自動生成キューとプレイリストを解除し手動キューは保持する`() {
        val autoCleared = resolveQueueOnPlaybackStart(
            currentQueue = listOf("sm1", "sm2"),
            currentOrigin = PlaybackQueueOrigin.COLLECTION_AUTO,
            currentSummaries = mapOf("sm1" to summary("sm1", "動画1")),
            queueMode = PlaybackStartQueueMode.CLEAR_AUTO_AND_PLAYLIST,
        )
        assertTrue(autoCleared.clearedExistingQueue)
        assertTrue(autoCleared.playbackQueue.isEmpty())
        assertEquals(PlaybackQueueOrigin.NONE, autoCleared.queueOrigin)
        assertTrue(autoCleared.queueVideoSummaries.isEmpty())

        val playlistCleared = resolveQueueOnPlaybackStart(
            currentQueue = listOf("sm1", "sm2"),
            currentOrigin = PlaybackQueueOrigin.PLAYLIST,
            currentSummaries = emptyMap(),
            queueMode = PlaybackStartQueueMode.CLEAR_AUTO_AND_PLAYLIST,
        )
        assertTrue(playlistCleared.clearedExistingQueue)

        val manualKept = resolveQueueOnPlaybackStart(
            currentQueue = listOf("sm1", "sm2"),
            currentOrigin = PlaybackQueueOrigin.MANUAL,
            currentSummaries = mapOf("sm1" to summary("sm1", "動画1")),
            queueMode = PlaybackStartQueueMode.CLEAR_AUTO_AND_PLAYLIST,
        )
        assertFalse(manualKept.clearedExistingQueue)
        assertEquals(listOf("sm1", "sm2"), manualKept.playbackQueue)
        assertEquals(PlaybackQueueOrigin.MANUAL, manualKept.queueOrigin)
    }

    @Test
    fun `再試行や画質切替用のKEEP_EXISTINGとCLEAR_ALLが正しく分岐する`() {
        val kept = resolveQueueOnPlaybackStart(
            currentQueue = listOf("sm1", "sm2"),
            currentOrigin = PlaybackQueueOrigin.COLLECTION_AUTO,
            currentSummaries = mapOf("sm1" to summary("sm1", "動画1")),
            queueMode = PlaybackStartQueueMode.KEEP_EXISTING,
        )
        assertFalse(kept.clearedExistingQueue)
        assertEquals(listOf("sm1", "sm2"), kept.playbackQueue)

        val forceCleared = resolveQueueOnPlaybackStart(
            currentQueue = listOf("sm1", "sm2"),
            currentOrigin = PlaybackQueueOrigin.MANUAL,
            currentSummaries = mapOf("sm1" to summary("sm1", "動画1")),
            queueMode = PlaybackStartQueueMode.CLEAR_ALL,
        )
        assertTrue(forceCleared.clearedExistingQueue)
        assertTrue(forceCleared.playbackQueue.isEmpty())
        assertEquals(PlaybackQueueOrigin.NONE, forceCleared.queueOrigin)
    }

    @Test
    fun `動画終了時の遷移優先順位がスリープタイマー・リピート・キュー・シリーズで厳密に動作する`() {
        // 1. スリープタイマー発火済み（OFFへ戻った後）でも他より優先して停止。
        assertEquals(
            PlaybackEndAction.STOP_BY_SLEEP_TIMER,
            resolvePlaybackEndAction(
                sleepTimerStoppedPlayback = true,
                sleepTimerMode = SleepTimerMode.OFF,
                isRepeatOne = true,
                playbackQueue = listOf("sm1", "sm2"),
                queueOrigin = PlaybackQueueOrigin.MANUAL,
                currentVideoId = "sm1",
                isAutoplayEnabled = true,
                hasSeriesNext = true,
            ),
        )

        // 2. リピート優先。
        assertEquals(
            PlaybackEndAction.REPEAT_CURRENT,
            resolvePlaybackEndAction(
                sleepTimerStoppedPlayback = false,
                sleepTimerMode = SleepTimerMode.OFF,
                isRepeatOne = true,
                playbackQueue = listOf("sm1", "sm2"),
                queueOrigin = PlaybackQueueOrigin.COLLECTION_AUTO,
                currentVideoId = "sm1",
                isAutoplayEnabled = true,
                hasSeriesNext = true,
            ),
        )

        // 3a. COLLECTION_AUTO は自動再生 OFF なら停止、ON なら次動画。
        assertEquals(
            PlaybackEndAction.STOP_AT_END,
            resolvePlaybackEndAction(
                sleepTimerStoppedPlayback = false,
                sleepTimerMode = SleepTimerMode.OFF,
                isRepeatOne = false,
                playbackQueue = listOf("sm1", "sm2"),
                queueOrigin = PlaybackQueueOrigin.COLLECTION_AUTO,
                currentVideoId = "sm1",
                isAutoplayEnabled = false,
                hasSeriesNext = true,
            ),
        )
        assertEquals(
            PlaybackEndAction.PLAY_NEXT_IN_QUEUE,
            resolvePlaybackEndAction(
                sleepTimerStoppedPlayback = false,
                sleepTimerMode = SleepTimerMode.OFF,
                isRepeatOne = false,
                playbackQueue = listOf("sm1", "sm2"),
                queueOrigin = PlaybackQueueOrigin.COLLECTION_AUTO,
                currentVideoId = "sm1",
                isAutoplayEnabled = true,
                hasSeriesNext = true,
            ),
        )

        // 3b. MANUAL / PLAYLIST は自動再生 OFF でも次動画へ進む。
        assertEquals(
            PlaybackEndAction.PLAY_NEXT_IN_QUEUE,
            resolvePlaybackEndAction(
                sleepTimerStoppedPlayback = false,
                sleepTimerMode = SleepTimerMode.OFF,
                isRepeatOne = false,
                playbackQueue = listOf("sm1", "sm2"),
                queueOrigin = PlaybackQueueOrigin.MANUAL,
                currentVideoId = "sm1",
                isAutoplayEnabled = false,
                hasSeriesNext = false,
            ),
        )

        // 3c. キュー末尾到達時はシリーズ次枠があっても勝手に進まず停止する。
        assertEquals(
            PlaybackEndAction.STOP_AT_END,
            resolvePlaybackEndAction(
                sleepTimerStoppedPlayback = false,
                sleepTimerMode = SleepTimerMode.OFF,
                isRepeatOne = false,
                playbackQueue = listOf("sm1", "sm2"),
                queueOrigin = PlaybackQueueOrigin.COLLECTION_AUTO,
                currentVideoId = "sm2",
                isAutoplayEnabled = true,
                hasSeriesNext = true,
            ),
        )

        // 4. 手動キューが残っていても現在動画がキュー外ならシリーズ自動再生へ進める。
        assertEquals(
            PlaybackEndAction.START_SERIES_COUNTDOWN,
            resolvePlaybackEndAction(
                sleepTimerStoppedPlayback = false,
                sleepTimerMode = SleepTimerMode.OFF,
                isRepeatOne = false,
                playbackQueue = listOf("sm1", "sm2"),
                queueOrigin = PlaybackQueueOrigin.MANUAL,
                currentVideoId = "sm99",
                isAutoplayEnabled = true,
                hasSeriesNext = true,
            ),
        )
    }

    @Test
    fun `遅延到着した旧世代のキューメタデータ取得結果は無視される`() {
        val currentState = PlayerUiState(
            playbackQueue = listOf("sm20"),
            queueOrigin = PlaybackQueueOrigin.COLLECTION_AUTO,
            queueVideoSummaries = mapOf("sm20" to summary("sm20", "新キュー動画")),
        )
        val staleResult = mergeQueueSummariesIfGenerationMatches(
            state = currentState,
            requestGeneration = 1L,
            currentGeneration = 2L,
            fetchedMap = mapOf("sm20" to summary("sm20", "旧取得の上書き")),
        )
        assertEquals("新キュー動画", staleResult.queueVideoSummaries["sm20"]?.title)

        val validResult = mergeQueueSummariesIfGenerationMatches(
            state = currentState,
            requestGeneration = 2L,
            currentGeneration = 2L,
            fetchedMap = mapOf("sm20" to summary("sm20", "最新取得")),
        )
        assertEquals("最新取得", validResult.queueVideoSummaries["sm20"]?.title)
    }

    @Test
    fun `再生中の位置更新のみではuiStateを更新せず遷移や動画長変化では更新する`() {
        val playingStart = PlaybackState.Ready(
            isPlaying = true,
            currentPositionMs = 1_000L,
            durationMs = 60_000L,
            bufferedPositionMs = 10_000L,
        )
        val playingAdvanced = playingStart.copy(
            currentPositionMs = 1_200L,
            bufferedPositionMs = 12_000L,
        )
        assertFalse(shouldUpdateUiPlaybackState(playingStart, playingAdvanced))

        assertTrue(
            shouldUpdateUiPlaybackState(
                playingStart,
                playingStart.copy(durationMs = 61_000L),
            )
        )
        assertTrue(
            shouldUpdateUiPlaybackState(
                playingStart,
                playingStart.copy(isPlaying = false),
            )
        )
        assertTrue(shouldUpdateUiPlaybackState(playingStart, PlaybackState.Ended))
        assertTrue(shouldUpdateUiPlaybackState(PlaybackState.Idle, PlaybackState.Buffering()))

        val bufferingStart = PlaybackState.Buffering(
            currentPositionMs = 500L,
            durationMs = 60_000L,
            playWhenReady = true,
        )
        assertFalse(
            shouldUpdateUiPlaybackState(
                bufferingStart,
                bufferingStart.copy(currentPositionMs = 700L),
            )
        )
        assertTrue(
            shouldUpdateUiPlaybackState(
                bufferingStart,
                bufferingStart.copy(playWhenReady = false),
            )
        )
        assertTrue(
            shouldUpdateUiPlaybackState(
                PlaybackState.Error("失敗1"),
                PlaybackState.Error("失敗2"),
            )
        )
    }
}
