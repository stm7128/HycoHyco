package com.github.stm7128.hycohyco.ui.player

import com.github.stm7128.hycohyco.domain.model.CommentItem
import com.github.stm7128.hycohyco.domain.model.CommentNgConfig
import com.github.stm7128.hycohyco.domain.model.CommentNgFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [DanmakuHeatmapHelper] の盛り上がりピーク抽出・次ピーク循環ジャンプの単体テスト
 */
class DanmakuHighlightPeakTest {

    @Test
    fun `空配列または動画長0以下では空リストを返す`() {
        assertTrue(DanmakuHeatmapHelper.extractHighlightPeaks(FloatArray(0), 60_000L).isEmpty())
        assertTrue(DanmakuHeatmapHelper.extractHighlightPeaks(floatArrayOf(1.0f), 0L).isEmpty())
        assertTrue(DanmakuHeatmapHelper.extractHighlightPeaks(floatArrayOf(1.0f), -1_000L).isEmpty())
    }

    @Test
    fun `しきい値未満のバケットはピーク候補から除外される`() {
        val density = FloatArray(10) { 0.54f }
        assertTrue(DanmakuHeatmapHelper.extractHighlightPeaks(density, 100_000L).isEmpty())
    }

    @Test
    fun `冒頭ピークは着地時刻が0msにクランプされ通常ピークは2秒前に着地する`() {
        val density = FloatArray(20) { 0.1f }
        density[0] = 0.9f
        density[10] = 0.8f

        val peaks = DanmakuHeatmapHelper.extractHighlightPeaks(density, 40_000L)
        assertEquals(2, peaks.size)
        // bucket 0: (0.5 * 2000) = 1000ms -> 1000 - 2000 clamped to 0ms
        assertEquals(0, peaks[0].bucketIndex)
        assertEquals(1_000L, peaks[0].peakPositionMs)
        assertEquals(0L, peaks[0].jumpPositionMs)
        // bucket 10: (10.5 * 2000) = 21000ms -> 19000ms
        assertEquals(10, peaks[1].bucketIndex)
        assertEquals(21_000L, peaks[1].peakPositionMs)
        assertEquals(19_000L, peaks[1].jumpPositionMs)
    }

    @Test
    fun `近接ピークは密度が高い方を残し動画長の10分の1と15秒の大きい方で統合される`() {
        // 長尺 600s -> minGapMs = 60_000ms (10s/bucket なので 6 バケット以上必要)
        val longDensity = FloatArray(60) { 0.1f }
        longDensity[10] = 0.7f
        longDensity[13] = 0.95f // index 10 と 30s 差なので除外対象
        longDensity[20] = 0.8f  // index 13 と 70s 差なので採用

        val longPeaks = DanmakuHeatmapHelper.extractHighlightPeaks(longDensity, 600_000L)
        assertEquals(listOf(13, 20), longPeaks.map { it.bucketIndex })

        // 短尺 30s -> minGapMs = max(15_000, 3_000) = 15_000ms (0.5s/bucket)
        val shortDensity = FloatArray(60) { 0.1f }
        shortDensity[5] = 0.8f
        shortDensity[20] = 0.9f // 7.5s 差なので除外
        shortDensity[55] = 0.7f // index 20 と 17.5s 差なので採用

        val shortPeaks = DanmakuHeatmapHelper.extractHighlightPeaks(shortDensity, 30_000L)
        assertEquals(listOf(20, 55), shortPeaks.map { it.bucketIndex })
    }

