package com.github.stm7128.hycohyco.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class DanmakuSettingsTest {

    @Test
    fun `弾幕の不透明度と倍率を定義範囲へ正規化する`() {
        assertEquals(MIN_DANMAKU_ALPHA, normalizeDanmakuAlpha(0.0f), 0.0f)
        assertEquals(MAX_DANMAKU_ALPHA, normalizeDanmakuAlpha(1.5f), 0.0f)
        assertEquals(0.75f, normalizeDanmakuAlpha(0.75f), 0.0f)

        assertEquals(MIN_DANMAKU_SCALE, normalizeDanmakuScale(0.1f), 0.0f)
        assertEquals(MAX_DANMAKU_SCALE, normalizeDanmakuScale(3.0f), 0.0f)
        assertEquals(1.25f, normalizeDanmakuScale(1.25f), 0.0f)

        assertEquals(MIN_DANMAKU_SPEED_SCALE, normalizeDanmakuSpeedScale(0.2f), 0.0f)
        assertEquals(MAX_DANMAKU_SPEED_SCALE, normalizeDanmakuSpeedScale(2.5f), 0.0f)
        assertEquals(1.5f, normalizeDanmakuSpeedScale(1.5f), 0.0f)
    }
}
