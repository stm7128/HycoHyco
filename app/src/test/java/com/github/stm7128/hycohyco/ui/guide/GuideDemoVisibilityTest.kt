package com.github.stm7128.hycohyco.ui.guide

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M73-F1-R01: デモ本体の可視率計算と最小自動スクロール量の JVM 単体テスト。
 */
class GuideDemoVisibilityTest {

    @Test
    fun `レイアウト未確定や非有限値は可視率0かつスクロール量0を返す`() {
        assertEquals(0f, computeDemoVisibleFraction(0f, 0f, 0f, 300f), 0.0001f)
        assertEquals(0f, computeDemoVisibleFraction(10f, 200f, 0f, 0f), 0.0001f)
        assertEquals(0f, computeDemoVisibleFraction(Float.NaN, 100f, 0f, 300f), 0.0001f)
        assertEquals(0f, computeMinimalDemoScrollDelta(0f, 0f, 0f, 300f), 0.0001f)
        assertEquals(0f, computeMinimalDemoScrollDelta(10f, 200f, 0f, 0f), 0.0001f)
    }

    @Test
    fun `見出しのみ可視でデモ本体が画面外の場合は可視率0で下向き最小スクロール量を返す`() {
        // ビューポート 0..300、デモ本体 340..540（見出しは画面内でもデモは完全に下）
        val fraction = computeDemoVisibleFraction(340f, 540f, 0f, 300f)
        assertEquals(0f, fraction, 0.0001f)
        val delta = computeMinimalDemoScrollDelta(340f, 540f, 0f, 300f)
        assertEquals(240f, delta, 0.001f)
    }

    @Test
    fun `デモ本体の上部だけ見えて60パーセント未満のときは未再生扱いとなり最小量だけスクロールする`() {
        // デモ高さ 200（220..420）、可視高さ 80（40%）
        val fraction = computeDemoVisibleFraction(220f, 420f, 0f, 300f)
        assertEquals(0.40f, fraction, 0.0001f)
        assertTrue(fraction < GUIDE_DEMO_START_VISIBLE_FRACTION)
        assertEquals(120f, computeMinimalDemoScrollDelta(220f, 420f, 0f, 300f), 0.001f)
    }

    @Test
    fun `デモ本体が説明文だけ画面内に残り下側のみ少し残る場合は停止閾値未満になる`() {
        // デモ高さ 200（-160..40）、可視高さ 40（20%）
        val fraction = computeDemoVisibleFraction(-160f, 40f, 0f, 300f)
        assertEquals(0.20f, fraction, 0.0001f)
        assertTrue(fraction < GUIDE_DEMO_STOP_VISIBLE_FRACTION)
        // 上へ戻る最小量（負値）
        assertEquals(-160f, computeMinimalDemoScrollDelta(-160f, 40f, 0f, 300f), 0.001f)
    }

    @Test
    fun `ビューポートより大きいデモでも実効高さ基準で可視判定し上端揃えでスクロールする`() {
        // 横画面相当の低いビューポート 0..160、デモ高さ 300（0..300）
        assertEquals(1.0f, computeDemoVisibleFraction(0f, 300f, 0f, 160f), 0.0001f)
        assertEquals(0f, computeMinimalDemoScrollDelta(0f, 300f, 0f, 160f), 0.001f)

        // 80..380 の場合、可視高さ 80 / 実効高さ 160 = 50% (< 60%) → 上端を 0 に揃える delta=+80
        assertEquals(0.50f, computeDemoVisibleFraction(80f, 380f, 0f, 160f), 0.0001f)
        assertEquals(80f, computeMinimalDemoScrollDelta(80f, 380f, 0f, 160f), 0.001f)
    }

    @Test
    fun `開始閾値以上なら自動スクロールしない`() {
        // デモ高さ 200（150..350）、ビューポート 0..300 → 可視 150 / 200 = 75% >= 60%
        assertEquals(0.75f, computeDemoVisibleFraction(150f, 350f, 0f, 300f), 0.0001f)
        assertEquals(0f, computeMinimalDemoScrollDelta(150f, 350f, 0f, 300f), 0.001f)
    }
}
