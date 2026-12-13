package com.github.stm7128.hycohyco.ui.settings

import android.content.pm.ApplicationInfo
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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
import com.github.stm7128.hycohyco.ui.common.AppUpdateController
import com.github.stm7128.hycohyco.ui.common.HycoShareUtils
import com.github.stm7128.hycohyco.ui.common.openExternalWebLink
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoArrowPreference
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoDropdownPreference
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoInfoPreference
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoPreferenceSection
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoSwitchPreference
import org.koin.compose.koinInject

/**
 * 設定画面のアプリ情報およびサポート・フィードバックセクション
 */
@Composable
fun SettingsAppInfoSection(
    themeSettings: ThemeSettings,
    modifier: Modifier = Modifier,
    appUpdateController: AppUpdateController = koinInject(),
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val updateState by appUpdateController.uiState.collectAsStateWithLifecycle()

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

    Column(modifier = modifier) {
        HycoPreferenceSection(
            title = "アプリ情報"
        ) {
            HycoInfoPreference(
                title = "アプリ名",
                summary = "${stringResource(R.string.app_name)} (ハイコハイコ)"
            )
            HycoInfoPreference(
                title = "バージョン",
                summary = diagnosticInfo.appVersion
            )
            HycoInfoPreference(
                title = "デザインシステム",
                summary = if (themeSettings.themeMode == AppThemeMode.HYPER_OS) {
                    "HyperOS (miuix)"
                } else {
                    "Material You (Material 3)"
                }
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        HycoPreferenceSection(
            title = "サポート・フィードバック"
        ) {
            HycoSwitchPreference(
                title = "起動時にアップデートを確認",
                summary = "有効時は ${updateState.checkInterval.displayName} ごとに GitHub Releases の最新版を静かに確認します",
                checked = updateState.autoCheckEnabled,
                onCheckedChange = appUpdateController::setAutoCheckEnabled,
            )
            val intervalEntries = AppUpdateCheckInterval.entries
            HycoDropdownPreference(
                title = "アップデート確認間隔",
                summary = if (updateState.autoCheckEnabled) {
                    "自動確認を実行する最短間隔を選択します"
                } else {
                    "自動確認がオフのため無効です"
                },
                items = intervalEntries.map { it.displayName },
                selectedIndex = intervalEntries.indexOf(updateState.checkInterval).coerceAtLeast(0),
                enabled = updateState.autoCheckEnabled,
                onSelectedIndexChange = { index ->
                    intervalEntries.getOrNull(index)?.let(appUpdateController::setCheckInterval)
                },
            )
            val installMethodEntries = AppInstallMethod.entries
            val selectedAvailability = updateState.availabilityOf(updateState.installMethod)
            HycoDropdownPreference(
                title = "アップデート適用方式",
                summary = if (selectedAvailability != null) {
                    "${updateState.installMethod.description}（状態: ${selectedAvailability.statusLabel}）"
                } else {
                    updateState.installMethod.description
                },
                items = installMethodEntries.map { it.displayName },
                selectedIndex = installMethodEntries.indexOf(updateState.installMethod).coerceAtLeast(0),
                onSelectedIndexChange = { index ->
                    installMethodEntries.getOrNull(index)?.let { method ->
                        appUpdateController.setInstallMethod(method, context)
                    }
                },
            )
            HycoArrowPreference(
                title = "アップデートを確認",
                summary = if (updateState.isChecking) {
                    "最新リリースを確認しています..."
                } else {
                    "現在: ${diagnosticInfo.appVersion}（タップして最新版を確認）"
                },
                enabled = !updateState.isChecking,
                onClick = { appUpdateController.checkManually(context) }
            )
            if (isDebuggable) {
                HycoArrowPreference(
                    title = "[Debug] 更新シートをサンプル表示",
                    summary = "Morphe 風タイムライン・折りたたみ表示を確認します",
                    onClick = { appUpdateController.showDebugSampleSheet(context) }
                )
            }
            HycoArrowPreference(
                title = "不具合を報告 (GitHub Issues)",
                summary = "バージョン・OS・機種名を自動入力した報告フォームを開きます",
                onClick = {
                    openExternalWebLink(
                        context = context,
                        uriHandler = uriHandler,
                        url = IssueFeedbackHelper.buildBugReportUrl(diagnosticInfo),
                    )
                }
            )
            HycoArrowPreference(
                title = "機能要望・改善提案 (GitHub Issues)",
                summary = "新機能や UI 改善のアイデアを提案するフォームを開きます",
                onClick = {
                    openExternalWebLink(
                        context = context,
                        uriHandler = uriHandler,
                        url = IssueFeedbackHelper.FEATURE_REQUEST_URL,
                    )
                }
            )
            HycoArrowPreference(
                title = "報告用の環境情報をコピー",
                summary = "バージョン・OS・機種・デザイン設定のみコピーします（個人情報なし）",
                onClick = {
                    HycoShareUtils.copyToClipboard(
                        context = context,
                        label = "環境情報",
                        text = IssueFeedbackHelper.buildDiagnosticSummaryText(diagnosticInfo),
                    )
                }
            )
            HycoArrowPreference(
                title = "GitHub Issues 一覧を開く",
                summary = "既知の不具合や改善要望の一覧を確認します",
                onClick = {
                    openExternalWebLink(
                        context = context,
                        uriHandler = uriHandler,
                        url = IssueFeedbackHelper.ISSUES_URL,
                    )
                }
            )
        }
    }
}
