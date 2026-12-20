package com.github.stm7128.hycohyco.ui.settings.search

import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.domain.model.DarkThemeConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [SettingsSearchStateHolder] の二重選択防止・旧要求無視・アカウント切替破棄テスト。
 */
class SettingsSearchStateTest {

    private val defaultContext = SettingsAvailabilityContext(
        themeMode = AppThemeMode.HYPER_OS,
        darkThemeConfig = DarkThemeConfig.DARK,
        sdkInt = 34,
        isLoggedIn = true,
        isWatchHistorySyncReady = true,
        isAutoUpdateCheckEnabled = true,
    )

    @Test
    fun selectTargetAcceptsFirstSelectionOnlyAndWaitsForDismissFinished() {
        val holder = SettingsSearchStateHolder(initialContext = defaultContext)
        holder.onAccountSessionChanged(accountId = 100L, sessionGeneration = 1L)
        holder.openSheet()
        holder.updateQuery("画質 wifi")
        val firstRequestId = holder.uiState.value.requestId

        holder.selectTarget(SettingsSearchTarget.Item(SettingId.DEFAULT_QUALITY_WIFI))
        // 2回目の選択（連打）は無視される
        holder.selectTarget(SettingsSearchTarget.Item(SettingId.DEFAULT_QUALITY_CELLULAR))

        val closing = holder.uiState.value
        assertFalse(closing.isSheetVisible)
        assertEquals(firstRequestId, closing.closingRequestId)
        assertEquals(SettingsSearchTarget.Item(SettingId.DEFAULT_QUALITY_WIFI), closing.pendingNavigation?.target)
        // アニメーション中は検索語と結果を保持する
        assertEquals("画質 wifi", closing.query)
        assertTrue(closing.results.isNotEmpty())
        assertNull(closing.activeScrollRequest)

        holder.onSheetDismissFinished(firstRequestId)
        val navigating = holder.uiState.value
        assertEquals("", navigating.query)
        assertTrue(navigating.results.isEmpty())
        assertNull(navigating.pendingNavigation)
        assertEquals(SettingsSearchTarget.Item(SettingId.DEFAULT_QUALITY_WIFI), navigating.activeScrollRequest?.target)

        // 同じ完了通知が再送されても二重消費しない
        holder.onScrollArrived(firstRequestId, SettingsSearchTarget.Item(SettingId.DEFAULT_QUALITY_WIFI))
        holder.onSheetDismissFinished(firstRequestId)
        assertNull(holder.uiState.value.activeScrollRequest)
        assertNotNull(holder.uiState.value.highlightedTarget)
    }

    @Test
    fun dismissWithoutSelectionSchedulesNoNavigation() {
        val holder = SettingsSearchStateHolder(initialContext = defaultContext)
        holder.openSheet()
        holder.updateQuery("NG")
        val reqId = holder.uiState.value.requestId

        holder.dismissSheet()
        assertFalse(holder.uiState.value.isSheetVisible)
        assertNull(holder.uiState.value.pendingNavigation)

        holder.onSheetDismissFinished(reqId)
        assertEquals("", holder.uiState.value.query)
        assertNull(holder.uiState.value.activeScrollRequest)
    }

    @Test
    fun staleDismissFinishedDoesNotCloseNewlyOpenedSheet() {
        val holder = SettingsSearchStateHolder(initialContext = defaultContext)
        holder.openSheet()
        val oldReqId = holder.uiState.value.requestId
        holder.selectTarget(SettingsSearchTarget.Item(SettingId.THEME_MODE))

        // 閉鎖完了前に再度検索を開く
        holder.openSheet()
        holder.updateQuery("小窓")
        val newReqId = holder.uiState.value.requestId

        // 古い閉鎖完了通知が届いても新しい検索を閉じたり消去したりしない
        holder.onSheetDismissFinished(oldReqId)
        assertTrue(holder.uiState.value.isSheetVisible)
        assertEquals(newReqId, holder.uiState.value.requestId)
        assertEquals("小窓", holder.uiState.value.query)
        assertNull(holder.uiState.value.activeScrollRequest)
    }

    @Test
    fun sameAccountReauthAndAccountSwitchClearEverything() {
        val holder = SettingsSearchStateHolder(initialContext = defaultContext)
        holder.onAccountSessionChanged(accountId = 100L, sessionGeneration = 1L)
        holder.openSheet()
        holder.updateQuery("同期")

        // 同一アカウントの再認証（accountId 不変、generation のみ変化）
        holder.onAccountSessionChanged(accountId = 100L, sessionGeneration = 2L)
        assertFalse(holder.uiState.value.isSheetVisible)
        assertEquals("", holder.uiState.value.query)
        assertNull(holder.uiState.value.pendingNavigation)
        assertNull(holder.uiState.value.activeScrollRequest)
        assertNull(holder.uiState.value.highlightedTarget)

        // 別アカウント切替
        holder.openSheet()
        holder.selectTarget(SettingsSearchTarget.Item(SettingId.WATCH_HISTORY_SYNC_NOW))
        holder.onSheetDismissFinished()
        assertNotNull(holder.uiState.value.activeScrollRequest)

        holder.onAccountSessionChanged(accountId = 200L, sessionGeneration = 3L)
        assertNull(holder.uiState.value.activeScrollRequest)
        assertNull(holder.uiState.value.pendingNavigation)
        assertFalse(holder.uiState.value.isSheetVisible)
    }

    @Test
    fun clearQueryKeepsSheetOpenAndCancelNavigationClearsHighlight() {
        val holder = SettingsSearchStateHolder(initialContext = defaultContext)
        holder.openSheet()
        holder.updateQuery("画質")
        assertTrue(holder.uiState.value.results.isNotEmpty())

        holder.clearQuery()
        assertTrue(holder.uiState.value.isSheetVisible)
        assertEquals("", holder.uiState.value.query)
        assertTrue(holder.uiState.value.results.isEmpty())

        holder.selectTarget(SettingsSearchTarget.Item(SettingId.THEME_MODE))
        holder.onSheetDismissFinished()
        val reqId = holder.uiState.value.activeScrollRequest!!.requestId
        holder.onScrollArrived(reqId, SettingsSearchTarget.Item(SettingId.THEME_MODE))
        assertNotNull(holder.uiState.value.highlightedTarget)

        holder.cancelNavigation()
        assertNull(holder.uiState.value.highlightedTarget)
        assertNull(holder.uiState.value.activeScrollRequest)
    }

    @Test
    fun themeChangeBeforeDismissFinishedDropsDisappearedTarget() {
        val holder = SettingsSearchStateHolder(
            initialContext = defaultContext.copy(themeMode = AppThemeMode.MATERIAL_YOU),
        )
        holder.openSheet()
        holder.selectTarget(SettingsSearchTarget.Item(SettingId.DYNAMIC_COLOR))
        // アニメーション中に HyperOS へ切り替わり DYNAMIC_COLOR が消えた
        holder.updateAvailabilityContext(defaultContext.copy(themeMode = AppThemeMode.HYPER_OS))

        holder.onSheetDismissFinished()
        assertNull(holder.uiState.value.activeScrollRequest)
    }
}
