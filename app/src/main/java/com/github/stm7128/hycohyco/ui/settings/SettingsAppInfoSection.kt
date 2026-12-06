package com.github.stm7128.hycohyco.ui.settings

import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.github.stm7128.hycohyco.R
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.domain.model.ThemeSettings
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoInfoPreference
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoPreferenceSection

/**
 * 設定画面のアプリ情報セクション
 */
@Composable
fun SettingsAppInfoSection(
    themeSettings: ThemeSettings,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val versionName = remember(context) {
        runCatching {
            val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
            pkgInfo.versionName
        }.getOrNull().orEmpty().ifBlank { "1.0.0" }
    }

    HycoPreferenceSection(
        title = "アプリ情報",
        modifier = modifier
    ) {
        HycoInfoPreference(
            title = "アプリ名",
            summary = "${stringResource(R.string.app_name)} (ハイコハイコ)"
        )
        HycoInfoPreference(
            title = "バージョン",
            summary = versionName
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
}
