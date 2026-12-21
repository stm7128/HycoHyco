package com.github.stm7128.hycohyco.ui.setup

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.domain.model.HomeMode
import com.github.stm7128.hycohyco.domain.model.HomeTabLayout
import com.github.stm7128.hycohyco.domain.model.PlayerGestureMode
import com.github.stm7128.hycohyco.domain.model.ThemeSettings
import com.github.stm7128.hycohyco.domain.repository.ThemeRepository
import com.github.stm7128.hycohyco.ui.FirstLaunchUiState
import com.github.stm7128.hycohyco.ui.THEME_SETTINGS_OBSERVATION_ERROR_MESSAGE
import com.github.stm7128.hycohyco.ui.ThemeUiState
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.guide.GuideItemId
import com.github.stm7128.hycohyco.ui.guide.OperationGuideTags
import com.github.stm7128.hycohyco.ui.settings.HomeTabEditorViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.koin.compose.KoinIsolatedContext
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.koinApplication
import org.koin.dsl.module

/**
 * M73-F2-B01: 監視復旧バナーの表示・非表示切り替え時における
 * ThemeStartupGate 配下の Composition 同一性・remember・DisposableEffect・
 * 初回セットアップ（操作ガイド・ホームタブ編集下書き・保存中 Job）維持を検証する Compose AndroidTest（端末未実行）。
 */
class ThemeStartupGateAndroidTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun mainContentPreservesRememberAndDisposableEffectAcrossBannerTransitions() {
        var uiState by mutableStateOf<ThemeUiState>(
            ThemeUiState.Success(
                settings = ThemeSettings(themeMode = AppThemeMode.HYPER_OS, isFirstLaunchCompleted = true),
            )
        )
        var retryClicks = 0
        var effectCreateCount = 0
        var effectDisposeCount = 0
        var latestRememberedCounter = -1
        var rememberedCounterIncrement: (() -> Unit)? = null

