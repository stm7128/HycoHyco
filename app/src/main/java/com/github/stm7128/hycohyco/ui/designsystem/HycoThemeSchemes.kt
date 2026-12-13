package com.github.stm7128.hycohyco.ui.designsystem

import android.content.Context
import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.glance.color.ColorProviders as GlanceColorProviders
import androidx.glance.material3.ColorProviders
import top.yukonga.miuix.kmp.theme.Colors as MiuixColors
import top.yukonga.miuix.kmp.theme.darkColorScheme as miuixDarkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme as miuixLightColorScheme

internal val HyperOsPrimaryBlue = Color(0xFF007AFF)
internal val HyperOsFilledButtonBlue = Color(0xFF0066CC)
internal val HyperOsFilledButtonDestructiveRed = Color(0xFFC9241D)
internal val HyperOsLightErrorRed = Color(0xFFC9241D)
internal val HyperOsDarkErrorRed = Color(0xFFFF6961)
private val AccessibleWidgetBrandBlue = HyperOsFilledButtonBlue

/**
 * Glance ウィジェット用の `< API 31` フォールバック M3 ColorProviders を生成する。
 */
fun createHycoWidgetColorProviders(): GlanceColorProviders = ColorProviders(
    light = lightColorScheme(primary = AccessibleWidgetBrandBlue, onPrimary = Color.White),
    dark = darkColorScheme(primary = AccessibleWidgetBrandBlue, onPrimary = Color.White),
)

internal fun createMiuixLightColors(): MiuixColors {
    val disabledBlue = HyperOsPrimaryBlue.copy(alpha = 0.38f)
    return miuixLightColorScheme(
        primary = HyperOsPrimaryBlue,
        onPrimary = Color.White,
        primaryVariant = HyperOsPrimaryBlue,
        onPrimaryVariant = Color.White,
        disabledPrimary = disabledBlue,
        disabledPrimaryButton = disabledBlue,
        disabledPrimarySlider = disabledBlue,
    )
}

internal fun createMiuixDarkColors(): MiuixColors {
    val disabledBlue = HyperOsPrimaryBlue.copy(alpha = 0.38f)
    // Miuix 0.9.4 純正ダーク階調 (surface=#000000, background=#242424, surfaceContainer=#242424) を維持するため
    // surface / background / surfaceContainer は上書きせずデフォルトを使用する
    return miuixDarkColorScheme(
        primary = HyperOsPrimaryBlue,
        onPrimary = Color.White,
        primaryVariant = HyperOsPrimaryBlue,
        onPrimaryVariant = Color.White,
        disabledPrimary = disabledBlue,
        disabledPrimaryButton = disabledBlue,
        disabledPrimarySlider = disabledBlue,
    )
}

internal fun resolveM3BaseScheme(
    isDark: Boolean,
    isAmoledBlack: Boolean,
    effectiveDynamicColor: Boolean,
    context: Context
): ColorScheme {
    val raw = when {
        effectiveDynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        isDark -> darkColorScheme()
        else -> lightColorScheme()
    }
    return if (isDark && isAmoledBlack) {
        raw.copy(
            background = Color.Black,
            surface = Color(0xFF0A0A0A),
            surfaceDim = Color.Black,
            surfaceBright = Color(0xFF282828),
            surfaceVariant = Color(0xFF1F1F1F),
            surfaceContainerLowest = Color.Black,
            surfaceContainerLow = Color(0xFF0D0D0D),
            surfaceContainer = Color(0xFF141414),
            surfaceContainerHigh = Color(0xFF1E1E1E),
            surfaceContainerHighest = Color(0xFF282828),
        )
    } else {
        raw
    }
}

