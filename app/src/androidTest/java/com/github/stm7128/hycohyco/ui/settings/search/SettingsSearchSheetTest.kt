package com.github.stm7128.hycohyco.ui.settings.search

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.domain.model.DarkThemeConfig
import com.github.stm7128.hycohyco.domain.model.ThemeSettings
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoOverlayHost
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoScaffold
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * [SettingsSearchSheet] の両テーマ表示・入力絞り込み・消去・0件表示・閉鎖要求IDトークン束縛・通常閉鎖後再表示テスト（AndroidTest、端末未実行）。
 */
class SettingsSearchSheetTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun testContext(themeMode: AppThemeMode) = SettingsAvailabilityContext(
        themeMode = themeMode,
        darkThemeConfig = DarkThemeConfig.DARK,
        sdkInt = 34,
        isLoggedIn = true,
        isWatchHistorySyncReady = true,
        isAutoUpdateCheckEnabled = true,
    )

    @Test
    fun hyperOsSheetFiltersClearsAndBindsDismissRequestId() {
        verifySheetFlow(AppThemeMode.HYPER_OS)
    }

    @Test
    fun materialYouSheetFiltersClearsAndBindsDismissRequestId() {
        verifySheetFlow(AppThemeMode.MATERIAL_YOU)
    }

    private fun verifySheetFlow(themeMode: AppThemeMode) {
        lateinit var holder: SettingsSearchStateHolder
        val selectedTargets = mutableListOf<SettingsSearchTarget>()
        val finishedRequestIds = mutableListOf<Long>()
        var clearCalls = 0
        var dismissCalls = 0

        composeRule.setContent {
            holder = remember {
                SettingsSearchStateHolder(initialContext = testContext(themeMode)).apply {
                    openSheet()
                }
            }
            val uiState by holder.uiState.collectAsState()
            HycoTheme(ThemeSettings(themeMode = themeMode, darkThemeConfig = DarkThemeConfig.DARK)) {
                HycoOverlayHost {
                    HycoScaffold {
                        SettingsSearchSheet(
                            uiState = uiState,
                            onQueryChange = holder::updateQuery,
                            onClearQuery = {
                                clearCalls++
                                holder.clearQuery()
                            },
                            onSelectTarget = { target ->
                                selectedTargets.add(target)
                                holder.selectTarget(target)
                            },
                            onDismissRequest = {
                                dismissCalls++
                                holder.dismissSheet()
                            },
                            onDismissFinished = { reqId ->
                                finishedRequestIds.add(reqId)
                                holder.onSheetDismissFinished(reqId)
                            },
                        )
                    }
                }
            }
        }

        // 未入力時はカテゴリ一覧を表示する
        composeRule.onNodeWithText("設定を検索").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_search_category_ACCOUNT").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_search_category_THEME").assertIsDisplayed()

        // 0件表示と消去ボタン（陽性対照として clearCalls 増加も確認）
        composeRule.onNodeWithTag("settings_search_input").performTextInput("ありえない設定XYZ")
        composeRule.onNodeWithTag("settings_search_empty").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_search_empty_clear").performClick()
        assertEquals(1, clearCalls)
        assertTrue(holder.uiState.value.isSheetVisible)
        assertEquals("", holder.uiState.value.query)

        // 入力欄クリアボタン
        composeRule.onNodeWithTag("settings_search_input").performTextInput("小窓")
        composeRule.onNodeWithTag("settings_search_result_item:AUTO_ENTER_PIP").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_search_clear").performClick()
        assertEquals(2, clearCalls)

        // 結果選択時は onSelectTarget と束縛済み requestId の onDismissFinished のみ実行される
        val expectedRequestId = holder.uiState.value.requestId
        composeRule.onNodeWithTag("settings_search_input").performTextInput("小窓")
        composeRule.onNodeWithTag("settings_search_result_item:AUTO_ENTER_PIP").performClick()

        composeRule.waitUntil(timeoutMillis = 5_000L) {
            finishedRequestIds.isNotEmpty()
        }
        assertFalse(holder.uiState.value.isSheetVisible)
        assertEquals(listOf(SettingsSearchTarget.Item(SettingId.AUTO_ENTER_PIP)), selectedTargets)
        assertEquals(listOf(expectedRequestId), finishedRequestIds)
        assertEquals(0, dismissCalls)
        assertNull(holder.uiState.value.closingRequestId)
    }

    @Test
    fun normalDismissAndReopenBindsDistinctRequestIds() {
        lateinit var holder: SettingsSearchStateHolder
        val finishedRequestIds = mutableListOf<Long>()
        var dismissCalls = 0

        composeRule.setContent {
            holder = remember {
                SettingsSearchStateHolder(initialContext = testContext(AppThemeMode.HYPER_OS)).apply {
                    openSheet()
                }
            }
            val uiState by holder.uiState.collectAsState()
            HycoTheme(ThemeSettings(themeMode = AppThemeMode.HYPER_OS, darkThemeConfig = DarkThemeConfig.DARK)) {
                HycoOverlayHost {
                    HycoScaffold {
                        SettingsSearchSheet(
                            uiState = uiState,
                            onQueryChange = holder::updateQuery,
                            onClearQuery = holder::clearQuery,
                            onSelectTarget = holder::selectTarget,
                            onDismissRequest = {
                                dismissCalls++
                                holder.dismissSheet()
                            },
                            onDismissFinished = { reqId ->
                                finishedRequestIds.add(reqId)
                                holder.onSheetDismissFinished(reqId)
                            },
                        )
                    }
                }
            }
        }

        // 要求Aの通常閉鎖（移動予約なし）
        val reqA = holder.uiState.value.requestId
        composeRule.runOnIdle { holder.dismissSheet() }
        composeRule.waitUntil(timeoutMillis = 5_000L) { finishedRequestIds.size == 1 }
        assertEquals(listOf(reqA), finishedRequestIds)
        assertNull(holder.uiState.value.activeScrollRequest)
        assertNull(holder.uiState.value.closingRequestId)

        // 再オープンして要求Bを通常閉鎖すると、別IDが1回ずつ通知される
        composeRule.runOnIdle { holder.openSheet() }
        composeRule.waitForIdle()
        val reqB = holder.uiState.value.requestId
        assertTrue(reqB > reqA)
        composeRule.runOnIdle { holder.dismissSheet() }
        composeRule.waitUntil(timeoutMillis = 5_000L) { finishedRequestIds.size == 2 }
        assertEquals(listOf(reqA, reqB), finishedRequestIds)
        assertEquals(0, dismissCalls)
        assertNull(holder.uiState.value.closingRequestId)
    }

    @Test
    fun hyperOsSequentialInputClearsAndResetsOnReopen() {
        lateinit var holder: SettingsSearchStateHolder
        val finishedRequestIds = mutableListOf<Long>()

        composeRule.setContent {
            holder = remember {
                SettingsSearchStateHolder(initialContext = testContext(AppThemeMode.HYPER_OS)).apply {
                    openSheet()
                }
            }
            val uiState by holder.uiState.collectAsState()
            HycoTheme(ThemeSettings(themeMode = AppThemeMode.HYPER_OS, darkThemeConfig = DarkThemeConfig.DARK)) {
                HycoOverlayHost {
                    HycoScaffold {
                        SettingsSearchSheet(
                            uiState = uiState,
                            onQueryChange = holder::updateQuery,
                            onClearQuery = holder::clearQuery,
                            onSelectTarget = holder::selectTarget,
                            onDismissRequest = holder::dismissSheet,
                            onDismissFinished = { reqId ->
                                finishedRequestIds.add(reqId)
                                holder.onSheetDismissFinished(reqId)
                            },
                        )
                    }
                }
            }
        }

        val inputNode = composeRule.onNodeWithTag("settings_search_input")
        listOf("a", "b", "c", "d").forEach { ch ->
            inputNode.performTextInput(ch)
        }
        assertEquals("abcd", holder.uiState.value.query)
        inputNode.assertTextContains("abcd")

        // クリアボタン押下後に再入力しても古い文字が残らないこと
        composeRule.onNodeWithTag("settings_search_clear").performClick()
        assertEquals("", holder.uiState.value.query)
        inputNode.performTextInput("z")
        assertEquals("z", holder.uiState.value.query)
        inputNode.assertTextContains("z")

        // 通常閉鎖完了後に再オープンすると入力欄が空へリセットされていること
        composeRule.runOnIdle { holder.dismissSheet() }
        composeRule.waitUntil(timeoutMillis = 5_000L) { finishedRequestIds.size == 1 }
        composeRule.runOnIdle { holder.openSheet() }
        composeRule.waitForIdle()
        assertEquals("", holder.uiState.value.query)
        inputNode.performTextInput("x")
        assertEquals("x", holder.uiState.value.query)
        inputNode.assertTextContains("x")
    }
}
