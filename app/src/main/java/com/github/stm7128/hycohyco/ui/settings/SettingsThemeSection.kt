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

private val DARK_THEME_LABELS = listOf("システム設定に従う", "ライトテーマ", "ダークテーマ")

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
        title = "外観・テーマ設定",
        modifier = modifier
    ) {
        HycoSwitchPreference(
            title = "HyperOS デザイン",
            summary = if (themeSettings.themeMode == AppThemeMode.HYPER_OS) {
                "現在 HyperOS スタイルが適用されています"
            } else {
                "タップして HyperOS スタイルに切り替えます"
            },
            checked = themeSettings.themeMode == AppThemeMode.HYPER_OS,
            onCheckedChange = { isChecked ->
                onThemeModeChanged(if (isChecked) AppThemeMode.HYPER_OS else AppThemeMode.MATERIAL_YOU)
            }
        )

        // Dynamic Color (壁紙連動 Monet) - Material You デザイン時のみ表示
        AnimatedVisibility(visible = themeSettings.themeMode == AppThemeMode.MATERIAL_YOU) {
            HycoSwitchPreference(
                title = "Dynamic Color (壁紙連動 Monet)",
                summary = "壁紙から抽出したカラーをアプリ全体に適用します",
                checked = themeSettings.isDynamicColor,
                onCheckedChange = onDynamicColorChanged
            )
        }

        HycoDropdownPreference(
            title = "ダークモード",
            items = DARK_THEME_LABELS,
            selectedIndex = darkConfigIndex,
            onSelectedIndexChange = { index ->
                DarkThemeConfig.entries.getOrNull(index)?.let(onDarkThemeConfigChanged)
            }
        )

        AnimatedVisibility(visible = themeSettings.themeMode == AppThemeMode.MATERIAL_YOU) {
            HycoSwitchPreference(
                title = "AMOLED ピュアブラック",
                summary = "ダークモード時に背景を完全な漆黒 (#000000) にします",
                checked = themeSettings.isAmoledBlack,
                onCheckedChange = onAmoledBlackChanged,
                enabled = themeSettings.darkThemeConfig != DarkThemeConfig.LIGHT
            )
        }

        // クロームのすりガラス効果 (Blur) - HyperOS デザイン時のみ表示
        AnimatedVisibility(visible = themeSettings.themeMode == AppThemeMode.HYPER_OS) {
            val isBlurSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
            HycoSwitchPreference(
                title = "クロームのすりガラス効果 (Blur)",
                summary = if (isBlurSupported) {
                    "トップバーとボトムバーの背面にすりガラス効果を適用します"
                } else {
                    "Android 13 以降で利用できます（現在は半透明表示）"
                },
                checked = if (isBlurSupported) themeSettings.isBlurEnabled else false,
                onCheckedChange = onBlurEnabledChanged,
                enabled = isBlurSupported
            )
        }
    }
}
