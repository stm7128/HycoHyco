package com.github.stm7128.hycohyco.ui.settings.search

import androidx.compose.ui.test.junit4.v2.createComposeRule
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/**
 * 破壊的・認証・テーマ・ゲスト同期の代表ケースについて、
 * 検索移動だけでは確認ダイアログや副作用が自動実行されないことを検証する（AndroidTest、端末未実行）。
 */
class SettingsSearchSideEffectGuardTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun historyDeleteSearchNavigatesWithoutTriggeringClearOrConfirm() {
        val harness = setUpSettingsSearchNavigationHarness(
            composeRule = composeRule,
            themeMode = AppThemeMode.HYPER_OS,
            isLoggedIn = true,
        )
        harness.searchSelectAndAwaitArrival(
            query = "履歴削除",
            resultKey = "item:${SettingId.WATCH_HISTORY_CLEAR_IMPORTED.name}",
            expectedTarget = SettingsSearchTarget.Item(SettingId.WATCH_HISTORY_CLEAR_IMPORTED),
        )
        assertEquals(0, harness.spy.clearImported)
        assertEquals(0, harness.spy.total())
    }

    @Test
    fun logoutSearchNavigatesToAccountCardWithoutLoggingOut() {
        val harness = setUpSettingsSearchNavigationHarness(
            composeRule = composeRule,
            themeMode = AppThemeMode.MATERIAL_YOU,
            isLoggedIn = true,
        )
        harness.searchSelectAndAwaitArrival(
            query = "ログアウト",
            resultKey = "item:${SettingId.ACCOUNT_CARD.name}",
            expectedTarget = SettingsSearchTarget.Item(SettingId.ACCOUNT_CARD),
        )
        assertEquals(0, harness.spy.logout)
        assertEquals(0, harness.spy.total())
    }

    @Test
    fun monetSearchRedirectsToThemeModeOnHyperOsWithoutChangingTheme() {
        val harness = setUpSettingsSearchNavigationHarness(
            composeRule = composeRule,
            themeMode = AppThemeMode.HYPER_OS,
            isLoggedIn = true,
        )
        harness.searchSelectAndAwaitArrival(
            query = "Monet",
            resultKey = "item:${SettingId.DYNAMIC_COLOR.name}",
            expectedTarget = SettingsSearchTarget.Item(SettingId.THEME_MODE),
        )
        assertEquals(0, harness.spy.theme)
        assertEquals(0, harness.spy.total())
    }

    @Test
    fun monetSearchNavigatesToDynamicColorOnMaterialYouWithoutChangingTheme() {
        val harness = setUpSettingsSearchNavigationHarness(
            composeRule = composeRule,
            themeMode = AppThemeMode.MATERIAL_YOU,
            isLoggedIn = true,
        )
        harness.searchSelectAndAwaitArrival(
            query = "Monet",
            resultKey = "item:${SettingId.DYNAMIC_COLOR.name}",
            expectedTarget = SettingsSearchTarget.Item(SettingId.DYNAMIC_COLOR),
        )
        assertEquals(0, harness.spy.theme)
        assertEquals(0, harness.spy.total())
    }

    @Test
    fun guestHistorySyncSearchCollapsesToCategoryWithoutTriggeringSyncOrLogin() {
        val harness = setUpSettingsSearchNavigationHarness(
            composeRule = composeRule,
            themeMode = AppThemeMode.HYPER_OS,
            isLoggedIn = false,
        )
        harness.searchSelectAndAwaitArrival(
            query = "今すぐ同期",
            resultKey = "category:${SettingsCategoryId.WATCH_HISTORY_SYNC.name}",
            expectedTarget = SettingsSearchTarget.Category(SettingsCategoryId.WATCH_HISTORY_SYNC),
        )
        assertEquals(0, harness.spy.syncNow)
        assertEquals(0, harness.spy.login)
        assertEquals(0, harness.spy.total())
    }

    @Test
    fun homeTabSearchNavigatesWithoutOpeningEditorOrChangingSettings() {
        val harness = setUpSettingsSearchNavigationHarness(
            composeRule = composeRule,
            themeMode = AppThemeMode.HYPER_OS,
            isLoggedIn = true,
        )
        harness.searchSelectAndAwaitArrival(
            query = "ホームタブ",
            resultKey = "item:${SettingId.HOME_TAB_LAYOUT.name}",
            expectedTarget = SettingsSearchTarget.Item(SettingId.HOME_TAB_LAYOUT),
        )
        assertEquals(0, harness.spy.homeTabEditor)
        assertEquals(0, harness.spy.total())
    }

    @Test
    fun operationGuideSearchNavigatesWithoutOpeningGuideSheet() {
        val harness = setUpSettingsSearchNavigationHarness(
            composeRule = composeRule,
            themeMode = AppThemeMode.MATERIAL_YOU,
            isLoggedIn = false,
        )
        harness.searchSelectAndAwaitArrival(
            query = "操作ガイド",
            resultKey = "item:${SettingId.SUPPORT_OPERATION_GUIDE.name}",
            expectedTarget = SettingsSearchTarget.Item(SettingId.SUPPORT_OPERATION_GUIDE),
        )
        assertEquals(0, harness.spy.operationGuide)
        assertEquals(0, harness.spy.total())
    }
}
