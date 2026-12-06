package com.github.stm7128.hycohyco.ui.designsystem

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.domain.model.DarkThemeConfig
import com.github.stm7128.hycohyco.domain.model.ThemeSettings
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.LocalContentColor as MiuixLocalContentColor
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

/**
 * 現在アクティブなテーマモードを提供する CompositionLocal
 */
val LocalAppThemeMode = staticCompositionLocalOf { AppThemeMode.HYPER_OS }

/**
 * 現在のテーマ設定ドメインモデルを提供する CompositionLocal
 */
val LocalThemeSettings = staticCompositionLocalOf { ThemeSettings() }

/**
 * 現在アクティブなテーマがダーク基調かを提供する CompositionLocal
 */
val LocalIsDarkTheme = staticCompositionLocalOf { false }

/**
 * HycoHyco 統合テーマラッパー
 *
 * 設定された [themeSettings] に応じて、HyperOS (Miuix) と Material You (Material 3) の
 * テーマコンテキストを下位ツリーに途切れず提供する。
 *
 * @param themeSettings 現在のテーマ設定ドメインモデル
 * @param content テーマが適用される Composable コンテンツ
 */
@Composable
fun HycoTheme(
    themeSettings: ThemeSettings,
    content: @Composable () -> Unit
) {
    val isDark = when (themeSettings.darkThemeConfig) {
        DarkThemeConfig.FOLLOW_SYSTEM -> isSystemInDarkTheme()
        DarkThemeConfig.LIGHT -> false
        DarkThemeConfig.DARK -> true
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val insetsController = WindowCompat.getInsetsController(window, view)
                insetsController.isAppearanceLightStatusBars = !isDark
                insetsController.isAppearanceLightNavigationBars = !isDark
            }
        }
    }

    val isHyperOs = themeSettings.themeMode == AppThemeMode.HYPER_OS
    val effectiveDynamicColor = themeSettings.effectiveDynamicColor

    val miuixColorSchemeMode = when {
        isHyperOs -> if (isDark) ColorSchemeMode.Dark else ColorSchemeMode.Light
        effectiveDynamicColor -> if (isDark) ColorSchemeMode.MonetDark else ColorSchemeMode.MonetLight
        else -> if (isDark) ColorSchemeMode.Dark else ColorSchemeMode.Light
    }

    val miuixLightColors = remember { createMiuixLightColors() }
    val miuixDarkColors = remember { createMiuixDarkColors() }

    val miuixController = remember(miuixColorSchemeMode, isDark, miuixLightColors, miuixDarkColors) {
        ThemeController(
            colorSchemeMode = miuixColorSchemeMode,
            lightColors = miuixLightColors,
            darkColors = miuixDarkColors,
            isDark = isDark
        )
    }

    val context = LocalContext.current
    val baseM3Scheme = remember(isDark, themeSettings.isAmoledBlack, effectiveDynamicColor, context) {
        resolveM3BaseScheme(
            isDark = isDark,
            isAmoledBlack = themeSettings.isAmoledBlack,
            effectiveDynamicColor = effectiveDynamicColor,
            context = context
        )
    }
    val hycoColorScheme = remember(isHyperOs, isDark, baseM3Scheme) {
        createHycoColorScheme(isHyperOs, isDark, baseM3Scheme)
    }
    val effectiveM3Scheme = remember(isHyperOs, isDark, baseM3Scheme, hycoColorScheme) {
        createEffectiveM3Scheme(isHyperOs, isDark, baseM3Scheme, hycoColorScheme)
    }

    CompositionLocalProvider(
        LocalAppThemeMode provides themeSettings.themeMode,
        LocalThemeSettings provides themeSettings,
        LocalIsDarkTheme provides isDark,
        LocalHycoColors provides hycoColorScheme,
    ) {
        MiuixTheme(controller = miuixController) {
            ApplyHycoMaterialTheme(isHyperOs = isHyperOs, colorScheme = effectiveM3Scheme) {
                val miuixTextStyles = MiuixTheme.textStyles
                val materialTypography = MaterialTheme.typography
                val hycoTypography = remember(
                    themeSettings.themeMode,
                    miuixTextStyles,
                    materialTypography
                ) {
                    createHycoTypography(
                        themeMode = themeSettings.themeMode,
                        miuixTextStyles = miuixTextStyles,
                        materialTypography = materialTypography
                    )
                }
                CompositionLocalProvider(
                    LocalHycoTypography provides hycoTypography,
                    LocalContentColor provides hycoColorScheme.onBackground,
                    MiuixLocalContentColor provides hycoColorScheme.onBackground,
                    content = content
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ApplyHycoMaterialTheme(
    isHyperOs: Boolean,
    colorScheme: ColorScheme,
    content: @Composable () -> Unit,
) {
    if (isHyperOs) {
        MaterialTheme(colorScheme = colorScheme, content = content)
    } else {
        MaterialExpressiveTheme(colorScheme = colorScheme, content = content)
    }
}

/**
 * テーマ設定読込完了前のスプラッシュ／初期描画用背景色を端末テーマに連動して返す。
 */
@Composable
fun rememberInitialSplashBackgroundColor(): Color {
    val isDark = isSystemInDarkTheme()
    val context = LocalContext.current
    return remember(isDark, context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (isDark) dynamicDarkColorScheme(context).background else dynamicLightColorScheme(context).background
        } else {
            if (isDark) darkColorScheme().background else lightColorScheme().background
        }
    }
}