    @Test
    fun `最大5件まで密度降順で採用し最終的に時刻昇順で返す`() {
        val density = FloatArray(60) { 0.0f }
        val peakSpecs = listOf(
            2 to 0.60f,
            10 to 0.95f,
            18 to 0.70f,
            26 to 0.99f,
            34 to 0.65f,
            42 to 0.85f,
            50 to 0.75f
        )
        for ((idx, value) in peakSpecs) {
            density[idx] = value
        }

        // 120s -> bucket 2s, minGap = 15s (7.5 buckets), 隣接間隔 8 buckets = 16s >= 15s
        val peaks = DanmakuHeatmapHelper.extractHighlightPeaks(density, 120_000L)
        assertEquals(5, peaks.size)
        // 上位 5 件: 26(0.99), 10(0.95), 42(0.85), 50(0.75), 18(0.70) を時刻昇順で返却
        assertEquals(listOf(10, 18, 26, 42, 50), peaks.map { it.bucketIndex })
    }

    @Test
    fun `次ピーク選択は2秒先読みで進行し末尾到達後は先頭へ循環する`() {
        assertNull(DanmakuHeatmapHelper.findNextHighlightJumpMs(emptyList(), 0L))

        val peaks = listOf(
            DanmakuHighlightPeak(bucketIndex = 5, peakPositionMs = 12_000L, jumpPositionMs = 10_000L, density = 0.8f),
            DanmakuHighlightPeak(bucketIndex = 20, peakPositionMs = 42_000L, jumpPositionMs = 40_000L, density = 0.9f),
            DanmakuHighlightPeak(bucketIndex = 40, peakPositionMs = 82_000L, jumpPositionMs = 80_000L, density = 0.7f)
        )

        assertEquals(10_000L, DanmakuHeatmapHelper.findNextHighlightJumpMs(peaks, 0L))
        // jumpPositionMs(10s) == current(8s) + 2s は超えていないため次の 40s へ進む
        assertEquals(40_000L, DanmakuHeatmapHelper.findNextHighlightJumpMs(peaks, 8_000L))
        assertEquals(80_000L, DanmakuHeatmapHelper.findNextHighlightJumpMs(peaks, 40_000L))
        // 末尾付近では先頭へ循環
        assertEquals(10_000L, DanmakuHeatmapHelper.findNextHighlightJumpMs(peaks, 79_000L))
        assertEquals(10_000L, DanmakuHeatmapHelper.findNextHighlightJumpMs(peaks, 100_000L))
        // Long.MAX_VALUE 付近でもオーバーフローせず先頭へ循環する
        assertEquals(10_000L, DanmakuHeatmapHelper.findNextHighlightJumpMs(peaks, Long.MAX_VALUE - 500L))
    }

    @Test
    fun `NaNやInfinityの密度値はピーク候補から除外される`() {
        val density = FloatArray(10) { 0.1f }
        density[2] = Float.NaN
        density[5] = Float.POSITIVE_INFINITY
        density[7] = Float.NEGATIVE_INFINITY
        density[8] = 0.8f

        val peaks = DanmakuHeatmapHelper.extractHighlightPeaks(density, 100_000L)
        assertEquals(listOf(8), peaks.map { it.bucketIndex })
    }

    @Test
    fun `NGフィルタ適用後のコメントでヒートマップ密度とピークが算出される`() {
        val ngSpam = List(10) { i ->
            CommentItem(id = "ng_$i", no = i.toLong(), vposMs = 5_000L, body = "荒らしワード", userId = "spam")
        }
        val valid = List(3) { i ->
            CommentItem(id = "ok_$i", no = 100L + i, vposMs = 50_000L, body = "草", userId = "u$i")
        }
        val ngConfig = CommentNgConfig(ngWords = listOf("荒らしワード"))
        val filtered = CommentNgFilter.filter(ngSpam + valid, ngConfig)
        val density = DanmakuHeatmapHelper.calculateHeatmapDensity(filtered, 60_000L)
        val peaks = DanmakuHeatmapHelper.extractHighlightPeaks(density, 60_000L)

        assertEquals(1, peaks.size)
        assertTrue("NG 除外後のピークは 50s 付近になること: ${peaks[0].peakPositionMs}", peaks[0].peakPositionMs in 45_000L..55_000L)
    }
}
