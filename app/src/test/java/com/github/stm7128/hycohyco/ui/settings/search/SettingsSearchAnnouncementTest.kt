package com.github.stm7128.hycohyco.ui.settings.search

import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.domain.model.DarkThemeConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * [SettingsSearchAnnouncement] の重複抑止・失敗時非通知・再検索再通知テスト。
 */
class SettingsSearchAnnouncementTest {

    private val context = SettingsAvailabilityContext(
        themeMode = AppThemeMode.HYPER_OS,
        darkThemeConfig = DarkThemeConfig.DARK,
        sdkInt = 34,
        isLoggedIn = true,
        isWatchHistorySyncReady = true,
        isAutoUpdateCheckEnabled = true,
    )

    @Test
    fun emitsOnceOnArrivalAndClearsWhenHighlightFinishes() {
        val holder = SettingsSearchStateHolder(initialContext = context)
        holder.openSheet()
        val reqId = holder.uiState.value.requestId
        holder.selectTarget(SettingsSearchTarget.Item(SettingId.AUTO_ENTER_PIP))
        holder.onSheetDismissFinished(reqId)

        holder.onScrollArrived(reqId, SettingsSearchTarget.Item(SettingId.AUTO_ENTER_PIP))
        val first = holder.uiState.value.announcement
        assertNotNull(first)
        assertEquals(reqId, first!!.requestId)
        assertEquals("「ホーム移動時に自動でPiP小窓化」へ移動しました", first.message)

        // 同一要求の重複到着は無視される
        holder.onScrollArrived(reqId, SettingsSearchTarget.Item(SettingId.DEFAULT_QUALITY_WIFI))
        assertEquals(first, holder.uiState.value.announcement)

        // ハイライト終了と同時に破棄される
        holder.onHighlightFinished(reqId)
        assertNull(holder.uiState.value.announcement)
        assertNull(holder.uiState.value.highlightedTarget)
    }

    @Test
    fun emitsNoAnnouncementOnCancellationOrFailure() {
        val holder = SettingsSearchStateHolder(initialContext = context)
        holder.openSheet()
        val reqId = holder.uiState.value.requestId
        holder.selectTarget(SettingsSearchTarget.Item(SettingId.AUTO_ENTER_PIP))
        holder.onSheetDismissFinished(reqId)
        holder.onScrollCancelled(reqId)
        holder.onScrollArrived(reqId, SettingsSearchTarget.Item(SettingId.AUTO_ENTER_PIP))

        assertNull(holder.uiState.value.announcement)
        assertNull(holder.uiState.value.highlightedTarget)
    }

    @Test
    fun searchingSameItemAgainAssignsNewRequestIdForReannouncement() {
        val holder = SettingsSearchStateHolder(initialContext = context)
        val target = SettingsSearchTarget.Item(SettingId.THEME_MODE)

        holder.openSheet()
        val req1 = holder.uiState.value.requestId
        holder.selectTarget(target)
        holder.onSheetDismissFinished(req1)
        holder.onScrollArrived(req1, target)
        val ann1 = holder.uiState.value.announcement!!

        holder.openSheet()
        val req2 = holder.uiState.value.requestId
        holder.selectTarget(target)
        holder.onSheetDismissFinished(req2)
        holder.onScrollArrived(req2, target)
        val ann2 = holder.uiState.value.announcement!!

        assertNotEquals(ann1.requestId, ann2.requestId)
        assertEquals(ann1.message, ann2.message)
    }
}
