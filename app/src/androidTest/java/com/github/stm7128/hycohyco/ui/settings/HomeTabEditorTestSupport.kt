package com.github.stm7128.hycohyco.ui.settings

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.domain.model.DarkThemeConfig
import com.github.stm7128.hycohyco.domain.model.HomeMode
import com.github.stm7128.hycohyco.domain.model.HomeTabLayout
import com.github.stm7128.hycohyco.domain.model.ThemeSettings
import com.github.stm7128.hycohyco.domain.repository.ThemeRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

internal class FakeAndroidTestThemeRepository(
    initial: HomeTabLayout = HomeTabLayout(),
) : ThemeRepository {
    var storedLayout: HomeTabLayout = initial
    private val settingsFlow = MutableStateFlow(
        ThemeSettings(
            defaultHomeMode = initial.defaultHomeMode,
            homeTabOrder = initial.orderedModes,
            hiddenHomeTabs = initial.hiddenModes,
        )
    )
    override val themeSettings: Flow<ThemeSettings> = settingsFlow
    override val themeSettingsStrict: Flow<ThemeSettings> = settingsFlow
    override val homeTabLayout: Flow<HomeTabLayout> = settingsFlow.map { it.homeTabLayout }

    override suspend fun setThemeMode(mode: AppThemeMode) = Unit
    override suspend fun setDarkThemeConfig(config: DarkThemeConfig) = Unit
    override suspend fun setDynamicColor(enabled: Boolean) = Unit
    override suspend fun setAmoledBlack(enabled: Boolean) = Unit
    override suspend fun setBlurEnabled(enabled: Boolean) = Unit
    override suspend fun completeFirstLaunch(themeMode: AppThemeMode): Result<Unit> = Result.success(Unit)
    override suspend fun setDefaultHomeMode(mode: HomeMode) {
        val next = HomeTabLayout.resolve(storedLayout.orderedModes, storedLayout.hiddenModes, mode)
        storedLayout = next
        emitLayout(next)
    }

    override suspend fun loadHomeTabLayout(): Result<HomeTabLayout> = Result.success(storedLayout)

    override suspend fun saveHomeTabLayout(
        layout: HomeTabLayout,
        expectedBaseLayout: HomeTabLayout?,
    ): Result<HomeTabLayout> {
        val normalized = HomeTabLayout.resolve(layout.orderedModes, layout.hiddenModes, layout.defaultHomeMode)
        storedLayout = normalized
        emitLayout(normalized)
        return Result.success(normalized)
    }

    private fun emitLayout(layout: HomeTabLayout) {
        settingsFlow.value = ThemeSettings(
            defaultHomeMode = layout.defaultHomeMode,
            homeTabOrder = layout.orderedModes,
            hiddenHomeTabs = layout.hiddenModes,
        )
    }
}

internal fun ComposeContentTestRule.listBoundsInRoot(): Rect =
    onNodeWithTag(HomeTabEditorTags.LIST).fetchSemanticsNode().boundsInRoot

internal fun ComposeContentTestRule.rowBoundsInRoot(mode: HomeMode): Rect =
    onNodeWithTag(HomeTabEditorTags.row(mode)).fetchSemanticsNode().boundsInRoot

internal fun ComposeContentTestRule.rowCenterY(mode: HomeMode): Float =
    rowBoundsInRoot(mode).center.y

/**
 * `performTouchInput` のローカル座標系は `boundsInRoot` の同一ウィンドウ内相対座標と一致する。
 * Material 3 `ModalBottomSheet`（別 Dialog ウィンドウ）でも双方同じ Dialog Root 基準になる。
 */
internal fun ComposeContentTestRule.handleOffsetInList(mode: HomeMode): Offset {
    val listBounds = listBoundsInRoot()
    val handleBounds = onNodeWithTag(HomeTabEditorTags.dragHandle(mode)).fetchSemanticsNode().boundsInRoot
    return Offset(
        x = handleBounds.center.x - listBounds.left,
        y = handleBounds.center.y - listBounds.top,
    )
}

internal fun ComposeContentTestRule.scrollToModeRow(mode: HomeMode) {
    onNodeWithTag(HomeTabEditorTags.LIST).performScrollToNode(hasTestTag(HomeTabEditorTags.row(mode)))
    waitForIdle()
}

internal fun ComposeContentTestRule.withManualClock(block: () -> Unit) {
    val previous = mainClock.autoAdvance
    mainClock.autoAdvance = false
    try {
        block()
    } finally {
        mainClock.autoAdvance = previous
    }
}

internal fun ComposeContentTestRule.advanceClockUntil(
    maxFrames: Int = 240,
    frameStepMs: Long = 16L,
    failureMessage: () -> String,
    condition: () -> Boolean,
) {
    if (condition()) return
    repeat(maxFrames) {
        mainClock.advanceTimeBy(frameStepMs)
        if (condition()) return
    }
    throw AssertionError(failureMessage())
}

internal fun LazyListState.isModeVisible(mode: HomeMode): Boolean =
    layoutInfo.visibleItemsInfo.any { resolveHomeModeKey(it.key) == mode }

internal fun LazyListState.scrollPositionKey(): Long =
    firstVisibleItemIndex.toLong() * 100_000L + firstVisibleItemScrollOffset.toLong()

internal fun LazyListState.hasViewportOverflow(): Boolean {
    val info = layoutInfo
    if (info.visibleItemsInfo.size < info.totalItemsCount) return true
    val viewportHeight = info.viewportEndOffset - info.viewportStartOffset
    val first = info.visibleItemsInfo.firstOrNull() ?: return false
    val last = info.visibleItemsInfo.last()
    val contentBottom = (last.offset + last.size) - first.offset
    return contentBottom > viewportHeight || canScrollForward || canScrollBackward
}

internal fun ComposeContentTestRule.dragHandleVertically(
    mode: HomeMode,
    totalDeltaY: Float,
    steps: Int = 8,
    cancel: Boolean = false,
) {
    onNodeWithTag(HomeTabEditorTags.dragHandle(mode)).performTouchInput {
        down(center)
        val stepDy = totalDeltaY / steps
        repeat(steps) {
            moveBy(Offset(0f, stepDy))
        }
        if (cancel) {
            cancel()
        } else {
            up()
        }
    }
    waitForIdle()
}

/**
 * DOWN 後に1回だけ MOVE して即 UP する高速単発移動テスト用ヘルパー（M72-F3-R01）。
 */
internal fun ComposeContentTestRule.dragHandleSingleMove(
    mode: HomeMode,
    deltaY: Float,
    cancel: Boolean = false,
) {
    val start = handleOffsetInList(mode)
    onNodeWithTag(HomeTabEditorTags.LIST).performTouchInput {
        down(start)
        moveTo(Offset(start.x, start.y + deltaY))
        if (cancel) {
            cancel()
        } else {
            up()
        }
    }
    waitForIdle()
}
