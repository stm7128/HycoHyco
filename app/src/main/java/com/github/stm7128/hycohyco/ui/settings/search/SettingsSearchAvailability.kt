package com.github.stm7128.hycohyco.ui.settings.search

import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.domain.model.DarkThemeConfig

/**
 * OS API レベル閾値（Android と純 Kotlin テストの両方から共有）。
 */
internal const val DYNAMIC_COLOR_MIN_SDK = 31 // Android 12 (API 31)
internal const val BLUR_MIN_SDK = 33 // Android 13 (API 33)

/**
 * 検索結果の表示条件を解決するためのスナップショット（生のセッション情報を含めない）。
 */
data class SettingsAvailabilityContext(
    val themeMode: AppThemeMode,
    val darkThemeConfig: DarkThemeConfig,
    val sdkInt: Int,
    val isLoggedIn: Boolean,
    val isWatchHistorySyncReady: Boolean,
    val isAutoUpdateCheckEnabled: Boolean,
)

/**
 * 条件解決後の検索結果メタ情報。
 */
data class ResolvedSettingsAvailability(
    val target: SettingsSearchTarget,
    val titleOverride: String? = null,
    val note: String? = null,
    val collapseKey: String? = null,
)

/**
 * 設定項目1件について現在のテーマ・OS・ログイン・同期状態から移動先と案内文言を解決する。
 */
fun resolveSettingsAvailability(
    entry: SettingsSearchEntry,
    context: SettingsAvailabilityContext,
): ResolvedSettingsAvailability = when (entry.condition) {
    SettingCondition.NONE -> ResolvedSettingsAvailability(
        target = SettingsSearchTarget.Item(entry.id),
    )

    SettingCondition.MATERIAL_YOU_DYNAMIC_COLOR -> when {
        // テーマ違いの場合は OS バージョン案内よりテーマ切替案内を優先する
        context.themeMode != AppThemeMode.MATERIAL_YOU -> ResolvedSettingsAvailability(
            target = SettingsSearchTarget.Item(SettingId.THEME_MODE),
            note = "Material You で表示",
        )
        context.sdkInt < DYNAMIC_COLOR_MIN_SDK -> ResolvedSettingsAvailability(
            target = SettingsSearchTarget.Item(entry.id),
            note = "Android 12 以降で利用できます",
        )
        else -> ResolvedSettingsAvailability(
            target = SettingsSearchTarget.Item(entry.id),
        )
    }

    SettingCondition.MATERIAL_YOU_AMOLED -> when {
        context.themeMode != AppThemeMode.MATERIAL_YOU -> ResolvedSettingsAvailability(
            target = SettingsSearchTarget.Item(SettingId.THEME_MODE),
            note = "Material You で表示",
        )
        context.darkThemeConfig == DarkThemeConfig.LIGHT -> ResolvedSettingsAvailability(
            target = SettingsSearchTarget.Item(entry.id),
            note = "ダークモード時に有効",
        )
        else -> ResolvedSettingsAvailability(
            target = SettingsSearchTarget.Item(entry.id),
        )
    }

    SettingCondition.HYPER_OS_BLUR -> when {
        context.themeMode != AppThemeMode.HYPER_OS -> ResolvedSettingsAvailability(
            target = SettingsSearchTarget.Item(SettingId.THEME_MODE),
            note = "HyperOS で表示",
        )
        context.sdkInt < BLUR_MIN_SDK -> ResolvedSettingsAvailability(
            target = SettingsSearchTarget.Item(entry.id),
            note = "Android 13 以降で利用できます",
        )
        else -> ResolvedSettingsAvailability(
            target = SettingsSearchTarget.Item(entry.id),
        )
    }

    SettingCondition.WATCH_HISTORY_SYNC_LOGIN_REQUIRED -> when {
        !context.isLoggedIn -> ResolvedSettingsAvailability(
            target = SettingsSearchTarget.Category(SettingsCategoryId.WATCH_HISTORY_SYNC),
            titleOverride = SettingsCategoryId.WATCH_HISTORY_SYNC.title,
            note = "ログイン後に利用できます",
            collapseKey = "category:${SettingsCategoryId.WATCH_HISTORY_SYNC.name}",
        )
        !context.isWatchHistorySyncReady -> ResolvedSettingsAvailability(
            target = SettingsSearchTarget.Category(SettingsCategoryId.WATCH_HISTORY_SYNC),
            titleOverride = SettingsCategoryId.WATCH_HISTORY_SYNC.title,
            note = "準備中・読み込み中",
            collapseKey = "category:${SettingsCategoryId.WATCH_HISTORY_SYNC.name}",
        )
        else -> ResolvedSettingsAvailability(
            target = SettingsSearchTarget.Item(entry.id),
        )
    }

    SettingCondition.UPDATE_AUTO_CHECK_ENABLED -> if (!context.isAutoUpdateCheckEnabled) {
        ResolvedSettingsAvailability(
            target = SettingsSearchTarget.Item(entry.id),
            note = "起動時の自動確認がオフのため無効",
        )
    } else {
        ResolvedSettingsAvailability(
            target = SettingsSearchTarget.Item(entry.id),
        )
    }
}

/**
 * 移動直前に、予約済みターゲットが現在の条件で実際に表示されているかを再確認する。
 * 非表示になった項目は null を返して安全に破棄する（別行の添字では代用しない）。
 */
fun resolveExecutableTarget(
    target: SettingsSearchTarget,
    context: SettingsAvailabilityContext,
): SettingsSearchTarget? = when (target) {
    is SettingsSearchTarget.Category -> target
    is SettingsSearchTarget.Item -> {
        val entry = SettingsCatalog.entryOf(target.id)
        when (entry.condition) {
            SettingCondition.MATERIAL_YOU_DYNAMIC_COLOR,
            SettingCondition.MATERIAL_YOU_AMOLED ->
                if (context.themeMode == AppThemeMode.MATERIAL_YOU) target else null
            SettingCondition.HYPER_OS_BLUR ->
                if (context.themeMode == AppThemeMode.HYPER_OS) target else null
            SettingCondition.WATCH_HISTORY_SYNC_LOGIN_REQUIRED ->
                if (context.isLoggedIn && context.isWatchHistorySyncReady) target else null
            SettingCondition.NONE,
            SettingCondition.UPDATE_AUTO_CHECK_ENABLED -> target
        }
    }
}
