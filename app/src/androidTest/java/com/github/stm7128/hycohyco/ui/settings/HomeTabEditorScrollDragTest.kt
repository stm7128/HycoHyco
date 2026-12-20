package com.github.stm7128.hycohyco.ui.settings

import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.activity.OnBackPressedDispatcher
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.domain.model.DarkThemeConfig
import com.github.stm7128.hycohyco.domain.model.HomeMode
import com.github.stm7128.hycohyco.domain.model.HomeTabLayout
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
 * 表示領域が不足する条件（横画面相当の低高さ＋文字サイズ拡大による可変行高）で
 * 実際のポインター操作による自動スクロール・画面外破棄耐性・取消後の復帰・
 * 通常スクロール共存・シート誤閉鎖防止を検証するテスト（AndroidTest、端末未実行）。
 */
class HomeTabEditorScrollDragTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun hyperOsConstrainedLandscapeAutoScrollAndCancelRecovery() {
        verifyAutoScrollAndRecovery(AppThemeMode.HYPER_OS)
    }

    @Test
    fun materialYouConstrainedLandscapeAutoScrollAndCancelRecovery() {
        verifyAutoScrollAndRecovery(AppThemeMode.MATERIAL_YOU)
    }

    private fun verifyAutoScrollAndRecovery(themeMode: AppThemeMode) {
        val repo = FakeAndroidTestThemeRepository()
        val vm = HomeTabEditorViewModel(repo)
        var backDispatcher: OnBackPressedDispatcher? = null

        // 横画面相当の低いコンテナ＋拡大フォントで全4行が同時に収まらない条件を作る
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = baseDensity.density, fontScale = 2.6f),
            ) {
                Box(modifier = Modifier.width(640.dp).height(340.dp)) {
                    HycoTheme(ThemeSettings(themeMode = themeMode, darkThemeConfig = DarkThemeConfig.DARK)) {
                        HycoOverlayHost {
                            HycoScaffold {
                                backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
                                HomeTabEditorOverlay(viewModel = vm)
                            }
                        }
                    }
                }
            }
        }

        composeRule.runOnIdle { vm.openEditor() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(HomeTabEditorTags.SHEET_CONTENT).assertIsDisplayed()

        // 1. 通常スクロールがハンドル外の行本体スワイプで機能すること
        composeRule.onNodeWithTag(HomeTabEditorTags.LIST).performTouchInput { swipeUp() }
        composeRule.waitForIdle()
        assertTrue(vm.uiState.value.isVisible)

        // 末尾から先頭へ自動スクロールしつつ、元の行が画面外へ消えてもドラッグ継続すること
        val shortsHandleOffset = handleOffsetInList(HomeMode.SHORTS)
        val listBounds = composeRule.onNodeWithTag(HomeTabEditorTags.LIST).fetchSemanticsNode().boundsInRoot
        val topEdgeInList = Offset(shortsHandleOffset.x, 8f)

        composeRule.mainClock.autoAdvance = false
        try {
            composeRule.onNodeWithTag(HomeTabEditorTags.LIST).performTouchInput {
                down(shortsHandleOffset)
                moveTo(Offset(shortsHandleOffset.x, shortsHandleOffset.y - 48f))
                moveTo(topEdgeInList)
            }
            // 指を離さずにフレームを進め、上端自動スクロールを実行する
            repeat(60) {
                composeRule.mainClock.advanceTimeBy(16L)
            }
            composeRule.onNodeWithTag(HomeTabEditorTags.DRAG_OVERLAY).assertIsDisplayed()
            assertTrue(vm.uiState.value.isVisible)

            // 指を離すと先頭へ移動が確定する（誤閉鎖もしていない）
            composeRule.onNodeWithTag(HomeTabEditorTags.LIST).performTouchInput { up() }
        } finally {
            composeRule.mainClock.autoAdvance = true
        }
        composeRule.waitForIdle()
        assertTrue(vm.uiState.value.isVisible)
        assertEquals(
            listOf(HomeMode.SHORTS, HomeMode.RECOMMEND, HomeMode.RANKING, HomeMode.FOLLOW),
            vm.uiState.value.draftLayout.orderedModes,
        )

        // 2. ドラッグ途中の取消（BackHandler）後も、同じ指の移動・離上で再確定されないこと
        val draftBeforeCancel = vm.uiState.value.draftLayout.orderedModes
        val topHandleOffset = handleOffsetInList(HomeMode.SHORTS)
        val bottomEdgeInList = Offset(topHandleOffset.x, listBounds.height - 8f)
        composeRule.onNodeWithTag(HomeTabEditorTags.LIST).performTouchInput {
            down(topHandleOffset)
            moveTo(Offset(topHandleOffset.x, topHandleOffset.y + 48f))
            moveTo(bottomEdgeInList)
        }
        composeRule.onNodeWithTag(HomeTabEditorTags.DRAG_OVERLAY).assertIsDisplayed()
        composeRule.runOnUiThread {
            backDispatcher?.onBackPressed()
        }
        composeRule.waitForIdle()
        // シートは閉じず、ドラッグオーバーレイだけ消える
        assertTrue(vm.uiState.value.isVisible)
        assertTrue(composeRule.onAllNodesWithTag(HomeTabEditorTags.DRAG_OVERLAY).fetchSemanticsNodes().isEmpty())

        // 指がまだ触れている状態でさらに動かして離しても確定されない
        composeRule.onNodeWithTag(HomeTabEditorTags.LIST).performTouchInput {
            moveTo(Offset(topHandleOffset.x, (listBounds.height - 20f).coerceAtLeast(20f)))
            up()
        }
        composeRule.waitForIdle()
        assertEquals(draftBeforeCancel, vm.uiState.value.draftLayout.orderedModes)

        // 3. 取消直後の再ドラッグ・上下ボタン・スイッチ・保存・閉鎖が正常に復帰すること
        val redragStart = handleOffsetInList(HomeMode.SHORTS)
        composeRule.onNodeWithTag(HomeTabEditorTags.LIST).performTouchInput {
            down(redragStart)
            moveTo(Offset(redragStart.x, redragStart.y + 180f))
            up()
        }
        composeRule.waitForIdle()
        assertTrue(vm.uiState.value.draftLayout.orderedModes.first() != HomeMode.SHORTS)

        composeRule.onNodeWithTag(HomeTabEditorTags.visibilitySwitch(HomeMode.FOLLOW)).assertIsEnabled().performClick()
        composeRule.onNodeWithTag(HomeTabEditorTags.moveUp(HomeMode.RANKING)).assertIsEnabled().performClick()
        composeRule.onNodeWithTag(HomeTabEditorTags.SAVE_BUTTON).assertIsEnabled().performClick()
        composeRule.waitForIdle()
        assertFalse(vm.uiState.value.isVisible)
        assertEquals(vm.uiState.value.draftLayout, HomeTabLayout()) // 閉鎖後は初期化済み
    }

    private fun handleOffsetInList(mode: HomeMode): Offset {
        val listBounds = composeRule.onNodeWithTag(HomeTabEditorTags.LIST).fetchSemanticsNode().boundsInRoot
        val handleBounds = composeRule.onNodeWithTag(HomeTabEditorTags.dragHandle(mode)).fetchSemanticsNode().boundsInRoot
        return Offset(
            x = handleBounds.center.x - listBounds.left,
            y = handleBounds.center.y - listBounds.top,
        )
    }
}
