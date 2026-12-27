package com.github.stm7128.hycohyco.player.danmaku

import com.github.stm7128.hycohyco.domain.model.CommentItem
import com.github.stm7128.hycohyco.domain.model.CommentPosition
import com.github.stm7128.hycohyco.domain.model.CommentSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M68-F6（F02, F04〜F06, F08, F09, F11, F12, F14）：弾幕境界・縦型ショート・全 areaMode・追い越し・満杯クランプ検証。
 */
class DanmakuLayoutBoundariesTest {

    private fun comment(
        id: String,
        vposMs: Long,
        body: String = "テスト",
        position: CommentPosition = CommentPosition.NAKA,
        size: CommentSize = CommentSize.MEDIUM,
        isMyComment: Boolean = false,
    ) = CommentItem(id = id, no = 1L, vposMs = vposMs, body = body, position = position, size = size, isMyComment = isMyComment)

    @Test
    fun `F02_1_500_999_1000ms境界と半開区間およびvpos前後座標式を検証する`() {
        val vposList = listOf(0L, 1L, 500L, 999L, 1_000L)
        val items = DanmakuLayoutEngine.buildRenderItems(
            vposList.mapIndexed { idx, v -> comment("n$idx", vposMs = v, body = "境界$idx") },
            settings = DanmakuDisplaySettings(speedScale = 1.0f),
        )
        assertEquals(listOf(-1_000L, -999L, -500L, -1L, 0L), items.map { it.vStartMs })
        assertEquals(listOf(3_000L, 3_001L, 3_500L, 3_999L, 4_000L), items.map { it.vEndMs })
        assertEquals(listOf(-2_000L, -1_999L, -1_500L, -1_001L, -1_000L), items.map { it.startMs })
        assertEquals(listOf(4_000L, 4_001L, 4_500L, 4_999L, 5_000L), items.map { it.endMs })

        val n1 = items[1] // start=-1999, end=4001
        // 半開区間 [startMs, endMs): startMs は表示内、endMs は表示外
        assertTrue(-1_999L in n1.startMs until n1.endMs)
        assertFalse(4_001L in n1.startMs until n1.endMs)

        // 16:9 vpos=10_000: vStart=9_000 で 597.5f、vpos=10_000 で進捗0.25、vEnd=13_000 で 85.5f-textWidth
        val ref = DanmakuLayoutEngine.buildRenderItems(listOf(comment("ref", 10_000L, "あ"))).single()
        assertEquals(597.5f, ref.moveStartX, 0.01f)
        assertEquals(512.0f, ref.moveTravelWidth, 0.01f)
        assertEquals(597.5f, ref.calculateVirtualX(9_000L), 0.1f)
        val expectedAtVpos = 597.5f - (512.0f + ref.textWidth) * 0.25f
        assertEquals(expectedAtVpos, ref.calculateVirtualX(10_000L), 0.1f)
        assertEquals(85.5f - ref.textWidth, ref.calculateVirtualX(13_000L), 0.1f)
        // クランプなし外挿: startMs(8_000) は画面右外、endMs(14_000) は画面左外
        assertTrue(ref.calculateVirtualX(8_000L) > DanmakuConfig.VIRTUAL_WIDTH)
        assertTrue(ref.calculateVirtualX(14_000L) < -ref.textWidth)
    }

