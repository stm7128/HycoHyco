package com.github.stm7128.hycohyco.ui.settings

import android.content.pm.ApplicationInfo
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.stm7128.hycohyco.R
import com.github.stm7128.hycohyco.domain.model.AppInstallMethod
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.domain.model.AppUpdateCheckInterval
import com.github.stm7128.hycohyco.domain.model.ThemeSettings
import com.github.stm7128.hycohyco.domain.repository.AppUpdateRepository
import com.github.stm7128.hycohyco.ui.common.AppUpdateController
import com.github.stm7128.hycohyco.ui.common.AppUpdateUiState
import com.github.stm7128.hycohyco.ui.common.HycoShareUtils
import com.github.stm7128.hycohyco.ui.common.openExternalWebLink
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoArrowPreference
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoInfoPreference
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoPreferenceSection
import com.github.stm7128.hycohyco.ui.settings.search.SettingId
import com.github.stm7128.hycohyco.ui.settings.search.SettingsCatalog
import com.github.stm7128.hycohyco.ui.settings.search.SettingsCategoryId
import com.github.stm7128.hycohyco.ui.settings.search.SettingsSearchTarget
import com.github.stm7128.hycohyco.ui.settings.search.settingsSearchAnchor
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/**
 * 設定画面のアプリ情報・アップデート・サポート＆フィードバックセクション。
 */
@Composable
fun SettingsAppInfoSection(
    themeSettings: ThemeSettings,
    modifier: Modifier = Modifier,
    onOpenOperationGuide: () -> Unit = {},
    appUpdateController: AppUpdateController = koinInject(),
    appUpdateRepository: AppUpdateRepository = koinInject(),
    crashDiagnosticsViewModel: SettingsCrashDiagnosticsViewModel = koinViewModel(),
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val updateState by appUpdateController.uiState.collectAsStateWithLifecycle()
    val crashUiState by crashDiagnosticsViewModel.uiState.collectAsStateWithLifecycle()
    val crashOverlayTag = remember { Any() }
    val changelogOverlayTag = remember { Any() }
    var isChangelogVisible by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        appUpdateController.refreshInstallAvailability(context)
    }
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                appUpdateController.refreshInstallAvailability(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val diagnosticInfo = remember(context, themeSettings.themeMode) {
        IssueFeedbackHelper.collectDiagnosticInfo(
            context = context,
            themeMode = themeSettings.themeMode,
        )
    }
    val isDebuggable = remember(context) {
        (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
    }

    SettingsAppInfoAndSupportContent(
        themeSettings = themeSettings,
        updateState = updateState,
        diagnosticInfo = diagnosticInfo,
        isDebuggable = isDebuggable,
        onSetAutoCheckEnabled = appUpdateController::setAutoCheckEnabled,
        onSetCheckInterval = appUpdateController::setCheckInterval,
        onSetInstallMethod = { method -> appUpdateController.setInstallMethod(method, context) },
        onCheckManually = { appUpdateController.checkManually(context) },
        onOpenChangelog = { isChangelogVisible = true },
        onShowDebugSample = { appUpdateController.showDebugSampleSheet(context) },
        onOpenExternalUrl = { url -> openExternalWebLink(context, uriHandler, url) },
        onCopyDiagnostics = { text ->
            HycoShareUtils.copyToClipboard(context = context, label = "環境情報", text = text)
        },
        onOpenOperationGuide = onOpenOperationGuide,
        crashDiagnosticsSummary = crashUiState.preferenceSummary,
        onOpenCrashDiagnostics = crashDiagnosticsViewModel::openSheet,
        modifier = modifier,
    )

    SettingsCrashDiagnosticsSheet(
        uiState = crashUiState,
        isDebuggable = isDebuggable,
        overlayTag = crashOverlayTag,
        onDismissRequest = crashDiagnosticsViewModel::dismissSheet,
        onSetEnabled = crashDiagnosticsViewModel::setEnabled,
        onCopyPreview = { text ->
            val currentRecord = crashUiState.recordState
            if (currentRecord is CrashDiagnosticsRecordState.Available && currentRecord.previewText == text) {
                HycoShareUtils.copyToClipboard(context = context, label = "クラッシュ診断", text = text)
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
        onDismissRequest = { isChangelogVisible = false },
        onOpenExternalUrl = { url -> openExternalWebLink(context, uriHandler, url) },
    )
}

@Composable
internal fun SettingsAppInfoAndSupportContent(
    themeSettings: ThemeSettings,
    updateState: AppUpdateUiState,
    diagnosticInfo: DiagnosticInfo,
    isDebuggable: Boolean,
    onSetAutoCheckEnabled: (Boolean) -> Unit,
    onSetCheckInterval: (AppUpdateCheckInterval) -> Unit,
    onSetInstallMethod: (AppInstallMethod) -> Unit,
    onCheckManually: () -> Unit,
    onOpenChangelog: () -> Unit = {},
    onShowDebugSample: () -> Unit,
    onOpenExternalUrl: (String) -> Unit,
    onCopyDiagnostics: (String) -> Unit,
    modifier: Modifier = Modifier,
    onOpenOperationGuide: () -> Unit = {},
    crashDiagnosticsSummary: String = "オフ（端末内保存・外部送信なし）",
    onOpenCrashDiagnostics: () -> Unit = {},
) {
    Column(modifier = modifier) {
        SettingsAppInfoCardSection(
            themeSettings = themeSettings,
            diagnosticInfo = diagnosticInfo,
            crashDiagnosticsSummary = crashDiagnosticsSummary,
            onOpenCrashDiagnostics = onOpenCrashDiagnostics,
        )
        Spacer(modifier = Modifier.height(16.dp))
        SettingsUpdateSectionContent(
            updateState = updateState,
            appVersion = diagnosticInfo.appVersion,
            isDebuggable = isDebuggable,
            onSetAutoCheckEnabled = onSetAutoCheckEnabled,
            onSetCheckInterval = onSetCheckInterval,
            onSetInstallMethod = onSetInstallMethod,
            onCheckManually = onCheckManually,
            onOpenChangelog = onOpenChangelog,
            onShowDebugSample = onShowDebugSample,
        )
        Spacer(modifier = Modifier.height(16.dp))
        SettingsSupportCardSection(
            diagnosticInfo = diagnosticInfo,
            onOpenOperationGuide = onOpenOperationGuide,
            onOpenExternalUrl = onOpenExternalUrl,
            onCopyDiagnostics = onCopyDiagnostics,
        )
    }
}

@Composable
internal fun SettingsAppInfoCardSection(
    themeSettings: ThemeSettings,
    diagnosticInfo: DiagnosticInfo,
    crashDiagnosticsSummary: String,
    onOpenCrashDiagnostics: () -> Unit,
    onCheckUpdatesShortcut: (() -> Unit)? = null,
) {
    HycoPreferenceSection(
        title = SettingsCatalog.titleOf(SettingsCategoryId.APP_INFO),
        modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Category(SettingsCategoryId.APP_INFO)),
    ) {
        HycoInfoPreference(
            title = SettingsCatalog.titleOf(SettingId.APP_INFO_NAME),
            summary = "${stringResource(R.string.app_name)} (ハイコハイコ)",
            modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.APP_INFO_NAME)),
        )
        HycoInfoPreference(
            title = SettingsCatalog.titleOf(SettingId.APP_INFO_VERSION),
            summary = diagnosticInfo.appVersion,
            modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.APP_INFO_VERSION)),
        )
        HycoInfoPreference(
            title = SettingsCatalog.titleOf(SettingId.APP_INFO_DESIGN_SYSTEM),
            summary = if (themeSettings.themeMode == AppThemeMode.HYPER_OS) {
                "HyperOS (miuix)"
            } else {
                "Material You (Material 3)"
            },
            modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.APP_INFO_DESIGN_SYSTEM)),
        )
        HycoArrowPreference(
            title = SettingsCatalog.titleOf(SettingId.APP_INFO_CRASH_DIAGNOSTICS),
            summary = crashDiagnosticsSummary,
            onClick = onOpenCrashDiagnostics,
            modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.APP_INFO_CRASH_DIAGNOSTICS)),
        )
        if (onCheckUpdatesShortcut != null) {
            HycoArrowPreference(
                title = "更新を確認",
                summary = "アップデート画面へ移動して最新バージョンを確認します",
                onClick = onCheckUpdatesShortcut,
            )
        }
    }
}

