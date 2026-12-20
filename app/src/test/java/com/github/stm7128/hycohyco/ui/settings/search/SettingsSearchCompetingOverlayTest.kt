package com.github.stm7128.hycohyco.ui.settings.search

import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.domain.model.DarkThemeConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [executeSettingsSearchScroll] の競合オーバーレイ継続中・各フェーズ途中発生・取消の決定論的テスト。
 */
class SettingsSearchCompetingOverlayTest {

    private val defaultContext = SettingsAvailabilityContext(
        themeMode = AppThemeMode.HYPER_OS,
        darkThemeConfig = DarkThemeConfig.DARK,
        sdkInt = 34,
        isLoggedIn = true,
        isWatchHistorySyncReady = true,
        isAutoUpdateCheckEnabled = true,
    )

    private val target = SettingsSearchTarget.Item(SettingId.UPDATE_INSTALL_METHOD)

    @Test
    fun discardsNewRequestImmediatelyWhenOverlayAlreadyActiveAndDoesNotResurrect() = runTest {
        val holder = SettingsSearchStateHolder(initialContext = defaultContext)
        holder.openSheet()
        val reqId = holder.uiState.value.requestId
        holder.selectTarget(target)
        holder.onSheetDismissFinished(reqId)
        val request = holder.uiState.value.activeScrollRequest!!

        var competingOverlay = true
        val scrollCalls = mutableListOf<Int>()
        val arrived = executeSettingsSearchScroll(
            request = request,
            getActiveRequestId = { holder.uiState.value.activeScrollRequest?.requestId },
            hasCompetingOverlay = { competingOverlay },
            getContext = { defaultContext },
            resolveSnapshot = { _, _ -> SettingsAnchorSnapshot(token = Any(), yPx = 600f, heightPx = 80f) },
            resolveContainerHeightPx = { 800f },
            getMaxScrollPx = { 1200 },
            getScrollValuePx = { 0 },
            getViewportSizePx = { 800 },
            awaitFrame = { },
            animateScrollTo = { scrollCalls.add(it) },
            onArrived = holder::onScrollArrived,
            onCancelled = holder::onScrollCancelled,
        )

        assertFalse(arrived)
        assertTrue(scrollCalls.isEmpty())
        assertNull(holder.uiState.value.activeScrollRequest)
        assertNull(holder.uiState.value.highlightedTarget)
        assertNull(holder.uiState.value.announcement)

        // 競合解消後も旧要求は復活しない
        competingOverlay = false
        assertNull(holder.uiState.value.activeScrollRequest)
    }

    @Test
    fun abortsDuringCoordinateWaitWhenCompetingOverlayAppears() = runTest {
        val holder = SettingsSearchStateHolder(initialContext = defaultContext)
        holder.openSheet()
        val reqId = holder.uiState.value.requestId
        holder.selectTarget(target)
        holder.onSheetDismissFinished(reqId)
        val request = holder.uiState.value.activeScrollRequest!!

        val token = Any()
        var frame = 0
        var competingOverlay = false
        val scrollCalls = mutableListOf<Int>()
        val arrived = executeSettingsSearchScroll(
            request = request,
            getActiveRequestId = { holder.uiState.value.activeScrollRequest?.requestId },
            hasCompetingOverlay = { competingOverlay },
            getContext = { defaultContext },
            resolveSnapshot = { _, _ -> SettingsAnchorSnapshot(token = token, yPx = 400f, heightPx = 80f) },
            resolveContainerHeightPx = { 800f },
            getMaxScrollPx = { 1200 },
            getScrollValuePx = { 0 },
            getViewportSizePx = { 800 },
            awaitFrame = {
                frame++
                if (frame == 2) competingOverlay = true
            },
            animateScrollTo = { scrollCalls.add(it) },
            onArrived = holder::onScrollArrived,
            onCancelled = holder::onScrollCancelled,
        )

        assertFalse(arrived)
        assertTrue(scrollCalls.isEmpty())
        assertNull(holder.uiState.value.activeScrollRequest)
        assertNull(holder.uiState.value.highlightedTarget)
        assertNull(holder.uiState.value.announcement)
    }

    @Test
    fun abortsDuringInitialScrollAndCorrectionWaitWithoutAnnouncing() = runTest {
        val token = Any()

        // 初回スクロール中に競合発生
        val holder1 = SettingsSearchStateHolder(initialContext = defaultContext)
        holder1.openSheet()
        val req1 = holder1.uiState.value.requestId
        holder1.selectTarget(target)
        holder1.onSheetDismissFinished(req1)
        var competing1 = false
        var scrollValue1 = 0
        val calls1 = mutableListOf<Int>()
        val res1 = executeSettingsSearchScroll(
            request = holder1.uiState.value.activeScrollRequest!!,
            getActiveRequestId = { holder1.uiState.value.activeScrollRequest?.requestId },
            hasCompetingOverlay = { competing1 },
            getContext = { defaultContext },
            resolveSnapshot = { _, _ -> SettingsAnchorSnapshot(token = token, yPx = 500f, heightPx = 80f) },
            resolveContainerHeightPx = { 800f },
            getMaxScrollPx = { 1200 },
            getScrollValuePx = { scrollValue1 },
            getViewportSizePx = { 800 },
            awaitFrame = { },
            animateScrollTo = { px ->
                calls1.add(px)
                scrollValue1 = px
                competing1 = true
            },
            onArrived = holder1::onScrollArrived,
            onCancelled = holder1::onScrollCancelled,
        )
        assertFalse(res1)
        assertEquals(listOf(500), calls1)
        assertNull(holder1.uiState.value.announcement)
        assertNull(holder1.uiState.value.highlightedTarget)

        // 補正待機中（初回完了後のフレーム）に競合発生
        val holder2 = SettingsSearchStateHolder(initialContext = defaultContext)
        holder2.openSheet()
        val req2 = holder2.uiState.value.requestId
        holder2.selectTarget(target)
        holder2.onSheetDismissFinished(req2)
        var competing2 = false
        var afterInitial = false
        var scrollValue2 = 0
        val calls2 = mutableListOf<Int>()
        val res2 = executeSettingsSearchScroll(
            request = holder2.uiState.value.activeScrollRequest!!,
            getActiveRequestId = { holder2.uiState.value.activeScrollRequest?.requestId },
            hasCompetingOverlay = { competing2 },
            getContext = { defaultContext },
            resolveSnapshot = { _, _ ->
                val y = if (afterInitial) 580f else 500f
                SettingsAnchorSnapshot(token = token, yPx = y, heightPx = 80f)
            },
            resolveContainerHeightPx = { 800f },
            getMaxScrollPx = { 1200 },
            getScrollValuePx = { scrollValue2 },
            getViewportSizePx = { 800 },
            awaitFrame = {
                if (afterInitial) competing2 = true
            },
            animateScrollTo = { px ->
                calls2.add(px)
                scrollValue2 = px
                afterInitial = true
            },
            onArrived = holder2::onScrollArrived,
            onCancelled = holder2::onScrollCancelled,
        )
        assertFalse(res2)
        assertEquals(listOf(500), calls2)
        assertNull(holder2.uiState.value.announcement)
        assertNull(holder2.uiState.value.highlightedTarget)
    }

