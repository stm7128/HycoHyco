package com.github.stm7128.hycohyco.ui.designsystem.components

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * [HycoDropdownPreference] 用選択肢解決・範囲ガード純粋関数の単体テスト。
 */
class HycoPreferenceHelpersTest {

    @Test
    fun resolveDropdownSelectionIndex_clampsOutOfBoundsAndHandlesEmpty() {
        assertEquals(0, resolveDropdownSelectionIndex(selectedIndex = 0, itemCount = 0))
        assertEquals(0, resolveDropdownSelectionIndex(selectedIndex = 3, itemCount = 0))
        assertEquals(0, resolveDropdownSelectionIndex(selectedIndex = -2, itemCount = 4))
        assertEquals(2, resolveDropdownSelectionIndex(selectedIndex = 2, itemCount = 4))
        assertEquals(3, resolveDropdownSelectionIndex(selectedIndex = 9, itemCount = 4))
    }

    @Test
    fun resolveFloatOptionIndex_matchesWithinToleranceOrNearestFallback() {
        val fontScales = listOf(0.75f, 1.0f, 1.25f)
        assertEquals(0, resolveFloatOptionIndex(0.75f, fontScales))
        assertEquals(1, resolveFloatOptionIndex(1.02f, fontScales))
        assertEquals(2, resolveFloatOptionIndex(1.24f, fontScales))
        // tolerance 外の値でも最も近い選択肢へフォールバックすること
        assertEquals(2, resolveFloatOptionIndex(1.8f, fontScales))
        assertEquals(0, resolveFloatOptionIndex(1.0f, emptyList()))
    }
}