@Composable
internal fun SettingsSupportCardSection(
    diagnosticInfo: DiagnosticInfo,
    onOpenOperationGuide: () -> Unit,
    onOpenExternalUrl: (String) -> Unit,
    onCopyDiagnostics: (String) -> Unit,
) {
    HycoPreferenceSection(
        title = SettingsCatalog.titleOf(SettingsCategoryId.SUPPORT),
        modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Category(SettingsCategoryId.SUPPORT)),
    ) {
        HycoArrowPreference(
            title = SettingsCatalog.titleOf(SettingId.SUPPORT_OPERATION_GUIDE),
            summary = "ホーム編集・長押し・全画面・キュー・オフライン保存・検索の操作例を見られます",
            onClick = onOpenOperationGuide,
            modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.SUPPORT_OPERATION_GUIDE)),
        )
        HycoArrowPreference(
            title = SettingsCatalog.titleOf(SettingId.SUPPORT_BUG_REPORT),
            summary = "バージョン・OS・機種名を自動入力した報告フォームを開きます",
            onClick = { onOpenExternalUrl(IssueFeedbackHelper.buildBugReportUrl(diagnosticInfo)) },
            modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.SUPPORT_BUG_REPORT)),
        )
        HycoArrowPreference(
            title = SettingsCatalog.titleOf(SettingId.SUPPORT_FEATURE_REQUEST),
            summary = "新機能や UI 改善のアイデアを提案するフォームを開きます",
            onClick = { onOpenExternalUrl(IssueFeedbackHelper.FEATURE_REQUEST_URL) },
            modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.SUPPORT_FEATURE_REQUEST)),
        )
        HycoArrowPreference(
            title = SettingsCatalog.titleOf(SettingId.SUPPORT_COPY_DIAGNOSTICS),
            summary = "バージョン・OS・機種・デザイン設定のみコピーします（個人情報なし）",
            onClick = { onCopyDiagnostics(IssueFeedbackHelper.buildDiagnosticSummaryText(diagnosticInfo)) },
            modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.SUPPORT_COPY_DIAGNOSTICS)),
        )
        HycoArrowPreference(
            title = SettingsCatalog.titleOf(SettingId.SUPPORT_OPEN_ISSUES),
            summary = "既知の不具合や改善要望の一覧を確認します",
            onClick = { onOpenExternalUrl(IssueFeedbackHelper.ISSUES_URL) },
            modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.SUPPORT_OPEN_ISSUES)),
        )
        HycoArrowPreference(
            title = SettingsCatalog.titleOf(SettingId.SUPPORT_GITHUB_REPOSITORY),
            summary = "ソースコード・ライセンス・リリース一覧をブラウザで開きます",
            onClick = { onOpenExternalUrl(IssueFeedbackHelper.REPOSITORY_URL) },
            modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.SUPPORT_GITHUB_REPOSITORY)),
        )
    }
}
