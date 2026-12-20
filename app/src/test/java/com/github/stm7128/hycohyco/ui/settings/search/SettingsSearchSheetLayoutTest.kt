package com.github.stm7128.hycohyco.ui.settings.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [computeSettingsSearchMaxListHeightDp] の狭小画面・横画面・IME・文字拡大境界値テスト。
 */
class SettingsSearchSheetLayoutTest {

    @Test
    fun calculatesReasonableHeightOnStandardPhoneAndTablet() {
        // 標準スマートフォン縦（840dp - systemBars 64dp = 776dp）
        val phone = computeSettingsSearchMaxListHeightDp(
            windowHeightDp = 840f,
            imeBottomDp = 0f,
            systemBarsVerticalDp = 64f,
        )
        assertEquals(776f * SETTINGS_SEARCH_LIST_HEIGHT_RATIO, phone, 0.1f)

        // タブレットなど高画面では上限 460dp に制限される
        val tablet = computeSettingsSearchMaxListHeightDp(
            windowHeightDp = 1280f,
            imeBottomDp = 0f,
            systemBarsVerticalDp = 64f,
        )
        assertEquals(SETTINGS_SEARCH_LIST_MAX_DP, tablet, 0.01f)
    }

    @Test
    fun avoidsFixed180DpOverflowOnCompactLandscapeAndSplitScreen() {
        // 横画面や分割画面（360dp - 24dp = 336dp）では 180dp を強制しない
        val landscape = computeSettingsSearchMaxListHeightDp(
            windowHeightDp = 360f,
            imeBottomDp = 0f,
            systemBarsVerticalDp = 24f,
        )
        assertTrue("Expected < 180dp, got $landscape", landscape < 180f)
        assertTrue("Expected >= min usable dp, got $landscape", landscape >= SETTINGS_SEARCH_LIST_MIN_USABLE_DP)
        // ヘッダー・入力欄用の余白と合計して利用可能高を超えない
        assertTrue(landscape + SETTINGS_SEARCH_CHROME_BASE_DP <= 336f + 0.1f)
    }

    @Test
    fun shrinksFurtherWithImeAndLargeFontScaleWhileKeepingMinimumRowUsable() {
        val noIme = computeSettingsSearchMaxListHeightDp(
            windowHeightDp = 800f,
            imeBottomDp = 0f,
            systemBarsVerticalDp = 64f,
            fontScale = 1f,
        )
        val withIme = computeSettingsSearchMaxListHeightDp(
            windowHeightDp = 800f,
            imeBottomDp = 300f,
            systemBarsVerticalDp = 64f,
            fontScale = 1f,
        )
        assertTrue(withIme < noIme)
        assertTrue(withIme >= SETTINGS_SEARCH_LIST_MIN_USABLE_DP)

        // 狭い領域で文字拡大しても最小操作領域を下回らない・入力欄を圧迫しすぎない
        val compactLargeFont = computeSettingsSearchMaxListHeightDp(
            windowHeightDp = 420f,
            imeBottomDp = 0f,
            systemBarsVerticalDp = 24f,
            fontScale = 2.0f,
        )
        assertTrue(compactLargeFont < 190f)
        assertTrue(compactLargeFont >= SETTINGS_SEARCH_LIST_MIN_USABLE_DP)

        val extremeIme = computeSettingsSearchMaxListHeightDp(
            windowHeightDp = 360f,
            imeBottomDp = 260f,
            systemBarsVerticalDp = 24f,
            fontScale = 1.5f,
        )
        assertEquals(SETTINGS_SEARCH_LIST_MIN_USABLE_DP, extremeIme, 0.01f)
    }

    @Test
    fun handlesInvalidAndNonFiniteInputsSafely() {
        assertEquals(SETTINGS_SEARCH_LIST_FALLBACK_MAX_DP, computeSettingsSearchMaxListHeightDp(0f), 0.01f)
        assertEquals(SETTINGS_SEARCH_LIST_FALLBACK_MAX_DP, computeSettingsSearchMaxListHeightDp(-100f), 0.01f)
        assertEquals(SETTINGS_SEARCH_LIST_FALLBACK_MAX_DP, computeSettingsSearchMaxListHeightDp(Float.NaN), 0.01f)
        assertEquals(
            SETTINGS_SEARCH_LIST_FALLBACK_MAX_DP,
            computeSettingsSearchMaxListHeightDp(Float.POSITIVE_INFINITY),
            0.01f,
        )

        val safeInsets = computeSettingsSearchMaxListHeightDp(
            windowHeightDp = 800f,
            imeBottomDp = Float.NaN,
            systemBarsVerticalDp = -20f,
            fontScale = Float.NaN,
        )
        assertEquals(800f * SETTINGS_SEARCH_LIST_HEIGHT_RATIO, safeInsets, 0.1f)
    }
}