internal fun createHycoColorScheme(
    isHyperOs: Boolean,
    isDark: Boolean,
    m3ColorScheme: ColorScheme
): HycoColorScheme {
    val nicoruAccent = if (isDark) Color(0xFFFFCA28) else Color(0xFF9A5700)
    val warningAccent = if (isDark) Color(0xFFFFAB40) else Color(0xFFB34700)
    val ownerAccent = if (isDark) Color(0xFFFF6090) else Color(0xFFC2185B)

    if (!isHyperOs) {
        return HycoColorScheme(
            primary = m3ColorScheme.primary,
            onPrimary = m3ColorScheme.onPrimary,
            background = m3ColorScheme.background,
            onBackground = m3ColorScheme.onBackground,
            onBackgroundVariant = m3ColorScheme.onSurfaceVariant,
            surface = m3ColorScheme.surface,
            onSurface = m3ColorScheme.onSurface,
            onSurfaceVariant = m3ColorScheme.onSurfaceVariant,
            surfaceContainer = m3ColorScheme.surfaceContainer,
            outline = m3ColorScheme.outline,
            error = m3ColorScheme.error,
            nicoruAccent = nicoruAccent,
            warningAccent = warningAccent,
            ownerAccent = ownerAccent,
        )
    }
    val bg = if (isDark) Color.Black else Color(0xFFF7F7F7)
    val surf = if (isDark) Color(0xFF242424) else Color.White
    val surfCont = if (isDark) Color(0xFF2E2E30) else Color(0xFFF2F2F7)
    val onSurfVar = if (isDark) Color(0xFF9E9E9E) else Color(0xFF757575)
    return HycoColorScheme(
        primary = HyperOsPrimaryBlue,
        onPrimary = Color.White,
        background = bg,
        onBackground = if (isDark) Color(0xFFEBEBEB) else Color(0xFF1A1A1A),
        onBackgroundVariant = onSurfVar,
        surface = surf,
        onSurface = if (isDark) Color(0xFFF2F2F2) else Color(0xFF202020),
        onSurfaceVariant = onSurfVar,
        surfaceContainer = surfCont,
        outline = if (isDark) Color(0xFF404040) else Color(0xFFD9D9D9),
        error = if (isDark) HyperOsDarkErrorRed else HyperOsLightErrorRed,
        nicoruAccent = nicoruAccent,
        warningAccent = warningAccent,
        ownerAccent = ownerAccent,
    )
}

internal fun createEffectiveM3Scheme(
    isHyperOs: Boolean,
    isDark: Boolean,
    m3ColorScheme: ColorScheme,
    hycoColorScheme: HycoColorScheme
): ColorScheme {
    if (!isHyperOs) return m3ColorScheme
    val elevatedSurf = if (isDark) Color(0xFF2E2E2E) else Color(0xFFE8E8E8)
    val highestSurf = if (isDark) Color(0xFF383838) else Color(0xFFE0E0E0)
    val outlineVariantColor = if (isDark) Color(0xFF2F2F2F) else Color(0xFFE8E8E8)
    return m3ColorScheme.copy(
        primary = hycoColorScheme.primary,
        onPrimary = Color.White,
        primaryContainer = if (isDark) hycoColorScheme.primary.copy(alpha = 0.28f) else Color(0xFFDCEEFF),
        onPrimaryContainer = if (isDark) Color.White else Color(0xFF004999),
        inversePrimary = if (isDark) Color(0xFF004999) else Color(0xFF82C2FF),
        secondary = hycoColorScheme.primary,
        onSecondary = Color.White,
        secondaryContainer = if (isDark) hycoColorScheme.primary.copy(alpha = 0.20f) else Color(0xFFE6F2FF),
        onSecondaryContainer = hycoColorScheme.onSurface,
        tertiary = hycoColorScheme.onSurfaceVariant,
        onTertiary = hycoColorScheme.surface,
        surface = hycoColorScheme.surface,
        onSurface = hycoColorScheme.onSurface,
        surfaceVariant = hycoColorScheme.surfaceContainer,
        onSurfaceVariant = hycoColorScheme.onSurfaceVariant,
        surfaceTint = hycoColorScheme.primary,
        surfaceDim = if (isDark) Color.Black else Color(0xFFEAEAEA),
        surfaceBright = elevatedSurf,
        surfaceContainerLowest = hycoColorScheme.background,
        surfaceContainerLow = hycoColorScheme.surface,
        surfaceContainer = hycoColorScheme.surfaceContainer,
        surfaceContainerHigh = elevatedSurf,
        surfaceContainerHighest = highestSurf,
        inverseSurface = if (isDark) Color(0xFFEDEDED) else Color(0xFF262626),
        inverseOnSurface = if (isDark) Color(0xFF1F1F1F) else Color.White,
        background = hycoColorScheme.background,
        onBackground = hycoColorScheme.onBackground,
        outline = hycoColorScheme.outline,
        outlineVariant = outlineVariantColor,
        error = hycoColorScheme.error,
        onError = Color.White,
        errorContainer = if (isDark) Color(0xFF93000A) else Color(0xFFFFDAD6),
        onErrorContainer = if (isDark) Color(0xFFFFDAD6) else Color(0xFF410002),
        scrim = Color.Black,
    )
}
