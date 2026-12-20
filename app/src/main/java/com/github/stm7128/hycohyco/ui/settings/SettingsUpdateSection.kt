package com.github.stm7128.hycohyco.ui.settings

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.github.stm7128.hycohyco.domain.model.AppInstallMethod
import com.github.stm7128.hycohyco.domain.model.AppUpdateCheckInterval
import com.github.stm7128.hycohyco.ui.common.AppUpdateController
import com.github.stm7128.hycohyco.ui.common.AppUpdateUiState
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoArrowPreference
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoDropdownPreference
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoPreferenceSection
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoSwitchPreference
import com.github.stm7128.hycohyco.ui.settings.search.SettingId
import com.github.stm7128.hycohyco.ui.settings.search.SettingsCatalog
import com.github.stm7128.hycohyco.ui.settings.search.SettingsCategoryId
import com.github.stm7128.hycohyco.ui.settings.search.SettingsSearchTarget
import com.github.stm7128.hycohyco.ui.settings.search.settingsSearchAnchor

/**
 * 設定画面のアップデートセクション。
 * ライフサイクル監視（ON_RESUME）とコントローラー購読は親の [SettingsAppInfoSection] で一元管理する。
 */
@Composable
internal fun SettingsUpdateSection(
    context: Context,
    updateState: AppUpdateUiState,
    appVersion: String,
    isDebuggable: Boolean,
    appUpdateController: AppUpdateController,
    modifier: Modifier = Modifier,
) {
    SettingsUpdateSectionContent(
        updateState = updateState,
        appVersion = appVersion,
        isDebuggable = isDebuggable,
        onSetAutoCheckEnabled = appUpdateController::setAutoCheckEnabled,
        onSetCheckInterval = appUpdateController::setCheckInterval,
        onSetInstallMethod = { method -> appUpdateController.setInstallMethod(method, context) },
        onCheckManually = { appUpdateController.checkManually(context) },
        onShowDebugSample = { appUpdateController.showDebugSampleSheet(context) },
        modifier = modifier,
    )
}

@Composable
internal fun SettingsUpdateSectionContent(
    updateState: AppUpdateUiState,
    appVersion: String,
    isDebuggable: Boolean,
    onSetAutoCheckEnabled: (Boolean) -> Unit,
    onSetCheckInterval: (AppUpdateCheckInterval) -> Unit,
    onSetInstallMethod: (AppInstallMethod) -> Unit,
    onCheckManually: () -> Unit,
    onShowDebugSample: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val intervalEntries = AppUpdateCheckInterval.entries
    val installMethodEntries = AppInstallMethod.entries
    val selectedAvailability = updateState.availabilityOf(updateState.installMethod)

    HycoPreferenceSection(
        title = SettingsCatalog.titleOf(SettingsCategoryId.UPDATE),
        modifier = modifier.settingsSearchAnchor(SettingsSearchTarget.Category(SettingsCategoryId.UPDATE)),
    ) {
        HycoSwitchPreference(
            title = SettingsCatalog.titleOf(SettingId.UPDATE_AUTO_CHECK),
            summary = "有効時は ${updateState.checkInterval.displayName} ごとに GitHub Releases の最新版を静かに確認します",
            checked = updateState.autoCheckEnabled,
            onCheckedChange = onSetAutoCheckEnabled,
            modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.UPDATE_AUTO_CHECK)),
        )
        HycoDropdownPreference(
            title = SettingsCatalog.titleOf(SettingId.UPDATE_CHECK_INTERVAL),
            summary = if (updateState.autoCheckEnabled) {
                "自動確認を実行する最短間隔を選択します"
            } else {
                "自動確認がオフのため無効です"
            },
            items = intervalEntries.map { it.displayName },
            selectedIndex = intervalEntries.indexOf(updateState.checkInterval).coerceAtLeast(0),
            enabled = updateState.autoCheckEnabled,
            onSelectedIndexChange = { index ->
                intervalEntries.getOrNull(index)?.let(onSetCheckInterval)
            },
            modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.UPDATE_CHECK_INTERVAL)),
        )
        HycoDropdownPreference(
            title = SettingsCatalog.titleOf(SettingId.UPDATE_INSTALL_METHOD),
            summary = if (selectedAvailability != null) {
                "${updateState.installMethod.description}（状態: ${selectedAvailability.statusLabel}）"
            } else {
                updateState.installMethod.description
            },
            items = installMethodEntries.map { it.displayName },
            selectedIndex = installMethodEntries.indexOf(updateState.installMethod).coerceAtLeast(0),
            onSelectedIndexChange = { index ->
                installMethodEntries.getOrNull(index)?.let(onSetInstallMethod)
            },
            modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.UPDATE_INSTALL_METHOD)),
        )
        HycoArrowPreference(
            title = SettingsCatalog.titleOf(SettingId.UPDATE_CHECK_NOW),
            summary = if (updateState.isChecking) {
                "最新リリースを確認しています..."
            } else {
                "現在: $appVersion（タップして最新版を確認）"
            },
            enabled = !updateState.isChecking,
            onClick = onCheckManually,
            modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.UPDATE_CHECK_NOW)),
        )
        if (isDebuggable) {
            HycoArrowPreference(
                title = "[Debug] 更新シートをサンプル表示",
                summary = "Morphe 風タイムライン・折りたたみ表示を確認します",
                onClick = onShowDebugSample,
            )
        }
    }
}
