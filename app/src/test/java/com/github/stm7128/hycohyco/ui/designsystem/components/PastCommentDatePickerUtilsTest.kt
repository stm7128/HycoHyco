package com.github.stm7128.hycohyco.ui.designsystem.components

import java.util.Calendar
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [PastCommentDatePickerUtils] の日本時間（Asia/Tokyo）境界計算および年範囲判定の単体テスト。
 */
class PastCommentDatePickerUtilsTest {
    @Test
    fun calculateTodayJstUtcEndMillis_handlesJstMidnightBoundary() {
        // UTC 2026-12-01 15:30:00 == JST 2026-12-02 00:30:00（日付が12/02へ進んだ直後）
        val utcMomentMillis = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(2026, Calendar.DECEMBER, 1, 15, 30, 0)
        }.timeInMillis

        val expectedTodayEndUtcMillis = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(2026, Calendar.DECEMBER, 2, 23, 59, 59)
            set(Calendar.MILLISECOND, 999)
        }.timeInMillis

        assertEquals(2026, calculateCurrentJstYear(utcMomentMillis))
        assertEquals(expectedTodayEndUtcMillis, calculateTodayJstUtcEndMillis(utcMomentMillis))
        assertTrue(isSelectableNiconicoDate(expectedTodayEndUtcMillis, expectedTodayEndUtcMillis))
        assertFalse(isSelectableNiconicoDate(expectedTodayEndUtcMillis + 1L, expectedTodayEndUtcMillis))
    }

    @Test
    fun convertUtcDateMillisToJstEndOfDay_returnsExactJst235959SecAndFormattedLabel() {
        val selectedUtcMidnight = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(2020, Calendar.MARCH, 9, 0, 0, 0)
        }.timeInMillis

        val expectedJstSec = Calendar.getInstance(TimeZone.getTimeZone("Asia/Tokyo")).apply {
            clear()
            set(2020, Calendar.MARCH, 9, 23, 59, 59)
        }.timeInMillis / 1000L

        val (timestampSec, label) = convertUtcDateMillisToJstEndOfDay(selectedUtcMidnight)
        assertEquals(expectedJstSec, timestampSec)
        assertEquals("2020/03/09", label)
    }

    @Test
    fun isSelectableNiconicoYear_enforces2007LowerBoundAndMaxYear() {
        assertFalse(isSelectableNiconicoYear(2006, maxYear = 2026))
        assertTrue(isSelectableNiconicoYear(2007, maxYear = 2026))
        assertTrue(isSelectableNiconicoYear(2026, maxYear = 2026))
        assertFalse(isSelectableNiconicoYear(2027, maxYear = 2026))
    }
}
