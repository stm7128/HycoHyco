package com.github.stm7128.hycohyco.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SeekBarSemanticsLogicTest {

    @Test
    fun `シーク可能時は1パーセント刻みで進捗率を公開し毎フレーム読み上げを防ぐ`() {
        assertTrue(isSeekBarAccessible(100_000L))
        assertEquals(0.0f, resolveAccessibleSeekRatio(0L, 100_000L), 0.0001f)
        assertEquals(0.12f, resolveAccessibleSeekRatio(12_100L, 100_000L), 0.0001f)
        assertEquals(0.12f, resolveAccessibleSeekRatio(12_300L, 100_000L), 0.0001f)
        assertEquals(1.0f, resolveAccessibleSeekRatio(120_000L, 100_000L), 0.0001f)
        assertEquals(0.0f, resolveAccessibleSeekRatio(-500L, 100_000L), 0.0001f)
    }

    @Test
    fun `setProgressの開始・中間・終端および境界外を安全にシーク先へ変換する`() {
        assertEquals(0L, resolveSeekTargetFromProgress(0.0f, 60_000L))
        assertEquals(30_000L, resolveSeekTargetFromProgress(0.5f, 60_000L))
        assertEquals(60_000L, resolveSeekTargetFromProgress(1.0f, 60_000L))
        assertEquals(0L, resolveSeekTargetFromProgress(-0.25f, 60_000L))
        assertEquals(60_000L, resolveSeekTargetFromProgress(1.5f, 60_000L))
        assertNull(resolveSeekTargetFromProgress(Float.NaN, 60_000L))
    }

    @Test
    fun `長さ未確定時はシーク不可として進捗固定値とsetProgressを無効にする`() {
        assertFalse(isSeekBarAccessible(0L))
        assertFalse(isSeekBarAccessible(-1L))
        assertEquals(0.0f, resolveAccessibleSeekRatio(5_000L, 0L), 0.0001f)
        assertNull(resolveSeekTargetFromProgress(0.5f, 0L))
        assertNull(resolveSeekTargetFromProgress(0.5f, -100L))
    }
}
