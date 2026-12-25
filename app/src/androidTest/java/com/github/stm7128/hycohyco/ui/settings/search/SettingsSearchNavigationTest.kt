package com.github.stm7128.hycohyco.ui.settings.search

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

/**
 * 本番の [com.github.stm7128.hycohyco.ui.settings.SettingsSectionsColumn] に対する
 * 全51項目・14カテゴリのアンカー登録確認、代表項目の検索・移動・副作用非発生、
 * および外部オーバーレイ表示継続中の移動抑止検証（AndroidTest、端末未実行）。
 */
class SettingsSearchNavigationTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun hyperOsLoggedInRegistersAllAnchorsAndNavigatesShizuku() {
        verifyBaseline(AppThemeMode.HYPER_OS, isLoggedIn = true, query = "Shizuku", target = SettingId.UPDATE_INSTALL_METHOD)
    }

    @Test
    fun hyperOsGuestRegistersAllAnchorsAndNavigatesBugReport() {
        verifyBaseline(AppThemeMode.HYPER_OS, isLoggedIn = false, query = "不具合", target = SettingId.SUPPORT_BUG_REPORT)
    }

    @Test
    fun materialYouLoggedInRegistersAllAnchorsAndNavigatesClearCache() {
        verifyBaseline(AppThemeMode.MATERIAL_YOU, isLoggedIn = true, query = "キャッシュを削除", target = SettingId.STORAGE_CLEAR_CACHE)
    }

    @Test
    fun materialYouGuestRegistersAllAnchorsAndNavigatesBackupImport() {
        verifyBaseline(AppThemeMode.MATERIAL_YOU, isLoggedIn = false, query = "復元", target = SettingId.BACKUP_IMPORT)
    }

    @Test
    fun hyperOsHomeTabEditSearchNavigatesWithoutOpeningEditor() {
        verifyHomeTabEditSearchNavigatesWithoutOpeningEditor(AppThemeMode.HYPER_OS)
    }

    @Test
    fun materialYouHomeTabEditSearchNavigatesWithoutOpeningEditor() {
        verifyHomeTabEditSearchNavigatesWithoutOpeningEditor(AppThemeMode.MATERIAL_YOU)
    }

    private fun verifyHomeTabEditSearchNavigatesWithoutOpeningEditor(themeMode: AppThemeMode) {
        val harness = setUpSettingsSearchNavigationHarness(
            composeRule = composeRule,
            themeMode = themeMode,
            isLoggedIn = true,
        )
        harness.searchSelectAndAwaitArrival(
            query = "並べ替え",
            resultKey = "item:${SettingId.HOME_TAB_LAYOUT.name}",
            expectedTarget = SettingsSearchTarget.Item(SettingId.HOME_TAB_LAYOUT),
        )
        assertEquals(0, harness.spy.homeTabEditor)
        assertEquals(0, harness.spy.total())
    }

    @Test
    fun competingOverlayAlreadyActiveSuppressesScrollAndDoesNotResurrect() {
        val harness = setUpSettingsSearchNavigationHarness(
            composeRule = composeRule,
            themeMode = AppThemeMode.HYPER_OS,
            isLoggedIn = true,
        )
        val initialScroll = harness.scrollState.value

        // 既に外部オーバーレイが表示されている状態で新しい移動要求を発行する
        composeRule.runOnIdle {
            harness.externalOverlay.value = true
        }
        composeRule.waitForIdle()

        composeRule.runOnIdle {
            harness.holder.openSheet()
            val reqId = harness.holder.uiState.value.requestId
            harness.holder.selectTarget(SettingsSearchTarget.Item(SettingId.UPDATE_INSTALL_METHOD))
            harness.holder.onSheetDismissFinished(reqId)
        }
        composeRule.waitForIdle()

        assertEquals(initialScroll, harness.scrollState.value)
        assertNull(harness.holder.uiState.value.activeScrollRequest)
        assertNull(harness.holder.uiState.value.highlightedTarget)
        assertNull(harness.holder.uiState.value.announcement)
        composeRule.onNodeWithTag("settings_search_announcement").assertDoesNotExist()

        // 競合解消後も旧要求は復活しない
        composeRule.runOnIdle { harness.externalOverlay.value = false }
        composeRule.waitForIdle()
        assertEquals(initialScroll, harness.scrollState.value)
        assertNull(harness.holder.uiState.value.activeScrollRequest)
        assertNull(harness.holder.uiState.value.highlightedTarget)

        // 競合解消後の新規検索は通常通り到着できる
        harness.searchSelectAndAwaitArrival(
            query = "Shizuku",
            resultKey = "item:${SettingId.UPDATE_INSTALL_METHOD.name}",
            expectedTarget = SettingsSearchTarget.Item(SettingId.UPDATE_INSTALL_METHOD),
        )
        assertEquals(0, harness.spy.total())
    }

    private fun verifyBaseline(
        themeMode: AppThemeMode,
        isLoggedIn: Boolean,
        query: String,
        target: SettingId,
    ) {
        val harness = setUpSettingsSearchNavigationHarness(
            composeRule = composeRule,
            themeMode = themeMode,
            isLoggedIn = isLoggedIn,
        )
        harness.assertAllCatalogAnchorsRegistered()
        harness.searchSelectAndAwaitArrival(
            query = query,
            resultKey = "item:${target.name}",
            expectedTarget = SettingsSearchTarget.Item(target),
        )
        assertEquals(0, harness.spy.total())
        harness.verifyExternalOverlayCancelsAndDoesNotResurrect()
        harness.verifyBackupExportPositiveControl()
    }
}
