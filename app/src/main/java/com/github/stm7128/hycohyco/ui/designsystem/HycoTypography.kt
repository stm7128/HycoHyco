package com.github.stm7128.hycohyco.ui.designsystem

import androidx.compose.material3.Typography as MaterialTypography
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import top.yukonga.miuix.kmp.theme.TextStyles as MiuixTextStyles

/**
 * HycoHyco 統合タイポグラフィトークン。
 *
 * HyperOS (Miuix [MiuixTextStyles]) と Material You ([MaterialTypography]) の双方で
 * 共通のセマンティック役割を公開し、機能画面からの `MaterialTheme.typography` 直接参照を不要にする。
 */
data class HycoTypography(
    val headlineMedium: TextStyle = TextStyle.Default,
    val headlineSmall: TextStyle = TextStyle.Default,
    val titleLarge: TextStyle = TextStyle.Default,
    val titleMedium: TextStyle = TextStyle.Default,
    val titleSmall: TextStyle = TextStyle.Default,
    val bodyLarge: TextStyle = TextStyle.Default,
    val bodyMedium: TextStyle = TextStyle.Default,
    val bodySmall: TextStyle = TextStyle.Default,
    val labelLarge: TextStyle = TextStyle.Default,
    val labelMedium: TextStyle = TextStyle.Default,
    val labelSmall: TextStyle = TextStyle.Default,
)

/**
 * 論理タイポグラフィロール定義（単体テスト可能）。
 */
enum class HycoTypeRole {
    HEADLINE_MEDIUM,
    HEADLINE_SMALL,
    TITLE_LARGE,
    TITLE_MEDIUM,
    TITLE_SMALL,
    BODY_LARGE,
    BODY_MEDIUM,
    BODY_SMALL,
    LABEL_LARGE,
    LABEL_MEDIUM,
    LABEL_SMALL,
}

/**
 * Miuix [MiuixTextStyles] 側の対応スロット。
 */
enum class MiuixTextStyleSlot {
    TITLE2,
    TITLE3,
    TITLE4,
    HEADLINE1,
    BODY1,
    BODY2,
    FOOTNOTE1,
    FOOTNOTE2,
}

/**
 * 各セマンティックロールを Miuix 側のテキストスタイルスロットへマッピングする純粋関数。
 */
internal fun mapHycoRoleToMiuixSlot(role: HycoTypeRole): MiuixTextStyleSlot = when (role) {
    HycoTypeRole.HEADLINE_MEDIUM -> MiuixTextStyleSlot.TITLE2
    HycoTypeRole.HEADLINE_SMALL -> MiuixTextStyleSlot.TITLE3
    HycoTypeRole.TITLE_LARGE -> MiuixTextStyleSlot.TITLE3
    HycoTypeRole.TITLE_MEDIUM -> MiuixTextStyleSlot.TITLE4
    HycoTypeRole.TITLE_SMALL -> MiuixTextStyleSlot.HEADLINE1
    HycoTypeRole.BODY_LARGE -> MiuixTextStyleSlot.BODY1
    HycoTypeRole.BODY_MEDIUM -> MiuixTextStyleSlot.BODY2
    HycoTypeRole.BODY_SMALL -> MiuixTextStyleSlot.FOOTNOTE1
    HycoTypeRole.LABEL_LARGE -> MiuixTextStyleSlot.BODY2
    HycoTypeRole.LABEL_MEDIUM -> MiuixTextStyleSlot.FOOTNOTE2
    HycoTypeRole.LABEL_SMALL -> MiuixTextStyleSlot.FOOTNOTE2
}

private fun MiuixTextStyles.resolve(slot: MiuixTextStyleSlot): TextStyle = when (slot) {
    MiuixTextStyleSlot.TITLE2 -> title2
    MiuixTextStyleSlot.TITLE3 -> title3
    MiuixTextStyleSlot.TITLE4 -> title4
    MiuixTextStyleSlot.HEADLINE1 -> headline1
    MiuixTextStyleSlot.BODY1 -> body1
    MiuixTextStyleSlot.BODY2 -> body2
    MiuixTextStyleSlot.FOOTNOTE1 -> footnote1
    MiuixTextStyleSlot.FOOTNOTE2 -> footnote2
}

/**
 * 現在のデザインシステムモードに応じた [HycoTypography] を純粋関数で構築する（JVM 単体テスト可能）。
 */
