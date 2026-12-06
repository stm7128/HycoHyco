package com.github.stm7128.hycohyco.ui.designsystem

import android.app.Activity
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import top.yukonga.miuix.kmp.theme.LocalContentColor as MiuixLocalContentColor
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * プレイヤー全画面表示時などに用いる局所ダークテーマスコープ。
 *
 * Window のステータスバー／ナビゲーションバー `SideEffect` を実行せず、
 * 親から受け継ぐ [LocalThemeSettings]（AMOLED・Dynamic Color 設定）を反映したダークテーマを適用する。
 * [enabled] を切り替え対象にしてもツリー階層・Compose スロットテーブルを保持するため、
 * 条件分岐せずに単一箇所へ常設する。
 *
 * @param enabled true のとき局所ダークテーマを上書きし、false のとき親テーマ値を透過する
 * @param content 配下の Composable コンテンツ
 */
@Composable
fun HycoDarkThemeScope(
    enabled: Boolean = true,
    content: @Composable () -> Unit
) {
    val settings = LocalThemeSettings.current
    val parentHycoColors = LocalHycoColors.current
    val parentMiuixColors = MiuixTheme.colorScheme
    val parentM3Scheme = MaterialTheme.colorScheme
    val context = LocalContext.current

    val isHyperOs = settings.themeMode == AppThemeMode.HYPER_OS

    val darkMiuixColors = remember {
        createMiuixDarkColors()
    }
    val darkM3Base = remember(settings.isAmoledBlack, settings.effectiveDynamicColor, context) {
        resolveM3BaseScheme(
            isDark = true,
            isAmoledBlack = settings.isAmoledBlack,
            effectiveDynamicColor = settings.effectiveDynamicColor,
            context = context
        )
    }
    val parentIsDark = LocalIsDarkTheme.current
    val view = LocalView.current

    if (enabled && !view.isInEditMode) {
        SideEffect {
            (view.context as? Activity)?.window?.let { window ->
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = false
                controller.isAppearanceLightNavigationBars = false
            }
        }
        DisposableEffect(view, parentIsDark) {
            onDispose {
                (view.context as? Activity)?.window?.let { window ->
                    val controller = WindowCompat.getInsetsController(window, view)
                    controller.isAppearanceLightStatusBars = !parentIsDark
                    controller.isAppearanceLightNavigationBars = !parentIsDark
                }
            }
        }
    }

    val darkHycoColors = remember(isHyperOs, darkM3Base) {
        createHycoColorScheme(
            isHyperOs = isHyperOs,
            isDark = true,
            m3ColorScheme = darkM3Base
        )
    }
    val darkEffectiveM3 = remember(isHyperOs, darkM3Base, darkHycoColors) {
        createEffectiveM3Scheme(
            isHyperOs = isHyperOs,
            isDark = true,
            m3ColorScheme = darkM3Base,
            hycoColorScheme = darkHycoColors
        )
    }

    val targetHycoColors = if (enabled) darkHycoColors else parentHycoColors
    val targetMiuixColors = if (enabled) darkMiuixColors else parentMiuixColors
    val targetM3Scheme = if (enabled) darkEffectiveM3 else parentM3Scheme
    val targetContentColor = if (enabled) darkHycoColors.onBackground else LocalContentColor.current
    val targetMiuixContentColor = if (enabled) darkHycoColors.onBackground else MiuixLocalContentColor.current

    val targetIsDark = if (enabled) true else parentIsDark

    CompositionLocalProvider(
        LocalHycoColors provides targetHycoColors,
        LocalIsDarkTheme provides targetIsDark
    ) {
        MiuixTheme(colors = targetMiuixColors) {
            ApplyHycoMaterialTheme(isHyperOs = isHyperOs, colorScheme = targetM3Scheme) {
                CompositionLocalProvider(
                    LocalContentColor provides targetContentColor,
                    MiuixLocalContentColor provides targetMiuixContentColor,
                    content = content
                )
            }
        }
    }
}
