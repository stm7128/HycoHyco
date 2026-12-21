package com.github.stm7128.hycohyco.ui.setup

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.domain.model.PlayerGestureMode
import com.github.stm7128.hycohyco.domain.model.ThemeSettings
import com.github.stm7128.hycohyco.ui.FirstLaunchUiState
import com.github.stm7128.hycohyco.ui.ThemeUiState
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.rememberInitialSplashBackgroundColor
import com.github.stm7128.hycohyco.ui.settings.HomeTabEditorOverlay
import com.github.stm7128.hycohyco.ui.settings.HomeTabEditorViewModel
import org.koin.compose.viewmodel.koinViewModel

/**
 * 起動時の設定読込・初回セットアップ・メイン画面の切替ゲート。
 *
 * 未完了時は [FirstLaunchHost] だけを草稿テーマで包み、メイン画面は常に永続済みテーマを使う。
 */
@Composable
fun ThemeStartupGate(
    uiState: ThemeUiState,
    firstLaunchState: FirstLaunchUiState,
    gestureMode: PlayerGestureMode?,
    onRetryLoad: () -> Unit,
    onSelectDraftThemeMode: (AppThemeMode) -> Unit,
    onConfirmFirstLaunch: () -> Unit,
    mainContent: @Composable (ThemeSettings) -> Unit,
) {
    when (uiState) {
        is ThemeUiState.Loading -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(rememberInitialSplashBackgroundColor())
            )
        }

        is ThemeUiState.LoadError -> {
            ThemeSetupLoadErrorScreen(
                message = uiState.message,
                isRetrying = uiState.isRetrying,
                onRetry = onRetryLoad,
            )
        }

        is ThemeUiState.Success -> {
            val observationError = uiState.observationError
            val content: @Composable () -> Unit = {
                Crossfade(
                    targetState = uiState.settings.isFirstLaunchCompleted,
                    label = "FirstLaunchTransition",
                ) { isCompleted ->
                    if (isCompleted) {
                        HycoTheme(themeSettings = uiState.settings) {
                            mainContent(uiState.settings)
                        }
                    } else {
                        FirstLaunchHost(
                            persistedSettings = uiState.settings,
                            firstLaunchState = firstLaunchState,
                            gestureMode = gestureMode,
                            onSelectDraftThemeMode = onSelectDraftThemeMode,
                            onConfirm = onConfirmFirstLaunch,
                        )
                    }
                }
            }
            if (observationError == null) {
                content()
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    HycoTheme(themeSettings = uiState.settings) {
                        ThemeObservationRetryBanner(
                            message = observationError,
                            isRetrying = uiState.isRetryingObservation,
                            onRetry = onRetryLoad,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        content()
                    }
                }
            }
        }
    }
}

/**
 * 初回セットアップ画面専用のライブテーマプレビュー境界。
 *
 * 初回画面で選択した未確定のテーマ草稿 (`draftThemeMode`) を
 * 初回セットアップ画面配下だけに適用し、メイン画面や永続ストアへ漏らさない。
 */
@Composable
fun FirstLaunchHost(
    persistedSettings: ThemeSettings,
    firstLaunchState: FirstLaunchUiState,
    gestureMode: PlayerGestureMode?,
    onSelectDraftThemeMode: (AppThemeMode) -> Unit,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    homeTabEditorViewModel: HomeTabEditorViewModel = koinViewModel(),
) {
    val previewMode = firstLaunchState.draftThemeMode ?: persistedSettings.themeMode
    val previewSettings = persistedSettings.copy(themeMode = previewMode)
    val editorUiState by homeTabEditorViewModel.uiState.collectAsStateWithLifecycle()

    DisposableEffect(homeTabEditorViewModel) {
        onDispose { homeTabEditorViewModel.forceResetOnDispose() }
    }

    HycoTheme(themeSettings = previewSettings) {
        FirstLaunchScreen(
            themeSettings = previewSettings,
            gestureMode = gestureMode,
            isSaving = firstLaunchState.isSaving,
            saveError = firstLaunchState.saveError,
            onSelectThemeMode = onSelectDraftThemeMode,
            onConfirm = onConfirm,
            onOpenHomeTabEditor = {
                if (!firstLaunchState.isSaving) {
                    homeTabEditorViewModel.openEditor()
                }
            },
            isHomeTabEditorVisible = editorUiState.isVisible,
            homeTabEditorOverlay = { overlayTag ->
                HomeTabEditorOverlay(
                    viewModel = homeTabEditorViewModel,
                    overlayTag = overlayTag,
                    headerNote = "タブ配置の保存は、初回セットアップの完了とは独立して反映されます。",
                )
            },
            modifier = modifier,
        )
    }
}