    @Test
    fun `F04_F05_速度0_5倍2_0倍境界と速度変更中フレームのappliedSpeedScale描画一貫性を検証する`() {
        val item05 = DanmakuLayoutEngine.buildRenderItems(
            listOf(comment("s05", 10_000L, "低速")),
            settings = DanmakuDisplaySettings(speedScale = 0.5f),
        ).single()
        val item20 = DanmakuLayoutEngine.buildRenderItems(
            listOf(comment("s20", 10_000L, "高速")),
            settings = DanmakuDisplaySettings(speedScale = 2.0f),
        ).single()

        assertEquals(8_000L, item05.vEndMs - item05.vStartMs)
        assertEquals(2_000L, item20.vEndMs - item20.vStartMs)
        assertEquals(12_000L, item05.endMs - item05.startMs)
        assertEquals(3_000L, item20.endMs - item20.startMs)
        assertEquals(item05.calculateVirtualX(12_000L), item05.calculateVirtualX(12_000L, item05.appliedSpeedScale), 0.01f)
        assertEquals(item20.calculateVirtualX(10_500L), item20.calculateVirtualX(10_500L, item20.appliedSpeedScale), 0.01f)

        // F05: 速度変更後の再計算前に、既存の DanmakuRenderItem を appliedSpeedScale で描画すると一貫進行する
        val midX = item05.calculateVirtualX(item05.vStartMs + 4_000L, item05.appliedSpeedScale)
        assertEquals(597.5f - (512.0f + item05.textWidth) * 0.5f, midX, 0.5f)
    }

    @Test
    fun `F06_短文直後の長文NAKAは追い越し衝突せず別レーンへ退避する`() {
        val shortFirst = comment("short", vposMs = 1_000L, body = "あ")
        val longFollow = comment("long", vposMs = 1_200L, body = "あ".repeat(40))
        val rendered = DanmakuLayoutEngine.buildRenderItems(listOf(shortFirst, longFollow))
        val rShort = rendered.first { it.comment.id == "short" }
        val rLong = rendered.first { it.comment.id == "long" }
        assertTrue("短文の後続長文が別レーンへ退避すること", kotlin.math.abs(rLong.virtualY - rShort.virtualY) > 1f)
    }

    @Test
    fun `F08_F09_空行含む複数行CAは95パーセント強制縮小せず公式配置し満杯時の異高さクランプを検証する`() {
        val caWithBlanks = (1..20).joinToString("\n") { if (it % 4 == 0) "" else "CA行$it" }
        val itemsCa = DanmakuLayoutEngine.buildRenderItems(
            listOf(comment("ca", 1_000L, body = caWithBlanks, position = CommentPosition.UE, size = CommentSize.BIG)),
            settings = DanmakuDisplaySettings(areaMode = DanmakuAreaMode.ALL),
        )
        val rCa = itemsCa.single()
        val expectedResizedFont = DanmakuConfig.getResizedFontSize(CommentSize.BIG)
        val expectedResizedLine = DanmakuConfig.getResizedLineHeight(CommentSize.BIG)
        val expectedHeight = expectedResizedLine * 19 + expectedResizedFont / DanmakuConfig.CHAR_TO_FONT_SIZE_RATIO
        assertEquals(expectedResizedFont, rCa.fontSize, 0.01f)
        assertEquals(expectedHeight, rCa.totalHeight, 0.01f)
        assertEquals(0f, rCa.virtualY, 0.01f)

        // F09: 満杯状態で異なる高さ（BIG/SMALL）が追加されても [usableTop, usableBottom] に収まる
        val fullAndMixed = buildList {
            for (i in 0 until 20) add(comment("fill_$i", 1_000L, body = "固定$i", position = CommentPosition.UE, size = CommentSize.BIG))
            add(comment("extra_small", 1_000L, body = "小行1\n小行2", position = CommentPosition.UE, size = CommentSize.SMALL))
            add(comment("extra_big", 1_000L, body = "大行1\n大行2", position = CommentPosition.SHITA, size = CommentSize.BIG))
        }
        val settings = DanmakuDisplaySettings(areaMode = DanmakuAreaMode.AVOID_SUBTITLE)
        val (usableTop, usableBottom) = DanmakuScaleMetrics.resolveUsableBounds(isPortraitMode = false, settings.areaMode)
        val rendered = DanmakuLayoutEngine.buildRenderItems(fullAndMixed, isPortraitMode = false, settings = settings)
        for (item in rendered) {
            assertTrue(item.virtualY >= usableTop - 0.01f)
            assertTrue(item.virtualY + item.totalHeight <= usableBottom + 0.01f)
        }
    }