internal fun createHycoTypography(
    themeMode: AppThemeMode,
    miuixStyleResolver: (MiuixTextStyleSlot) -> TextStyle,
    materialStyleResolver: (HycoTypeRole) -> TextStyle,
): HycoTypography = when (themeMode) {
    AppThemeMode.HYPER_OS -> HycoTypography(
        headlineMedium = miuixStyleResolver(mapHycoRoleToMiuixSlot(HycoTypeRole.HEADLINE_MEDIUM)),
        headlineSmall = miuixStyleResolver(mapHycoRoleToMiuixSlot(HycoTypeRole.HEADLINE_SMALL)),
        titleLarge = miuixStyleResolver(mapHycoRoleToMiuixSlot(HycoTypeRole.TITLE_LARGE)),
        titleMedium = miuixStyleResolver(mapHycoRoleToMiuixSlot(HycoTypeRole.TITLE_MEDIUM)),
        titleSmall = miuixStyleResolver(mapHycoRoleToMiuixSlot(HycoTypeRole.TITLE_SMALL)),
        bodyLarge = miuixStyleResolver(mapHycoRoleToMiuixSlot(HycoTypeRole.BODY_LARGE)),
        bodyMedium = miuixStyleResolver(mapHycoRoleToMiuixSlot(HycoTypeRole.BODY_MEDIUM)),
        bodySmall = miuixStyleResolver(mapHycoRoleToMiuixSlot(HycoTypeRole.BODY_SMALL)),
        labelLarge = miuixStyleResolver(mapHycoRoleToMiuixSlot(HycoTypeRole.LABEL_LARGE)),
        labelMedium = miuixStyleResolver(mapHycoRoleToMiuixSlot(HycoTypeRole.LABEL_MEDIUM)),
        labelSmall = miuixStyleResolver(mapHycoRoleToMiuixSlot(HycoTypeRole.LABEL_SMALL)),
    )

    AppThemeMode.MATERIAL_YOU -> HycoTypography(
        headlineMedium = materialStyleResolver(HycoTypeRole.HEADLINE_MEDIUM),
        headlineSmall = materialStyleResolver(HycoTypeRole.HEADLINE_SMALL),
        titleLarge = materialStyleResolver(HycoTypeRole.TITLE_LARGE),
        titleMedium = materialStyleResolver(HycoTypeRole.TITLE_MEDIUM),
        titleSmall = materialStyleResolver(HycoTypeRole.TITLE_SMALL),
        bodyLarge = materialStyleResolver(HycoTypeRole.BODY_LARGE),
        bodyMedium = materialStyleResolver(HycoTypeRole.BODY_MEDIUM),
        bodySmall = materialStyleResolver(HycoTypeRole.BODY_SMALL),
        labelLarge = materialStyleResolver(HycoTypeRole.LABEL_LARGE),
        labelMedium = materialStyleResolver(HycoTypeRole.LABEL_MEDIUM),
        labelSmall = materialStyleResolver(HycoTypeRole.LABEL_SMALL),
    )
}

/**
 * 現在のデザインシステムモードに応じた [HycoTypography] を構築する。
 */
internal fun createHycoTypography(
    themeMode: AppThemeMode,
    miuixTextStyles: MiuixTextStyles,
    materialTypography: MaterialTypography,
): HycoTypography = createHycoTypography(
    themeMode = themeMode,
    miuixStyleResolver = { slot -> miuixTextStyles.resolve(slot) },
    materialStyleResolver = { role ->
        when (role) {
            HycoTypeRole.HEADLINE_MEDIUM -> materialTypography.headlineMedium
            HycoTypeRole.HEADLINE_SMALL -> materialTypography.headlineSmall
            HycoTypeRole.TITLE_LARGE -> materialTypography.titleLarge
            HycoTypeRole.TITLE_MEDIUM -> materialTypography.titleMedium
            HycoTypeRole.TITLE_SMALL -> materialTypography.titleSmall
            HycoTypeRole.BODY_LARGE -> materialTypography.bodyLarge
            HycoTypeRole.BODY_MEDIUM -> materialTypography.bodyMedium
            HycoTypeRole.BODY_SMALL -> materialTypography.bodySmall
            HycoTypeRole.LABEL_LARGE -> materialTypography.labelLarge
            HycoTypeRole.LABEL_MEDIUM -> materialTypography.labelMedium
            HycoTypeRole.LABEL_SMALL -> materialTypography.labelSmall
        }
    }
)

/**
 * 現在の [HycoTypography] を提供する CompositionLocal。
 */
val LocalHycoTypography = staticCompositionLocalOf { HycoTypography() }
