package com.github.stm7128.hycohyco.ui.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.domain.model.DarkThemeConfig
import com.github.stm7128.hycohyco.domain.model.ThemeSettings
import com.github.stm7128.hycohyco.domain.model.VideoDetail
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoOverlayHost
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * [PlaybackQueueSheet] の HyperOS / Material You 両テーマにおける描画・編集操作統合テスト。
 */
class PlaybackQueueSheetTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun sampleDetail(id: String, title: String) = VideoDetail(
        id = id,
        title = title,
        description = "",
        durationSeconds = 120L,
        thumbnailUrl = "",
        viewCount = 100L,
        commentCount = 10L,
        mylistCount = 2L,
        likeCount = 5L,
        ownerName = "投稿者テスト",
    )

    private fun sampleSummary(id: String, title: String) = VideoSummary(
        contentId = id,
        title = title,
        viewCounter = 100,
        commentCounter = 10,
        likeCounter = 5,
        mylistCounter = 2,
        lengthSeconds = 95,
        thumbnailUrl = "",
        startTime = "",
        ownerName = "投稿者名",
    )

    @Test
    fun hyperOsSheetDisplaysQueueItemsAndDispatchesSkipAndClear() {
        var skippedNext = false
        var cleared = false
        var clickedPlayId = ""

        val uiState = PlayerUiState(
            isQueueSheetVisible = true,
            videoDetail = sampleDetail("sm1", "1本目の動画"),
            playbackQueue = listOf("sm1", "sm2"),
            queueVideoSummaries = mapOf(
                "sm1" to sampleSummary("sm1", "1本目の動画"),
                "sm2" to sampleSummary("sm2", "2本目の動画"),
            ),
        )

        composeRule.setContent {
            HycoTheme(ThemeSettings(themeMode = AppThemeMode.HYPER_OS, darkThemeConfig = DarkThemeConfig.LIGHT)) {
                HycoOverlayHost {
                    PlaybackQueueSheet(
                        uiState = uiState,
                        queueActions = PlayerQueueActions(
                            onPlayQueueItem = { clickedPlayId = it },
                            onPlayNextInQueue = { skippedNext = true },
                            onClearQueue = { cleared = true },
                        ),
                    )
                }
            }
        }

        composeRule.onNodeWithText("再生キュー").assertIsDisplayed()
        composeRule.onNodeWithText("1 / 2 本目 ・ 残り 1 本").assertIsDisplayed()
        composeRule.onNodeWithText("1本目の動画").assertIsDisplayed()
        composeRule.onNodeWithText("2本目の動画").assertIsDisplayed()
        composeRule.onNodeWithText("前の動画").assertIsNotEnabled()

        composeRule.onNodeWithText("次の動画").performClick()
        assertTrue(skippedNext)

        composeRule.onNodeWithText("2本目の動画").performClick()
        assertEquals("sm2", clickedPlayId)

        composeRule.onNodeWithText("クリア").performClick()
        assertTrue(cleared)
    }

    @Test
    fun materialYouSheetShowsEmptyStateAndHandlesRowReorderDelete() {
        var moved = Pair(-1, -1)
        var removedIndex = -1
        var isEmptyMode by mutableStateOf(false)

        val listState = PlayerUiState(
            isQueueSheetVisible = true,
            videoDetail = sampleDetail("sm1", "再生中"),
            playbackQueue = listOf("sm1", "sm2"),
            queueVideoSummaries = mapOf(
                "sm1" to sampleSummary("sm1", "再生中"),
                "sm2" to sampleSummary("sm2", "待機動画"),
            ),
        )

        composeRule.setContent {
            HycoTheme(ThemeSettings(themeMode = AppThemeMode.MATERIAL_YOU, darkThemeConfig = DarkThemeConfig.DARK)) {
                HycoOverlayHost {
                    PlaybackQueueSheet(
                        uiState = if (isEmptyMode) PlayerUiState(isQueueSheetVisible = true) else listState,
                        queueActions = PlayerQueueActions(
                            onMoveQueueItem = { from, to -> moved = from to to },
                            onRemoveQueueItem = { removedIndex = it },
                        ),
                    )
                }
            }
        }

        composeRule.onNodeWithContentDescription("キューから削除").performClick()
        assertEquals(1, removedIndex)

        composeRule.onAllNodes(androidx.compose.ui.test.hasContentDescription("上へ移動"))[1].performClick()
        assertEquals(1 to 0, moved)

        composeRule.runOnIdle { isEmptyMode = true }
        composeRule.onNodeWithText("再生キューは空です").assertIsDisplayed()
    }
}
