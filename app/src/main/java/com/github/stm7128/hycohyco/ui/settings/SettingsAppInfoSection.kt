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
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.domain.model.ThemeSettings
import com.github.stm7128.hycohyco.ui.common.AppUpdateController
import com.github.stm7128.hycohyco.ui.common.HycoShareUtils
import com.github.stm7128.hycohyco.ui.common.openExternalWebLink
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoArrowPreference
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoInfoPreference
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoPreferenceSection
import com.github.stm7128.hycohyco.ui.settings.search.SettingId
import com.github.stm7128.hycohyco.ui.settings.search.SettingsCatalog
import com.github.stm7128.hycohyco.ui.settings.search.SettingsCategoryId
import org.koin.compose.koinInject

/**
 * 設定画面のアプリ情報・アップデート・サポート＆フィードバックセクション。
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
        HycoPreferenceSection(title = SettingsCatalog.titleOf(SettingsCategoryId.APP_INFO)) {
            HycoInfoPreference(
                title = SettingsCatalog.titleOf(SettingId.APP_INFO_NAME),
                summary = "${stringResource(R.string.app_name)} (ハイコハイコ)",
            )
            HycoInfoPreference(
                title = SettingsCatalog.titleOf(SettingId.APP_INFO_VERSION),
                summary = diagnosticInfo.appVersion,
            )
            HycoInfoPreference(
                title = SettingsCatalog.titleOf(SettingId.APP_INFO_DESIGN_SYSTEM),
                summary = if (themeSettings.themeMode == AppThemeMode.HYPER_OS) {
                    "HyperOS (miuix)"
                } else {
                    "Material You (Material 3)"
                },
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        SettingsUpdateSection(
            context = context,
            updateState = updateState,
            appVersion = diagnosticInfo.appVersion,
            isDebuggable = isDebuggable,
            appUpdateController = appUpdateController,
        )

        Spacer(modifier = Modifier.height(16.dp))

        HycoPreferenceSection(title = SettingsCatalog.titleOf(SettingsCategoryId.SUPPORT)) {
            HycoArrowPreference(
                title = SettingsCatalog.titleOf(SettingId.SUPPORT_BUG_REPORT),
                summary = "バージョン・OS・機種名を自動入力した報告フォームを開きます",
                onClick = {
                    openExternalWebLink(
                        context = context,
                        uriHandler = uriHandler,
                        url = IssueFeedbackHelper.buildBugReportUrl(diagnosticInfo),
                    )
                },
            )
            HycoArrowPreference(
                title = SettingsCatalog.titleOf(SettingId.SUPPORT_FEATURE_REQUEST),
                summary = "新機能や UI 改善のアイデアを提案するフォームを開きます",
                onClick = {
                    openExternalWebLink(
                        context = context,
                        uriHandler = uriHandler,
                        url = IssueFeedbackHelper.FEATURE_REQUEST_URL,
                    )
                },
            )
            HycoArrowPreference(
                title = SettingsCatalog.titleOf(SettingId.SUPPORT_COPY_DIAGNOSTICS),
                summary = "バージョン・OS・機種・デザイン設定のみコピーします（個人情報なし）",
                onClick = {
                    HycoShareUtils.copyToClipboard(
                        context = context,
                        label = "環境情報",
                        text = IssueFeedbackHelper.buildDiagnosticSummaryText(diagnosticInfo),
                    )
                },
            )
            HycoArrowPreference(
                title = SettingsCatalog.titleOf(SettingId.SUPPORT_OPEN_ISSUES),
                summary = "既知の不具合や改善要望の一覧を確認します",
                onClick = {
                    openExternalWebLink(
                        context = context,
                        uriHandler = uriHandler,
                        url = IssueFeedbackHelper.ISSUES_URL,
                    )
                },
            )
        }
    }
}