    @Test
    fun `F11_F12_F14_縦型ショート全areaModeと自コメント時間一致とUE_SHITA交差及び縁取り比率を検証する`() {
        // F11: 縦型ショートで 3 つの areaMode すべてが安全領域内に配置される
        for (mode in DanmakuAreaMode.entries) {
            val (top, bottom) = DanmakuScaleMetrics.resolveUsableBounds(isPortraitMode = true, areaMode = mode)
            val items = DanmakuLayoutEngine.buildRenderItems(
                listOf(
                    comment("p_n", 1_000L, "流れる", CommentPosition.NAKA),
                    comment("p_u", 1_000L, "上", CommentPosition.UE),
                    comment("p_s", 1_000L, "下", CommentPosition.SHITA),
                ),
                isPortraitMode = true,
                settings = DanmakuDisplaySettings(areaMode = mode),
            )
            assertEquals(DanmakuConfig.PORTRAIT_VIRTUAL_WIDTH, items.first().virtualCanvasWidth, 0.01f)
            for (item in items) {
                assertTrue("mode=$mode 上端境界", item.virtualY >= top - 0.01f)
                assertTrue("mode=$mode 下端境界", item.virtualY + item.totalHeight <= bottom + 0.01f)
            }
        }

        // F12: 自コメントは同一時間式・座標式で配置される
        val mine = comment("mine", 5_000L, "自分", isMyComment = true)
        val other = comment("other", 5_000L, "自分", isMyComment = false)
        val pair = DanmakuLayoutEngine.buildRenderItems(listOf(mine, other))
        assertEquals(pair[0].startMs, pair[1].startMs)
        assertEquals(pair[0].endMs, pair[1].endMs)
        assertEquals(pair[0].calculateVirtualX(6_000L), pair[1].calculateVirtualX(6_000L), 0.01f)

        // F14: 中央交差時に UE と SHITA の相互重複は許容され、公式一次式ベースの行高と 12% 縁取り計算根拠が整合する
        val crossing = buildList {
            for (i in 0 until 8) add(comment("ue_$i", 1_000L, "上$i", CommentPosition.UE, CommentSize.BIG))
            for (i in 0 until 8) add(comment("sh_$i", 1_000L, "下$i", CommentPosition.SHITA, CommentSize.BIG))
        }
        val renderedCross = DanmakuLayoutEngine.buildRenderItems(crossing)
        assertEquals(16, renderedCross.size)
        val ueItems = renderedCross.filter { it.comment.position == CommentPosition.UE }
        val shitaItems = renderedCross.filter { it.comment.position == CommentPosition.SHITA }
        val hasIntervalOverlap = ueItems.any { ue ->
            shitaItems.any { sh ->
                ue.virtualY < sh.virtualY + sh.totalHeight && sh.virtualY < ue.virtualY + ue.totalHeight
            }
        }
        assertTrue("UE と SHITA の両区間交差が実際に発生し許容されること", hasIntervalOverlap)
        for (item in renderedCross) {
            assertTrue(item.virtualY >= 0f && item.virtualY + item.totalHeight <= DanmakuConfig.VIRTUAL_HEIGHT + 0.01f)
        }
        val expectedMediumChar = DanmakuConfig.VIRTUAL_HEIGHT / DanmakuConfig.LINE_COUNT_FOR_CHAR_SIZE_MEDIUM
        val expectedMediumFont = expectedMediumChar * DanmakuConfig.CHAR_TO_FONT_SIZE_RATIO
        val expectedMediumLine = (DanmakuConfig.VIRTUAL_HEIGHT - expectedMediumChar) / (DanmakuConfig.LINE_COUNT_FOR_LINE_HEIGHT_MEDIUM - 1f)
        assertEquals(expectedMediumFont, DanmakuConfig.FONT_SIZE_MEDIUM, 0.001f)
        assertEquals(expectedMediumLine, DanmakuConfig.LINE_HEIGHT_MEDIUM, 0.001f)
        assertEquals(2.8f, DanmakuConfig.STROKE_THICKNESS, 0.001f)
        assertEquals(0.4f, DanmakuConfig.STROKE_ALPHA_RATIO, 0.001f)
    }
}
