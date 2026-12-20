package com.github.stm7128.hycohyco.ui.settings.search

internal const val SETTINGS_SEARCH_LIST_HEIGHT_RATIO = 0.52f
internal const val SETTINGS_SEARCH_LIST_MAX_DP = 460f
internal const val SETTINGS_SEARCH_LIST_MIN_USABLE_DP = 72f
internal const val SETTINGS_SEARCH_LIST_FALLBACK_MAX_DP = 240f
internal const val SETTINGS_SEARCH_CHROME_BASE_DP = 168f
internal const val SETTINGS_SEARCH_CHROME_FONT_GROWTH_DP = 48f

/**
 * ウィンドウ高・IME高・システムバー高・文字拡大率から検索結果リストの最大高(dp)を算出する純粋関数。
 * 狭小画面・横画面・分割画面・IME 表示中に固定最小値(180dp)で入力欄やタイトルを圧迫しないようにする。
 */
internal fun computeSettingsSearchMaxListHeightDp(
    windowHeightDp: Float,
    imeBottomDp: Float = 0f,
    systemBarsVerticalDp: Float = 0f,
    fontScale: Float = 1f,
): Float {
    if (!windowHeightDp.isFinite() || windowHeightDp <= 0f) {
        return SETTINGS_SEARCH_LIST_FALLBACK_MAX_DP
    }
    val safeIme = if (imeBottomDp.isFinite()) imeBottomDp.coerceAtLeast(0f) else 0f
    val safeBars = if (systemBarsVerticalDp.isFinite()) systemBarsVerticalDp.coerceAtLeast(0f) else 0f
    val safeFontScale = if (fontScale.isFinite()) fontScale.coerceAtLeast(1f) else 1f
    val chromeReserve = SETTINGS_SEARCH_CHROME_BASE_DP +
        (safeFontScale - 1f) * SETTINGS_SEARCH_CHROME_FONT_GROWTH_DP
    val usableHeight = (windowHeightDp - safeBars - safeIme).coerceAtLeast(0f)
    val preferredCap = (usableHeight * SETTINGS_SEARCH_LIST_HEIGHT_RATIO)
        .coerceAtMost(SETTINGS_SEARCH_LIST_MAX_DP)
    val remainingAfterChrome = (usableHeight - chromeReserve)
        .coerceAtLeast(SETTINGS_SEARCH_LIST_MIN_USABLE_DP)
    return minOf(preferredCap, remainingAfterChrome)
        .coerceAtLeast(SETTINGS_SEARCH_LIST_MIN_USABLE_DP)
}
