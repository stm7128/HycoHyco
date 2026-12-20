package com.github.stm7128.hycohyco.ui.settings.search

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertIsDisplayed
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
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * [SettingsSearchSheet] の両テーマ表示・入力絞り込み・クリア・0件表示・選択コールバックテスト。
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
    fun hyperOsSheetShowsCategoriesFiltersClearAndEmptyState() {
        verifySheetFlow(AppThemeMode.HYPER_OS)
    }

    @Test
    fun materialYouSheetShowsCategoriesFiltersClearAndEmptyState() {
        verifySheetFlow(AppThemeMode.MATERIAL_YOU)
    }

    private fun verifySheetFlow(themeMode: AppThemeMode) {
        lateinit var holder: SettingsSearchStateHolder
        var actionInvocationCount = 0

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
                            onClearQuery = holder::clearQuery,
                            onSelectTarget = holder::selectTarget,
                            onDismissRequest = holder::dismissSheet,
                            onDismissFinished = holder::onSheetDismissFinished,
                        )
                    }
                }
            }
        }

        // 未入力時はカテゴリ一覧を表示する
        composeRule.onNodeWithText("設定を検索").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_search_category_ACCOUNT").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_search_category_THEME").assertIsDisplayed()

        // 0件表示と消去ボタン
        composeRule.onNodeWithTag("settings_search_input").performTextInput("ありえない設定XYZ")
        composeRule.onNodeWithTag("settings_search_empty").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_search_empty_clear").performClick()
        assertTrue(holder.uiState.value.isSheetVisible)
        assertEquals("", holder.uiState.value.query)

        // 別名検索から結果選択（移動予約のみ行われ副作用は0回）
        composeRule.onNodeWithTag("settings_search_input").performTextInput("小窓")
        composeRule.onNodeWithTag("settings_search_result_item:AUTO_ENTER_PIP").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_search_clear").performClick()
        assertTrue(holder.uiState.value.isSheetVisible)

        composeRule.onNodeWithTag("settings_search_input").performTextInput("小窓")
        composeRule.onNodeWithTag("settings_search_result_item:AUTO_ENTER_PIP").performClick()
        composeRule.waitForIdle()

        assertFalse(holder.uiState.value.isSheetVisible)
        assertEquals(0, actionInvocationCount)
    }
}
