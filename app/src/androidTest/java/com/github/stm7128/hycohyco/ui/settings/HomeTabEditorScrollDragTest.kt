package com.github.stm7128.hycohyco.ui.settings

import android.view.KeyEvent
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.test.platform.app.InstrumentationRegistry
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.domain.model.DarkThemeConfig
import com.github.stm7128.hycohyco.domain.model.HomeMode
import com.github.stm7128.hycohyco.domain.model.HomeTabLayout
import com.github.stm7128.hycohyco.domain.model.ThemeSettings
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoOverlayHost
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoScaffold
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * 表示領域が不足する条件（シート最大高制限＋文字サイズ拡大による可変行高）で
 * 実際のポインター操作による双方向自動スクロール・元の行の画面外破棄耐性・
 * 戻る取消後の無効化と復帰・単発高速 MOVE・保存実データ検証を行う AndroidTest（端末未実行）。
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
        val listState = LazyListState()
        var backDispatcher: OnBackPressedDispatcher? = null
        lateinit var testScope: CoroutineScope

        // Material 3 ModalBottomSheet は別 Dialog ウィンドウを使うため、親 Box だけでなく modifier でも高さを制限する
        val boxWidth = if (themeMode == AppThemeMode.HYPER_OS) 400.dp else 640.dp
        val boxHeight = if (themeMode == AppThemeMode.HYPER_OS) 660.dp else 340.dp
        val testFontScale = if (themeMode == AppThemeMode.HYPER_OS) 1.5f else 2.6f
        composeRule.setContent {
            testScope = rememberCoroutineScope()
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = baseDensity.density, fontScale = testFontScale),
            ) {
                Box(modifier = Modifier.width(boxWidth).height(boxHeight)) {
                    HycoTheme(ThemeSettings(themeMode = themeMode, darkThemeConfig = DarkThemeConfig.DARK)) {
                        HycoOverlayHost {
                            HycoScaffold {
                                backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
                                val uiState by vm.uiState.collectAsStateWithLifecycle()
                                HomeTabEditorSheet(
                                    uiState = uiState,
                                    onDismissRequest = vm::requestDismiss,
                                    onReload = vm::reload,
                                    onMoveMode = vm::moveMode,
                                    onMoveUp = vm::moveUp,
                                    onMoveDown = vm::moveDown,
                                    onSetModeVisible = vm::setModeVisible,
                                    onResetToDefault = vm::resetToDefault,
                                    onSave = vm::save,
                                    modifier = if (themeMode == AppThemeMode.MATERIAL_YOU) {
                                        Modifier.heightIn(max = 320.dp)
                                    } else {
                                        Modifier
                                    },
                                    listState = listState,
                                )
                            }
                        }
                    }
                }
            }
        }

        composeRule.runOnIdle { vm.openEditor() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(HomeTabEditorTags.SHEET_CONTENT).assertIsDisplayed()

        // 0. 実際に高さ不足であり、全4行が同時に収まっていないことを実測確認する
        assertTrue(
            "全4行が同時に収まってしまう高さでテストされている: visible=${listState.layoutInfo.visibleItemsInfo.size}/${listState.layoutInfo.totalItemsCount}",
            listState.hasViewportOverflow(),
        )
        assertTrue(
            "リストがスクロール可能である必要がある",
            listState.canScrollForward || listState.canScrollBackward,
        )

        fun scrollToMode(mode: HomeMode) {
            val index = vm.uiState.value.draftLayout.orderedModes.indexOf(mode).coerceAtLeast(0)
            composeRule.runOnUiThread {
                testScope.launch { listState.scrollToItem(index) }
            }
            composeRule.waitForIdle()
        }

        // 1. 通常スクロールがハンドル外の行本体スワイプで機能すること
        composeRule.onNodeWithTag(HomeTabEditorTags.LIST).performTouchInput {
            swipeUp(startY = bottom * 0.75f, endY = bottom * 0.25f, durationMillis = 400L)
        }
        composeRule.waitForIdle()
        assertTrue(vm.uiState.value.isVisible)

        // 2. 末尾 SHORTS を先頭へ自動スクロールし、元の行が画面外へ消えてもドラッグ継続すること
        scrollToMode(HomeMode.SHORTS)
        val shortsStart = composeRule.handleOffsetInList(HomeMode.SHORTS)
        val listHeightForTop = composeRule.listBoundsInRoot().height
        val upEdgeY = (listHeightForTop * 0.05f).coerceAtLeast(4f)
        val upOrderBeforeDrop = vm.uiState.value.draftLayout.orderedModes
        val upScrollBefore = listState.scrollPositionKey()

        composeRule.withManualClock {
            composeRule.onNodeWithTag(HomeTabEditorTags.LIST).performTouchInput {
                down(shortsStart)
                moveTo(Offset(shortsStart.x, (shortsStart.y - 48f).coerceAtLeast(upEdgeY)))
                moveTo(Offset(shortsStart.x, upEdgeY))
            }
            composeRule.advanceClockUntil(
                failureMessage = {
                    "上方向自動スクロールで SHORTS が画面外へ出なかった: scrollPos=${listState.scrollPositionKey()}, visible=${listState.layoutInfo.visibleItemsInfo.map { it.key }}"
                },
            ) {
                listState.scrollPositionKey() < upScrollBefore && !listState.isModeVisible(HomeMode.SHORTS)
            }
            // 元の行がビューポート外へ移動した状態でオーバーレイとドラッグ中シートが維持されている
            assertFalse(listState.isModeVisible(HomeMode.SHORTS))
            assertTrue(listState.scrollPositionKey() < upScrollBefore)
            assertEquals(upOrderBeforeDrop, vm.uiState.value.draftLayout.orderedModes)
            composeRule.onNodeWithTag(HomeTabEditorTags.DRAG_OVERLAY).assertIsDisplayed()
            assertTrue(vm.uiState.value.isVisible)

            composeRule.advanceClockUntil(
                failureMessage = { "先頭付近まで自動スクロールしなかった: canScrollBackward=${listState.canScrollBackward}" },
            ) { !listState.canScrollBackward }
            composeRule.onNodeWithTag(HomeTabEditorTags.LIST).performTouchInput { up() }
        }
        composeRule.waitForIdle()
        assertTrue(vm.uiState.value.isVisible)
        assertEquals(
            listOf(HomeMode.SHORTS, HomeMode.RECOMMEND, HomeMode.RANKING, HomeMode.FOLLOW, HomeMode.TAG_WATCH),
            vm.uiState.value.draftLayout.orderedModes,
        )

        // 3. 先頭 SHORTS を末尾へ自動スクロールし、元の行が画面外へ消えても末尾へ確定すること
        scrollToMode(HomeMode.SHORTS)
        val topShortsStart = composeRule.handleOffsetInList(HomeMode.SHORTS)
        val listHeightForBottom = composeRule.listBoundsInRoot().height
        val downEdgeY = (listHeightForBottom * 0.95f).coerceAtMost(listHeightForBottom - 4f)
        val downScrollBefore = listState.scrollPositionKey()

        composeRule.withManualClock {
            composeRule.onNodeWithTag(HomeTabEditorTags.LIST).performTouchInput {
                down(topShortsStart)
                moveTo(Offset(topShortsStart.x, (topShortsStart.y + 48f).coerceAtMost(downEdgeY)))
                moveTo(Offset(topShortsStart.x, downEdgeY))
            }
            composeRule.advanceClockUntil(
                failureMessage = {
                    "下方向自動スクロールで SHORTS が画面外へ出なかった: scrollPos=${listState.scrollPositionKey()}, visible=${listState.layoutInfo.visibleItemsInfo.map { it.key }}"
                },
            ) {
                listState.scrollPositionKey() > downScrollBefore && !listState.isModeVisible(HomeMode.SHORTS)
            }
            assertFalse(listState.isModeVisible(HomeMode.SHORTS))
            composeRule.onNodeWithTag(HomeTabEditorTags.DRAG_OVERLAY).assertIsDisplayed()

            composeRule.advanceClockUntil(
                failureMessage = { "末尾付近まで自動スクロールしなかった: canScrollForward=${listState.canScrollForward}" },
            ) { !listState.canScrollForward }
            composeRule.onNodeWithTag(HomeTabEditorTags.LIST).performTouchInput { up() }
        }
        composeRule.waitForIdle()
        assertEquals(HomeTabLayout.DEFAULT_ORDER, vm.uiState.value.draftLayout.orderedModes)

        // 4. 戻る取消後の指移動・UP で再確定されないこと
        scrollToMode(HomeMode.RECOMMEND)
        val draftBeforeCancel = vm.uiState.value.draftLayout.orderedModes
        val cancelStart = composeRule.handleOffsetInList(HomeMode.RECOMMEND)
        val cancelListHeight = composeRule.listBoundsInRoot().height
        val cancelEndY = (cancelListHeight * 0.55f)
        val cancelSafeEndY = if (kotlin.math.abs(cancelEndY - cancelStart.y) > 40f) {
            cancelEndY
        } else {
            (cancelListHeight * 0.30f).coerceAtLeast(4f)
        }
        composeRule.withManualClock {
            composeRule.onNodeWithTag(HomeTabEditorTags.LIST).performTouchInput {
                down(cancelStart)
                moveTo(Offset(cancelStart.x, cancelSafeEndY))
            }
            composeRule.mainClock.advanceTimeBy(16L)
            composeRule.onNodeWithTag(HomeTabEditorTags.DRAG_OVERLAY).assertIsDisplayed()
            if (themeMode == AppThemeMode.HYPER_OS) {
                composeRule.runOnUiThread { backDispatcher?.onBackPressed() }
            } else {
                InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            }
            composeRule.mainClock.advanceTimeBy(16L)
        }
        composeRule.waitForIdle()
        assertTrue(vm.uiState.value.isVisible)
        assertTrue(composeRule.onAllNodesWithTag(HomeTabEditorTags.DRAG_OVERLAY).fetchSemanticsNodes().isEmpty())

        composeRule.onNodeWithTag(HomeTabEditorTags.LIST).performTouchInput {
            moveTo(Offset(cancelStart.x, (cancelSafeEndY + cancelStart.y) / 2f))
            up()
        }
        composeRule.waitForIdle()
        assertEquals(draftBeforeCancel, vm.uiState.value.draftLayout.orderedModes)

        // 5. 取消直後に下端へ再ドラッグし、部分表示でも行全体の中心で通過を判定する
        scrollToMode(HomeMode.RECOMMEND)
        val redragStart = composeRule.handleOffsetInList(HomeMode.RECOMMEND)
        val redragListHeight = composeRule.listBoundsInRoot().height
        val redragBottomY = (redragListHeight * 0.95f).coerceAtMost(redragListHeight - 4f)
        val redragScrollBefore = listState.scrollPositionKey()
        composeRule.withManualClock {
            composeRule.onNodeWithTag(HomeTabEditorTags.LIST).performTouchInput {
                down(redragStart)
                moveTo(Offset(redragStart.x, redragBottomY))
            }
            composeRule.advanceClockUntil(
                failureMessage = { "取消直後の再ドラッグで RANKING 中心を通過できなかった" },
            ) {
                val info = listState.layoutInfo
                val rankItem = info.visibleItemsInfo.firstOrNull { resolveHomeModeKey(it.key) == HomeMode.RANKING }
                val passedRank = rankItem != null &&
                    itemCenterInContainerY(rankItem, info.viewportStartOffset) < redragBottomY - rankItem.size * 0.25f
                listState.scrollPositionKey() > redragScrollBefore && (passedRank || !listState.canScrollForward)
            }
            composeRule.onNodeWithTag(HomeTabEditorTags.LIST).performTouchInput { up() }
        }
        composeRule.waitForIdle()
        val afterRedrag = vm.uiState.value.draftLayout.orderedModes
        assertEquals(HomeMode.RANKING, afterRedrag.first())
        assertEquals(draftBeforeCancel.drop(1), afterRedrag.filterNot { it == HomeMode.RECOMMEND })

        // 6. 上下ボタン・スイッチ操作復帰 → 保存して Fake Repository の実配置と閉鎖を確認
        scrollToMode(HomeMode.FOLLOW)
        composeRule.onNodeWithTag(HomeTabEditorTags.visibilitySwitch(HomeMode.FOLLOW)).assertIsEnabled().performClick()
        composeRule.waitForIdle()

        scrollToMode(HomeMode.RANKING)
        composeRule.onNodeWithTag(HomeTabEditorTags.moveDown(HomeMode.RANKING)).assertIsEnabled().performClick()
        composeRule.waitForIdle()

        val expectedSaved = vm.uiState.value.draftLayout
        assertEquals(listOf(afterRedrag[1], HomeMode.RANKING) + afterRedrag.drop(2), expectedSaved.orderedModes)
        composeRule.onNodeWithTag(HomeTabEditorTags.SAVE_BUTTON).assertIsEnabled().performClick()
        composeRule.waitUntil(timeoutMillis = 5_000L) { !vm.uiState.value.isVisible }
        assertFalse(vm.uiState.value.isVisible)
        assertEquals(expectedSaved, repo.storedLayout)
        assertEquals(HomeTabLayout(), vm.uiState.value.draftLayout)
    }
}
