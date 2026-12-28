package com.github.stm7128.hycohyco.ui.settings

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.UriHandler
import com.github.stm7128.hycohyco.domain.model.PlayerGestureMode
import com.github.stm7128.hycohyco.domain.model.QualityPreference
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.repository.AppUpdateRepository
import com.github.stm7128.hycohyco.domain.repository.AuthRepository
import com.github.stm7128.hycohyco.ui.common.HycoShareUtils
import com.github.stm7128.hycohyco.ui.common.openExternalWebLink
import com.github.stm7128.hycohyco.ui.guide.GuideEntryContext
import com.github.stm7128.hycohyco.ui.guide.OperationGuideSheet
import com.github.stm7128.hycohyco.ui.settings.search.SettingsSearchSheet
import com.github.stm7128.hycohyco.ui.settings.search.SettingsSearchStateHolder
import com.github.stm7128.hycohyco.ui.settings.search.SettingsSearchUiState

/**
 * 設定画面で常時マウントするオーバーレイ群（タブ編集・検索・ガイド・クラッシュ診断・更新履歴・アカウント・画質）。
 */
@Composable
internal fun SettingsScreenOverlays(
    context: Context,
    uriHandler: UriHandler,
    gestureMode: PlayerGestureMode,
    diagnosticInfo: DiagnosticInfo,
    isDebuggable: Boolean,
    authRepository: AuthRepository,
    appUpdateRepository: AppUpdateRepository,
    homeTabEditorViewModel: HomeTabEditorViewModel,
    crashDiagnosticsViewModel: SettingsCrashDiagnosticsViewModel,
    crashUiState: SettingsCrashDiagnosticsUiState,
    searchStateHolder: SettingsSearchStateHolder,
    searchUiState: SettingsSearchUiState,
    searchOverlayTag: Any,
    guideOverlayTag: Any,
    crashOverlayTag: Any,
    changelogOverlayTag: Any,
    isGuideVisible: Boolean,
    isChangelogVisible: Boolean,
    isLoginSheetVisible: Boolean,
    profileUserId: Long?,
    activeQualitySheet: QualitySheetTarget?,
    defaultQualityWifi: QualityPreference,
    defaultQualityCellular: QualityPreference,
    onGuideDismissRequest: () -> Unit,
    onGuideDismissFinished: () -> Unit,
    onDismissChangelog: () -> Unit,
    onDismissLoginSheet: () -> Unit,
    onDismissProfile: () -> Unit,
    onSelectQuality: (QualitySheetTarget, QualityPreference) -> Unit,
    onDismissQualitySheet: () -> Unit,
    onPlayVideo: (String) -> Unit,
    onOpenShort: (String, List<VideoSummary>) -> Unit,
) {
    HomeTabEditorOverlay(viewModel = homeTabEditorViewModel)

    SettingsSearchSheet(
        uiState = searchUiState,
        onQueryChange = searchStateHolder::updateQuery,
        onClearQuery = searchStateHolder::clearQuery,
        onSelectTarget = searchStateHolder::selectTarget,
        onDismissRequest = searchStateHolder::dismissSheet,
        onDismissFinished = searchStateHolder::onSheetDismissFinished,
        overlayTag = searchOverlayTag,
    )

    OperationGuideSheet(
        visible = isGuideVisible,
        entryContext = GuideEntryContext.SETTINGS,
        gestureMode = gestureMode,
        onDismissRequest = onGuideDismissRequest,
        onDismissFinished = onGuideDismissFinished,
        overlayTag = guideOverlayTag,
    )

    SettingsCrashDiagnosticsSheet(
        uiState = crashUiState,
        isDebuggable = isDebuggable,
        overlayTag = crashOverlayTag,
        onDismissRequest = crashDiagnosticsViewModel::dismissSheet,
        onSetEnabled = crashDiagnosticsViewModel::setEnabled,
        onCopyPreview = { text ->
            val record = crashUiState.recordState
            if (record is CrashDiagnosticsRecordState.Available && record.previewText == text) {
                HycoShareUtils.copyToClipboard(context, "クラッシュ診断", text)
                crashDiagnosticsViewModel.onPreviewCopied()
            }
        },
        onRequestDelete = crashDiagnosticsViewModel::requestDeleteConfirm,
        onConfirmDelete = crashDiagnosticsViewModel::deleteRecord,
        onDismissDeleteConfirm = crashDiagnosticsViewModel::dismissDeleteConfirm,
        onRetryPendingDelete = crashDiagnosticsViewModel::retryPendingDelete,
        onRefresh = crashDiagnosticsViewModel::refresh,
        onCreateDebugSample = crashDiagnosticsViewModel::createDebugSample,
    )

    SettingsChangelogSheetHost(
        visible = isChangelogVisible,
        appUpdateRepository = appUpdateRepository,
        currentVersion = diagnosticInfo.appVersion,
        overlayTag = changelogOverlayTag,
        onDismissRequest = onDismissChangelog,
        onOpenExternalUrl = { url -> openExternalWebLink(context, uriHandler, url) },
    )

    SettingsAccountOverlays(
        isLoginSheetVisible = isLoginSheetVisible,
        profileUserId = profileUserId,
        authRepository = authRepository,
        onDismissLoginSheet = onDismissLoginSheet,
        onLoginSuccess = onDismissLoginSheet,
        onDismissProfile = onDismissProfile,
        onPlayVideo = onPlayVideo,
        onOpenShort = onOpenShort,
    )

    SettingsQualitySheetOverlay(
        activeTarget = activeQualitySheet,
        defaultQualityWifi = defaultQualityWifi,
        defaultQualityCellular = defaultQualityCellular,
        onSelectQuality = onSelectQuality,
        onDismissRequest = onDismissQualitySheet,
    )
}