        composeRule.setContent {
            ThemeStartupGate(
                uiState = uiState,
                firstLaunchState = FirstLaunchUiState(),
                gestureMode = PlayerGestureMode.FULLSCREEN_ONLY,
                onRetryLoad = { retryClicks++ },
                onSelectDraftThemeMode = {},
                onConfirmFirstLaunch = {},
            ) {
                var localCounter by remember { mutableIntStateOf(0) }
                rememberedCounterIncrement = { localCounter++ }
                latestRememberedCounter = localCounter

                DisposableEffect(Unit) {
                    effectCreateCount++
                    onDispose { effectDisposeCount++ }
                }

                Column {
                    HycoText(text = "main-counter=$localCounter")
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.runOnIdle { rememberedCounterIncrement?.invoke(); rememberedCounterIncrement?.invoke() }
        composeRule.waitForIdle()
        assertEquals(2, latestRememberedCounter)
        assertEquals(1, effectCreateCount)
        assertEquals(0, effectDisposeCount)
        composeRule.onNodeWithTag(ThemeObservationBannerTags.BANNER).assertDoesNotExist()

        // 正常 → 監視エラー（バナー表示）
        uiState = ThemeUiState.Success(
            settings = ThemeSettings(themeMode = AppThemeMode.HYPER_OS, isFirstLaunchCompleted = true),
            observationError = THEME_SETTINGS_OBSERVATION_ERROR_MESSAGE,
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(ThemeObservationBannerTags.BANNER).assertIsDisplayed()
        assertEquals(2, latestRememberedCounter)
        assertEquals(1, effectCreateCount)
        assertEquals(0, effectDisposeCount)

        // 連続した監視エラー通知・手動再試行
        composeRule.onNodeWithTag(ThemeObservationBannerTags.RETRY_BUTTON).performClick()
        assertEquals(1, retryClicks)
        uiState = ThemeUiState.Success(
            settings = ThemeSettings(themeMode = AppThemeMode.HYPER_OS, isFirstLaunchCompleted = true),
            observationError = THEME_SETTINGS_OBSERVATION_ERROR_MESSAGE,
            isRetryingObservation = true,
        )
        composeRule.waitForIdle()
        assertEquals(2, latestRememberedCounter)
        assertEquals(1, effectCreateCount)
        assertEquals(0, effectDisposeCount)

        uiState = ThemeUiState.Success(
            settings = ThemeSettings(themeMode = AppThemeMode.HYPER_OS, isFirstLaunchCompleted = true),
            observationError = "再試行が中断されました",
            isRetryingObservation = false,
        )
        composeRule.waitForIdle()
        assertEquals(2, latestRememberedCounter)
        assertEquals(1, effectCreateCount)
        assertEquals(0, effectDisposeCount)

        // 監視エラー → 正常復旧（バナー非表示）
        uiState = ThemeUiState.Success(
            settings = ThemeSettings(themeMode = AppThemeMode.HYPER_OS, isFirstLaunchCompleted = true),
            observationError = null,
            isRetryingObservation = false,
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(ThemeObservationBannerTags.BANNER).assertDoesNotExist()
        assertEquals(2, latestRememberedCounter)
        assertEquals(1, effectCreateCount)
        assertEquals(0, effectDisposeCount)
    }

    @Test
    fun firstLaunchKeepsGuideStateAndHomeTabDraftAndSavingJobAcrossBannerAndTransitionsToMain() {
        val saveGate = CompletableDeferred<Unit>()
        val repo = GateableThemeRepository(saveGate)
        val editorVm = HomeTabEditorViewModel(repo)
        val koinApp = koinApplication {
            modules(module { viewModel { editorVm } })
        }
        var uiState by mutableStateOf<ThemeUiState>(
            ThemeUiState.Success(
                settings = ThemeSettings(themeMode = AppThemeMode.HYPER_OS, isFirstLaunchCompleted = false),
            )
        )
        val firstLaunchState = FirstLaunchUiState(draftThemeMode = AppThemeMode.MATERIAL_YOU)
        var mainEffectCreateCount = 0

        try {
            composeRule.setContent {
                KoinIsolatedContext(context = koinApp) {
                    ThemeStartupGate(
                        uiState = uiState,
                        firstLaunchState = firstLaunchState,
                        gestureMode = PlayerGestureMode.FULLSCREEN_ONLY,
                        onRetryLoad = {},
                        onSelectDraftThemeMode = {},
                        onConfirmFirstLaunch = {},
                    ) {
                        DisposableEffect(Unit) {
                            mainEffectCreateCount++
                            onDispose {}
                        }
                        HycoText(text = "main-screen-ready")
                    }
                }
            }
            composeRule.waitForIdle()

            // 初回セットアップ画面で操作ガイドを開いて項目を展開
            composeRule.onNodeWithTag(OperationGuideTags.FIRST_LAUNCH_GUIDE_BUTTON).performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag(OperationGuideTags.itemHeader(GuideItemId.HOME_TABS)).performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag(OperationGuideTags.itemBody(GuideItemId.HOME_TABS)).assertIsDisplayed()

            // バナー表示 → 復旧でも操作ガイドのシートと展開状態が維持される
            uiState = ThemeUiState.Success(
                settings = ThemeSettings(themeMode = AppThemeMode.HYPER_OS, isFirstLaunchCompleted = false),
                observationError = THEME_SETTINGS_OBSERVATION_ERROR_MESSAGE,
            )
            composeRule.waitForIdle()
            composeRule.onNodeWithTag(ThemeObservationBannerTags.BANNER).assertIsDisplayed()
            composeRule.onNodeWithTag(OperationGuideTags.itemBody(GuideItemId.HOME_TABS)).assertIsDisplayed()

            uiState = ThemeUiState.Success(
                settings = ThemeSettings(themeMode = AppThemeMode.HYPER_OS, isFirstLaunchCompleted = false),
                observationError = null,
            )
            composeRule.waitForIdle()
            composeRule.onNodeWithTag(ThemeObservationBannerTags.BANNER).assertDoesNotExist()
            composeRule.onNodeWithTag(OperationGuideTags.itemBody(GuideItemId.HOME_TABS)).assertIsDisplayed()

            // ホームタブ編集の下書き・保存中 Job がバナー表示で破棄・キャンセルされない
            composeRule.runOnIdle {
                editorVm.openEditor()
            }
            composeRule.waitForIdle()
            composeRule.runOnIdle {
                editorVm.setModeVisible(HomeMode.RANKING, false)
                assertTrue(HomeMode.RANKING in editorVm.uiState.value.draftLayout.hiddenModes)
            }

            uiState = ThemeUiState.Success(
                settings = ThemeSettings(themeMode = AppThemeMode.HYPER_OS, isFirstLaunchCompleted = false),
                observationError = THEME_SETTINGS_OBSERVATION_ERROR_MESSAGE,
            )
            composeRule.waitForIdle()
            assertTrue(editorVm.uiState.value.isVisible)
            assertTrue(HomeMode.RANKING in editorVm.uiState.value.draftLayout.hiddenModes)

            // 保存中 Job 開始後にバナーを非表示 → 再表示してもキャンセルされない
            composeRule.runOnIdle { editorVm.save() }
            composeRule.waitForIdle()
            assertTrue(editorVm.uiState.value.isSaving)

            uiState = ThemeUiState.Success(
                settings = ThemeSettings(themeMode = AppThemeMode.HYPER_OS, isFirstLaunchCompleted = false),
                observationError = null,
            )
            composeRule.waitForIdle()
            assertTrue(editorVm.uiState.value.isSaving)
            assertFalse(repo.saveCancelled)

            saveGate.complete(Unit)
            composeRule.waitForIdle()
            assertFalse(editorVm.uiState.value.isVisible)
            assertTrue(HomeMode.RANKING in repo.storedLayout.hiddenModes)

            // 正規の初回完了遷移ではメイン画面へ切り替わる
            uiState = ThemeUiState.Success(
                settings = ThemeSettings(themeMode = AppThemeMode.MATERIAL_YOU, isFirstLaunchCompleted = true),
            )
            composeRule.waitForIdle()
            assertEquals(1, mainEffectCreateCount)
        } finally {
            koinApp.close()
        }
    }

    private class GateableThemeRepository(
        private val saveGate: CompletableDeferred<Unit>,
    ) : ThemeRepository {
        var storedLayout: HomeTabLayout = HomeTabLayout()
        var saveCancelled: Boolean = false
        private val settingsFlow = MutableStateFlow(ThemeSettings())
        override val themeSettings: Flow<ThemeSettings> = settingsFlow
        override val themeSettingsStrict: Flow<ThemeSettings> = settingsFlow
        override val homeTabLayout: Flow<HomeTabLayout> = settingsFlow.map { it.homeTabLayout }
        override suspend fun setThemeMode(mode: AppThemeMode) = Unit
        override suspend fun setDarkThemeConfig(config: com.github.stm7128.hycohyco.domain.model.DarkThemeConfig) = Unit
        override suspend fun setDynamicColor(enabled: Boolean) = Unit
        override suspend fun setAmoledBlack(enabled: Boolean) = Unit
        override suspend fun setBlurEnabled(enabled: Boolean) = Unit
        override suspend fun completeFirstLaunch(themeMode: AppThemeMode): Result<Unit> = Result.success(Unit)
        override suspend fun setDefaultHomeMode(mode: HomeMode) = Unit
        override suspend fun loadHomeTabLayout(): Result<HomeTabLayout> = Result.success(storedLayout)
        override suspend fun saveHomeTabLayout(
            layout: HomeTabLayout,
            expectedBaseLayout: HomeTabLayout?,
        ): Result<HomeTabLayout> {
            return try {
                saveGate.await()
                val resolved = HomeTabLayout.resolve(layout.orderedModes, layout.hiddenModes, layout.defaultHomeMode)
                storedLayout = resolved
                Result.success(resolved)
            } catch (ce: kotlinx.coroutines.CancellationException) {
                saveCancelled = true
                throw ce
            }
        }
    }
}
