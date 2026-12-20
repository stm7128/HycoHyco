package com.github.stm7128.hycohyco.ui.settings

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithTag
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
    override val homeTabLayout: Flow<HomeTabLayout> = settingsFlow.map { it.homeTabLayout }

    override suspend fun setThemeMode(mode: AppThemeMode) = Unit
    override suspend fun setDarkThemeConfig(config: DarkThemeConfig) = Unit
    override suspend fun setDynamicColor(enabled: Boolean) = Unit
    override suspend fun setAmoledBlack(enabled: Boolean) = Unit
    override suspend fun setBlurEnabled(enabled: Boolean) = Unit
    override suspend fun setFirstLaunchCompleted() = Unit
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

internal fun ComposeContentTestRule.rowCenterY(mode: HomeMode): Float {
    val bounds = onNodeWithTag(HomeTabEditorTags.row(mode)).fetchSemanticsNode().boundsInRoot
    return (bounds.top + bounds.bottom) / 2f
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
