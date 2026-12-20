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
 * [ClosingDismissCallback] と [SettingsSearchStateHolder] の閉鎖通知ID束縛・重複抑止テスト。
 */
class SettingsSearchClosingCallbackTest {

    private val defaultContext = SettingsAvailabilityContext(
        themeMode = AppThemeMode.HYPER_OS,
        darkThemeConfig = DarkThemeConfig.DARK,
        sdkInt = 34,
        isLoggedIn = true,
        isWatchHistorySyncReady = true,
        isAutoUpdateCheckEnabled = true,
    )

    @Test
    fun duplicateAndDelayedCallbackFromACannotConsumeOrClearB() {
        val holder = SettingsSearchStateHolder(initialContext = defaultContext)
        val emitted = mutableListOf<Long>()

        // A 閉鎖開始
        holder.openSheet()
        val reqA = holder.uiState.value.requestId
        holder.selectTarget(SettingsSearchTarget.Item(SettingId.THEME_MODE))
        val callbackA = ClosingDismissCallback(reqA)

        // A 正常完了
        assertTrue(
            callbackA.dispatchOnce(holder.uiState.value.closingRequestId) { id ->
                emitted.add(id)
                holder.onSheetDismissFinished(id)
            },
        )
        assertEquals(SettingsSearchTarget.Item(SettingId.THEME_MODE), holder.uiState.value.activeScrollRequest?.target)

        // B 表示・閉鎖開始
        holder.openSheet()
        val reqB = holder.uiState.value.requestId
        holder.selectTarget(SettingsSearchTarget.Item(SettingId.AUTO_ENTER_PIP))
        val callbackB = ClosingDismissCallback(reqB)

        // A の重複通知（消費済み）は無視され、B は影響を受けない
        assertFalse(
            callbackA.dispatchOnce(holder.uiState.value.closingRequestId) { id ->
                emitted.add(id)
                holder.onSheetDismissFinished(id)
            },
        )
        assertEquals(reqB, holder.uiState.value.closingRequestId)
        assertEquals(SettingsSearchTarget.Item(SettingId.AUTO_ENTER_PIP), holder.uiState.value.pendingNavigation?.target)

        // B 正常完了
        assertTrue(
            callbackB.dispatchOnce(holder.uiState.value.closingRequestId) { id ->
                emitted.add(id)
                holder.onSheetDismissFinished(id)
            },
        )
        assertEquals(listOf(reqA, reqB), emitted)
        assertNull(holder.uiState.value.closingRequestId)
        assertEquals(SettingsSearchTarget.Item(SettingId.AUTO_ENTER_PIP), holder.uiState.value.activeScrollRequest?.target)
    }

    @Test
    fun unconsumedStaleCallbackACannotDiscardB() {
        val holder = SettingsSearchStateHolder(initialContext = defaultContext)
        val emitted = mutableListOf<Long>()

        holder.openSheet()
        val reqA = holder.uiState.value.requestId
        holder.selectTarget(SettingsSearchTarget.Item(SettingId.THEME_MODE))
        val staleCallbackA = ClosingDismissCallback(reqA)

        // 別経路（例: アカウント切替）でリセット後、B が閉鎖開始
        holder.onAccountSessionChanged(accountId = 1L, sessionGeneration = 1L)
        holder.onAccountSessionChanged(accountId = 2L, sessionGeneration = 2L)
        holder.openSheet()
        val reqB = holder.uiState.value.requestId
        holder.selectTarget(SettingsSearchTarget.Item(SettingId.BACKUP_EXPORT))
        val callbackB = ClosingDismissCallback(reqB)

        // 未消費の A が届いても activeClosingRequestId 不一致で抑止される
        assertFalse(staleCallbackA.dispatchOnce(holder.uiState.value.closingRequestId, emitted::add))
        assertTrue(emitted.isEmpty())
        assertEquals(reqB, holder.uiState.value.closingRequestId)

        assertTrue(callbackB.dispatchOnce(holder.uiState.value.closingRequestId) { id ->
            emitted.add(id)
            holder.onSheetDismissFinished(id)
        })
        assertEquals(listOf(reqB), emitted)
        assertEquals(SettingsSearchTarget.Item(SettingId.BACKUP_EXPORT), holder.uiState.value.activeScrollRequest?.target)
    }

    @Test
    fun reopenCancelSwitchAndNormalDismissAllWorkCleanly() {
        val holder = SettingsSearchStateHolder(initialContext = defaultContext)

        // 早期到着: SideEffect 待ちなしで生成直後のトークンが即受理される
        holder.openSheet()
        val reqA = holder.uiState.value.requestId
        holder.selectTarget(SettingsSearchTarget.Item(SettingId.THEME_MODE))
        val callbackA = ClosingDismissCallback(holder.uiState.value.closingRequestId!!)
        holder.openSheet() // reopenAfterDismiss = true
        assertTrue(callbackA.dispatchOnce(holder.uiState.value.closingRequestId, holder::onSheetDismissFinished))
        assertTrue(holder.uiState.value.isSheetVisible)

        // 通常閉鎖後に再オープン可能
        val reqB = holder.uiState.value.requestId
        holder.dismissSheet()
        val callbackB = ClosingDismissCallback(holder.uiState.value.closingRequestId!!)
        assertTrue(callbackB.dispatchOnce(holder.uiState.value.closingRequestId, holder::onSheetDismissFinished))
        assertNull(holder.uiState.value.closingRequestId)
        assertNull(holder.uiState.value.activeScrollRequest)

        holder.openSheet()
        assertTrue(holder.uiState.value.isSheetVisible)
        assertTrue(holder.uiState.value.requestId > reqB)
        assertTrue(holder.uiState.value.requestId > reqA)

        // 閉鎖中キャンセル後の完了通知では移動せず、再オープン可能
        val reqC = holder.uiState.value.requestId
        holder.selectTarget(SettingsSearchTarget.Item(SettingId.AUTO_ENTER_PIP))
        val callbackC = ClosingDismissCallback(holder.uiState.value.closingRequestId!!)
        holder.cancelNavigation()
        assertTrue(callbackC.dispatchOnce(holder.uiState.value.closingRequestId, holder::onSheetDismissFinished))
        assertNull(holder.uiState.value.closingRequestId)
        assertNull(holder.uiState.value.activeScrollRequest)

        // 閉鎖中の同一アカウント再認証では遅延通知が無効化される
        holder.onAccountSessionChanged(accountId = 100L, sessionGeneration = 1L)
        holder.openSheet()
        holder.selectTarget(SettingsSearchTarget.Item(SettingId.WATCH_HISTORY_SYNC_NOW))
        val callbackD = ClosingDismissCallback(holder.uiState.value.closingRequestId!!)
        holder.onAccountSessionChanged(accountId = 100L, sessionGeneration = 2L)
        assertFalse(callbackD.dispatchOnce(holder.uiState.value.closingRequestId, holder::onSheetDismissFinished))
        assertFalse(holder.uiState.value.isSheetVisible)
        assertNull(holder.uiState.value.activeScrollRequest)

        holder.openSheet()
        assertTrue(holder.uiState.value.isSheetVisible)
        assertNotNull(holder.uiState.value.requestId)
        assertTrue(holder.uiState.value.requestId > reqC)
    }
}
