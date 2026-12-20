package com.github.stm7128.hycohyco.ui.settings

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.domain.model.DarkThemeConfig
import com.github.stm7128.hycohyco.domain.model.ThemeSettings
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoDropdownPreference
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoPreferenceSection
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoSwitchPreference
import com.github.stm7128.hycohyco.ui.settings.search.BLUR_MIN_SDK
import com.github.stm7128.hycohyco.ui.settings.search.DYNAMIC_COLOR_MIN_SDK
import com.github.stm7128.hycohyco.ui.settings.search.SettingId
import com.github.stm7128.hycohyco.ui.settings.search.SettingsCatalog
import com.github.stm7128.hycohyco.ui.settings.search.SettingsCategoryId
import com.github.stm7128.hycohyco.ui.settings.search.SettingsSearchTarget
import com.github.stm7128.hycohyco.ui.settings.search.settingsSearchAnchor

private val DARK_THEME_LABELS = listOf("システム設定に従う", "ライトテーマ", "ダークテーマ")

internal data class DynamicColorPreferenceUiState(
    val isSupported: Boolean,
    val checked: Boolean,
    val enabled: Boolean,
    val summary: String,
)

/**
 * OS バージョンに応じた Dynamic Color スイッチの表示状態を返す。
 * API 31 未満では設定値を書き換えずにスイッチのみ無効化し、非対応理由を表示する。
 */
internal fun resolveDynamicColorPreferenceUi(
    sdkInt: Int,
    savedDynamicColorEnabled: Boolean,
): DynamicColorPreferenceUiState {
    val supported = sdkInt >= DYNAMIC_COLOR_MIN_SDK
    return DynamicColorPreferenceUiState(
        isSupported = supported,
        checked = if (supported) savedDynamicColorEnabled else false,
        enabled = supported,
        summary = if (supported) {
            "壁紙から抽出したカラーをアプリ全体に適用します"
        } else {
            "Android 12 以降で利用できます（現在は標準配色を使用）"
        },
    )
}

/**
 * 設定画面の外観・テーマ設定セクション
 */
@Composable
fun SettingsThemeSection(
    themeSettings: ThemeSettings,
    onThemeModeChanged: (AppThemeMode) -> Unit,
    onDarkThemeConfigChanged: (DarkThemeConfig) -> Unit,
    onDynamicColorChanged: (Boolean) -> Unit,
    onAmoledBlackChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    onBlurEnabledChanged: (Boolean) -> Unit = {}
) {
    val darkConfigIndex = DarkThemeConfig.entries.indexOf(themeSettings.darkThemeConfig).coerceAtLeast(0)

    HycoPreferenceSection(
        title = SettingsCatalog.titleOf(SettingsCategoryId.THEME),
        modifier = modifier.settingsSearchAnchor(SettingsSearchTarget.Category(SettingsCategoryId.THEME))
    ) {
        HycoSwitchPreference(
            title = SettingsCatalog.titleOf(SettingId.THEME_MODE),
            summary = if (themeSettings.themeMode == AppThemeMode.HYPER_OS) {
                "現在 HyperOS スタイルが適用されています"
            } else {
                "タップして HyperOS スタイルに切り替えます"
            },
            checked = themeSettings.themeMode == AppThemeMode.HYPER_OS,
            onCheckedChange = { isChecked ->
                onThemeModeChanged(if (isChecked) AppThemeMode.HYPER_OS else AppThemeMode.MATERIAL_YOU)
            },
            modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.THEME_MODE)),
        )

        // Dynamic Color (壁紙連動 Monet) - Material You デザイン時のみ表示
        AnimatedVisibility(visible = themeSettings.themeMode == AppThemeMode.MATERIAL_YOU) {
            val dynamicUi = resolveDynamicColorPreferenceUi(Build.VERSION.SDK_INT, themeSettings.isDynamicColor)
            HycoSwitchPreference(
                title = SettingsCatalog.titleOf(SettingId.DYNAMIC_COLOR),
                summary = dynamicUi.summary,
                checked = dynamicUi.checked,
                onCheckedChange = onDynamicColorChanged,
                enabled = dynamicUi.enabled,
                modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.DYNAMIC_COLOR)),
            )
        }

        HycoDropdownPreference(
            title = SettingsCatalog.titleOf(SettingId.DARK_THEME_CONFIG),
            items = DARK_THEME_LABELS,
            selectedIndex = darkConfigIndex,
            onSelectedIndexChange = { index ->
                DarkThemeConfig.entries.getOrNull(index)?.let(onDarkThemeConfigChanged)
            },
            modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.DARK_THEME_CONFIG)),
        )

        AnimatedVisibility(visible = themeSettings.themeMode == AppThemeMode.MATERIAL_YOU) {
            HycoSwitchPreference(
                title = SettingsCatalog.titleOf(SettingId.AMOLED_BLACK),
                summary = "ダークモード時に背景を完全な漆黒 (#000000) にします",
                checked = themeSettings.isAmoledBlack,
                onCheckedChange = onAmoledBlackChanged,
                enabled = themeSettings.darkThemeConfig != DarkThemeConfig.LIGHT,
                modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.AMOLED_BLACK)),
            )
        }

        // クロームのすりガラス効果 (Blur) - HyperOS デザイン時のみ表示
        AnimatedVisibility(visible = themeSettings.themeMode == AppThemeMode.HYPER_OS) {
            val isBlurSupported = Build.VERSION.SDK_INT >= BLUR_MIN_SDK
            HycoSwitchPreference(
                title = SettingsCatalog.titleOf(SettingId.CHROME_BLUR),
                summary = if (isBlurSupported) {
                    "トップバーとボトムバーの背面にすりガラス効果を適用します"
                } else {
                    "Android 13 以降で利用できます（現在は半透明表示）"
                },
                checked = if (isBlurSupported) themeSettings.isBlurEnabled else false,
                onCheckedChange = onBlurEnabledChanged,
                enabled = isBlurSupported,
                modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.CHROME_BLUR)),
            )
        }
    }
}
