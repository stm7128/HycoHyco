package com.github.stm7128.hycohyco.ui.settings

import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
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
 * [HomeTabEditorSheet] の両テーマ・ポインターによる実ドラッグ＆ドロップ・
 * 上下移動併用・非表示切替・誤閉鎖防止・保存後再表示テスト（AndroidTest、端末未実行）。
 */
class HomeTabEditorSheetTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun hyperOsPointerDragButtonAndSaveRoundTrip() {
        verifyEditorInteractions(AppThemeMode.HYPER_OS)
    }

    @Test
    fun materialYouPointerDragButtonAndSaveRoundTrip() {
        verifyEditorInteractions(AppThemeMode.MATERIAL_YOU)
    }

    private fun verifyEditorInteractions(themeMode: AppThemeMode) {
        val repo = FakeAndroidTestThemeRepository()
        val vm = HomeTabEditorViewModel(repo)

        composeRule.setContent {
            HycoTheme(ThemeSettings(themeMode = themeMode, darkThemeConfig = DarkThemeConfig.DARK)) {
                HycoOverlayHost {
                    HycoScaffold {
                        HomeTabEditorOverlay(viewModel = vm)
                    }
                }
            }
        }

        composeRule.runOnIdle { vm.openEditor() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(HomeTabEditorTags.SHEET_CONTENT).assertIsDisplayed()

        // TalkBack 向け操作ラベルと端のボタン無効確認
        composeRule.onNodeWithContentDescription("おすすめを上へ").assertIsNotEnabled()
        composeRule.onNodeWithContentDescription("タグを下へ").assertIsNotEnabled()
        composeRule.onNodeWithContentDescription("ランキングの並び替えハンドル").assertIsDisplayed()

        // 1. ポインター操作（複数 MOVE）で先頭「おすすめ」を「ショート」の下へドラッグ（誤閉鎖もしない）
        val deltaToBottom = (composeRule.rowCenterY(HomeMode.SHORTS) - composeRule.rowCenterY(HomeMode.RECOMMEND)) + 30f
        composeRule.dragHandleVertically(HomeMode.RECOMMEND, totalDeltaY = deltaToBottom)
        assertTrue(vm.uiState.value.isVisible)
        assertEquals(
            listOf(HomeMode.RANKING, HomeMode.FOLLOW, HomeMode.SHORTS, HomeMode.RECOMMEND, HomeMode.TAG_WATCH),
            vm.uiState.value.draftLayout.orderedModes,
        )
        composeRule.onNodeWithTag(HomeTabEditorTags.ANNOUNCEMENT)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))

        // 1b. 高速な単発 MOVE（R01 回帰）で「おすすめ」を先頭へ一気に戻す
        val singleMoveBackDelta = (composeRule.rowCenterY(HomeMode.RANKING) - composeRule.rowCenterY(HomeMode.RECOMMEND)) - 30f
        composeRule.dragHandleSingleMove(HomeMode.RECOMMEND, deltaY = singleMoveBackDelta)
        assertEquals(HomeTabLayout.DEFAULT_ORDER, vm.uiState.value.draftLayout.orderedModes)

        // 1c. 単発 MOVE で隣の1項目のみ越えて確定できること
        val singleNeighborDelta = (composeRule.rowCenterY(HomeMode.RANKING) - composeRule.rowCenterY(HomeMode.RECOMMEND)) + 20f
        composeRule.dragHandleSingleMove(HomeMode.RECOMMEND, deltaY = singleNeighborDelta)
        assertEquals(
            listOf(HomeMode.RANKING, HomeMode.RECOMMEND, HomeMode.FOLLOW, HomeMode.SHORTS, HomeMode.TAG_WATCH),
            vm.uiState.value.draftLayout.orderedModes,
        )

        // 2. 元に戻す（複数 MOVE）
        val deltaBackToTop = (composeRule.rowCenterY(HomeMode.RANKING) - composeRule.rowCenterY(HomeMode.RECOMMEND)) - 30f
        composeRule.dragHandleVertically(HomeMode.RECOMMEND, totalDeltaY = deltaBackToTop)
        assertEquals(HomeTabLayout.DEFAULT_ORDER, vm.uiState.value.draftLayout.orderedModes)

        // 3. ドラッグキャンセル時は順序を変えずシートも開いたまま維持する
        val deltaCancel = composeRule.rowCenterY(HomeMode.FOLLOW) - composeRule.rowCenterY(HomeMode.RECOMMEND)
        composeRule.dragHandleVertically(HomeMode.RECOMMEND, totalDeltaY = deltaCancel, cancel = true)
        assertTrue(vm.uiState.value.isVisible)
        assertEquals(HomeTabLayout.DEFAULT_ORDER, vm.uiState.value.draftLayout.orderedModes)

        // 3b. スロップ未満で離した場合・スロップ到達前にキャンセルした場合も順序を変更しない
        composeRule.dragHandleSingleMove(HomeMode.RECOMMEND, deltaY = 4f)
        composeRule.dragHandleSingleMove(HomeMode.RECOMMEND, deltaY = 4f, cancel = true)
        assertEquals(HomeTabLayout.DEFAULT_ORDER, vm.uiState.value.draftLayout.orderedModes)

        // 4. 非表示行（ランキング・フォロー新着）をスイッチで隠し、起動先変更予告を確認
        composeRule.onNodeWithTag(HomeTabEditorTags.visibilitySwitch(HomeMode.RANKING)).performClick()
        composeRule.onNodeWithTag(HomeTabEditorTags.visibilitySwitch(HomeMode.FOLLOW)).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(HomeTabEditorTags.STARTUP_NOTICE, useUnmergedTree = true)
            .assertIsDisplayed()
            .assert(hasAnyDescendant(hasText("おすすめ", substring = true)))

        // 5. 非表示2行をまたいで「ショート」を先頭へドラッグ → 予告も「ショート」に更新
        val deltaShortsTop = (composeRule.rowCenterY(HomeMode.RECOMMEND) - composeRule.rowCenterY(HomeMode.SHORTS)) - 30f
        composeRule.dragHandleVertically(HomeMode.SHORTS, totalDeltaY = deltaShortsTop)
        composeRule.onNodeWithTag(HomeTabEditorTags.STARTUP_NOTICE, useUnmergedTree = true)
            .assert(hasAnyDescendant(hasText("ショート", substring = true)))
        assertEquals(
            listOf(HomeMode.SHORTS, HomeMode.RECOMMEND, HomeMode.RANKING, HomeMode.FOLLOW, HomeMode.TAG_WATCH),
            vm.uiState.value.draftLayout.orderedModes,
        )
        assertEquals(HomeMode.SHORTS, vm.uiState.value.draftLayout.defaultHomeMode)

        // 6. 上下ボタンとの交互操作：下へボタンで「ショート」を1段下げる
        composeRule.onNodeWithTag(HomeTabEditorTags.moveDown(HomeMode.SHORTS)).performClick()
        composeRule.waitForIdle()
        assertEquals(
            listOf(HomeMode.RECOMMEND, HomeMode.SHORTS, HomeMode.RANKING, HomeMode.FOLLOW, HomeMode.TAG_WATCH),
            vm.uiState.value.draftLayout.orderedModes,
        )

        // 7. 最後の1件は非表示にできない（RECOMMEND と TAG_WATCH を隠すと SHORTS が残り1件になりスイッチ無効）
        composeRule.onNodeWithTag(HomeTabEditorTags.visibilitySwitch(HomeMode.TAG_WATCH)).performClick()
        composeRule.onNodeWithTag(HomeTabEditorTags.visibilitySwitch(HomeMode.RECOMMEND)).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(HomeTabEditorTags.visibilitySwitch(HomeMode.SHORTS)).assertIsNotEnabled()

        // 8. 保存して閉じた後、再オープンしても保存済み配置が維持されている
        composeRule.onNodeWithTag(HomeTabEditorTags.SAVE_BUTTON).performClick()
        composeRule.waitForIdle()
        assertFalse(vm.uiState.value.isVisible)
        assertEquals(
            HomeTabLayout.resolve(
                orderedModes = listOf(HomeMode.RECOMMEND, HomeMode.SHORTS, HomeMode.RANKING, HomeMode.FOLLOW, HomeMode.TAG_WATCH),
                hiddenModes = setOf(HomeMode.RECOMMEND, HomeMode.RANKING, HomeMode.FOLLOW, HomeMode.TAG_WATCH),
                defaultHomeMode = HomeMode.SHORTS,
            ),
            repo.storedLayout,
        )

        composeRule.runOnIdle { vm.openEditor() }
        composeRule.waitForIdle()
        assertEquals(repo.storedLayout, vm.uiState.value.draftLayout)
    }
}
