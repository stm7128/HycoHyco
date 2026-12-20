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
 * [SettingsSearchStateHolder] の閉鎖要求ID照合・直列再表示・二重選択防止・アカウント切替破棄テスト。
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
        holder.selectTarget(SettingsSearchTarget.Item(SettingId.DEFAULT_QUALITY_CELLULAR))

        val closing = holder.uiState.value
        assertFalse(closing.isSheetVisible)
        assertEquals(firstRequestId, closing.closingRequestId)
        assertEquals(SettingsSearchTarget.Item(SettingId.DEFAULT_QUALITY_WIFI), closing.pendingNavigation?.target)
        assertEquals("画質 wifi", closing.query)
        assertTrue(closing.results.isNotEmpty())
        assertNull(closing.activeScrollRequest)

        holder.onSheetDismissFinished(firstRequestId)
        val navigating = holder.uiState.value
        assertEquals("", navigating.query)
        assertTrue(navigating.results.isEmpty())
        assertNull(navigating.pendingNavigation)
        assertEquals(SettingsSearchTarget.Item(SettingId.DEFAULT_QUALITY_WIFI), navigating.activeScrollRequest?.target)

        // 同一閉鎖通知の二重到着は無視される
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
    fun cancelledSelectionIgnoresDelayedDismissNotification() {
        val holder = SettingsSearchStateHolder(initialContext = defaultContext)
        holder.openSheet()
        val reqA = holder.uiState.value.requestId
        holder.selectTarget(SettingsSearchTarget.Item(SettingId.THEME_MODE))
        holder.cancelNavigation()

        holder.onSheetDismissFinished(reqA)
        assertNull(holder.uiState.value.activeScrollRequest)
        assertNull(holder.uiState.value.highlightedTarget)
    }

    @Test
    fun reopenDuringCloseSerializesAndNeverInterleavesRequestIds() {
        val holder = SettingsSearchStateHolder(initialContext = defaultContext)
        holder.openSheet()
        val reqA = holder.uiState.value.requestId
        holder.selectTarget(SettingsSearchTarget.Item(SettingId.THEME_MODE))

        // 要求Aの閉鎖アニメ中に再度 openSheet() -> Aの予約を破棄し閉鎖完了後にBを開く
        holder.openSheet()
        assertFalse(holder.uiState.value.isSheetVisible)
        assertTrue(holder.uiState.value.reopenAfterDismiss)
        assertNull(holder.uiState.value.pendingNavigation)

        // 要求Aの閉鎖完了で要求Bが開く（Aの移動は始まらない）
        holder.onSheetDismissFinished(reqA)
        val stateB = holder.uiState.value
        assertTrue(stateB.isSheetVisible)
        assertFalse(stateB.reopenAfterDismiss)
        assertNull(stateB.activeScrollRequest)
        assertEquals("", stateB.query)

        // 要求Bを選択後、古い要求Aの遅延通知が届いても無視され、Bの正規通知だけ受理される
        val reqB = stateB.requestId
        holder.selectTarget(SettingsSearchTarget.Item(SettingId.AUTO_ENTER_PIP))
        holder.onSheetDismissFinished(reqA)
        assertNull(holder.uiState.value.activeScrollRequest)
        assertEquals(reqB, holder.uiState.value.closingRequestId)

        holder.onSheetDismissFinished(reqB)
        assertEquals(SettingsSearchTarget.Item(SettingId.AUTO_ENTER_PIP), holder.uiState.value.activeScrollRequest?.target)
    }

    @Test
    fun sameAccountReauthAndAccountSwitchClearClosingAndReopenState() {
        val holder = SettingsSearchStateHolder(initialContext = defaultContext)
        holder.onAccountSessionChanged(accountId = 100L, sessionGeneration = 1L)
        holder.openSheet()
        val reqA = holder.uiState.value.requestId
        holder.selectTarget(SettingsSearchTarget.Item(SettingId.WATCH_HISTORY_SYNC_NOW))
        holder.openSheet() // reopenAfterDismiss = true

        // 閉鎖中の同一アカウント再認証
        holder.onAccountSessionChanged(accountId = 100L, sessionGeneration = 2L)
        assertFalse(holder.uiState.value.isSheetVisible)
        assertFalse(holder.uiState.value.reopenAfterDismiss)
        assertNull(holder.uiState.value.closingRequestId)
        assertNull(holder.uiState.value.pendingNavigation)

        // 古い完了通知は無視される
        holder.onSheetDismissFinished(reqA)
        assertFalse(holder.uiState.value.isSheetVisible)
        assertNull(holder.uiState.value.activeScrollRequest)

        // 別アカウント切替で進行中スクロールを破棄
        holder.openSheet()
        val reqB = holder.uiState.value.requestId
        holder.selectTarget(SettingsSearchTarget.Item(SettingId.WATCH_HISTORY_SYNC_NOW))
        holder.onSheetDismissFinished(reqB)
        assertNotNull(holder.uiState.value.activeScrollRequest)

        holder.onAccountSessionChanged(accountId = 200L, sessionGeneration = 3L)
        assertNull(holder.uiState.value.activeScrollRequest)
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

        val reqId = holder.uiState.value.requestId
        holder.selectTarget(SettingsSearchTarget.Item(SettingId.THEME_MODE))
        holder.onSheetDismissFinished(reqId)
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
        val reqId = holder.uiState.value.requestId
        holder.selectTarget(SettingsSearchTarget.Item(SettingId.DYNAMIC_COLOR))
        holder.updateAvailabilityContext(defaultContext.copy(themeMode = AppThemeMode.HYPER_OS))

        holder.onSheetDismissFinished(reqId)
        assertNull(holder.uiState.value.activeScrollRequest)
    }
}