    @Test
    fun abortsRightBeforeArrivalAndAcceptsNewValidRequestAfterwards() = runTest {
        val token = Any()
        val holder = SettingsSearchStateHolder(initialContext = defaultContext)
        holder.openSheet()
        val req1 = holder.uiState.value.requestId
        holder.selectTarget(target)
        holder.onSheetDismissFinished(req1)

        var competing = false
        var scrollValue = 0
        var resolveCount = 0
        val res1 = executeSettingsSearchScroll(
            request = holder.uiState.value.activeScrollRequest!!,
            getActiveRequestId = { holder.uiState.value.activeScrollRequest?.requestId },
            hasCompetingOverlay = { competing },
            getContext = { defaultContext },
            resolveSnapshot = { _, expected ->
                if (expected != null) resolveCount++
                // 到着直前（補正判定の後の最終確認直前）で競合発生
                if (resolveCount == 2) competing = true
                SettingsAnchorSnapshot(token = token, yPx = 500f, heightPx = 80f)
            },
            resolveContainerHeightPx = { 800f },
            getMaxScrollPx = { 1200 },
            getScrollValuePx = { scrollValue },
            getViewportSizePx = { 800 },
            awaitFrame = { },
            animateScrollTo = { scrollValue = it },
            onArrived = holder::onScrollArrived,
            onCancelled = holder::onScrollCancelled,
        )
        assertFalse(res1)
        assertNull(holder.uiState.value.announcement)

        // 競合解消後に新たな正常要求を受け付ける
        competing = false
        holder.openSheet()
        val req2 = holder.uiState.value.requestId
        holder.selectTarget(target)
        holder.onSheetDismissFinished(req2)
        val res2 = executeSettingsSearchScroll(
            request = holder.uiState.value.activeScrollRequest!!,
            getActiveRequestId = { holder.uiState.value.activeScrollRequest?.requestId },
            hasCompetingOverlay = { false },
            getContext = { defaultContext },
            resolveSnapshot = { _, _ -> SettingsAnchorSnapshot(token = token, yPx = 500f, heightPx = 80f) },
            resolveContainerHeightPx = { 800f },
            getMaxScrollPx = { 1200 },
            getScrollValuePx = { 500 },
            getViewportSizePx = { 800 },
            awaitFrame = { },
            animateScrollTo = { },
            onArrived = holder::onScrollArrived,
            onCancelled = holder::onScrollCancelled,
        )
        assertTrue(res2)
        assertNotNull(holder.uiState.value.highlightedTarget)
        assertNotNull(holder.uiState.value.announcement)
    }

    @Test
    fun rethrowsCancellationWithoutClearingNewerRequestId() = runTest {
        val holder = SettingsSearchStateHolder(initialContext = defaultContext)
        holder.openSheet()
        val req1 = holder.uiState.value.requestId
        holder.selectTarget(target)
        holder.onSheetDismissFinished(req1)
        val oldRequest = holder.uiState.value.activeScrollRequest!!

        // 新しい要求に差し替わった後、旧要求が CancellationException で終了
        holder.openSheet()
        val req2 = holder.uiState.value.requestId
        holder.selectTarget(SettingsSearchTarget.Item(SettingId.BACKUP_EXPORT))
        holder.onSheetDismissFinished(req2)

        val token = Any()
        var caught = false
        try {
            executeSettingsSearchScroll(
                request = oldRequest,
                getActiveRequestId = { oldRequest.requestId },
                hasCompetingOverlay = { false },
                getContext = { defaultContext },
                resolveSnapshot = { _, _ -> SettingsAnchorSnapshot(token = token, yPx = 500f, heightPx = 80f) },
                resolveContainerHeightPx = { 800f },
                getMaxScrollPx = { 1200 },
                getScrollValuePx = { 0 },
                getViewportSizePx = { 800 },
                awaitFrame = { },
                animateScrollTo = { throw CancellationException("中断") },
                onArrived = holder::onScrollArrived,
                onCancelled = holder::onScrollCancelled,
            )
        } catch (_: CancellationException) {
            caught = true
        }
        assertTrue(caught)
        // reqId 照合により req2 の要求は維持される
        assertEquals(req2, holder.uiState.value.activeScrollRequest?.requestId)
    }
}
