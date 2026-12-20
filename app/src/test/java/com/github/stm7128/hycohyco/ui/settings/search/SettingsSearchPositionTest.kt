package com.github.stm7128.hycohyco.ui.settings.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * スクロール座標丸めと1回限り補正判定の単体テスト。
 */
class SettingsSearchPositionTest {

    @Test
    fun clampsTopMiddleBottomAndNonFiniteCoordinatesSafely() {
        assertEquals(0, computeSettingsScrollTargetPx(anchorTopPx = -120f, maxScrollPx = 1000))
        assertEquals(0, computeSettingsScrollTargetPx(anchorTopPx = 0f, maxScrollPx = 1000))
        assertEquals(420, computeSettingsScrollTargetPx(anchorTopPx = 419.6f, maxScrollPx = 1000))
        assertEquals(1000, computeSettingsScrollTargetPx(anchorTopPx = 1850f, maxScrollPx = 1000))
        assertEquals(0, computeSettingsScrollTargetPx(anchorTopPx = 500f, maxScrollPx = 0))
        assertEquals(0, computeSettingsScrollTargetPx(anchorTopPx = Float.NaN, maxScrollPx = 1000))
        assertEquals(0, computeSettingsScrollTargetPx(anchorTopPx = Float.POSITIVE_INFINITY, maxScrollPx = 1000))
    }

    @Test
    fun correctionPassRunsOnlyWhenDifferenceExceedsTolerance() {
        assertFalse(shouldApplyCorrectionPass(initialTargetPx = 500, currentTargetPx = 500))
        assertFalse(shouldApplyCorrectionPass(initialTargetPx = 500, currentTargetPx = 502))
        assertTrue(shouldApplyCorrectionPass(initialTargetPx = 500, currentTargetPx = 503))
        assertTrue(shouldApplyCorrectionPass(initialTargetPx = 500, currentTargetPx = 450))
    }
}
