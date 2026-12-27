package com.github.stm7128.hycohyco.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [CommentCommandParser] のコマンド・色指定・184・フォールバック仕様テスト。
 */
class CommentCommandParserTest {

    @Test
    fun `空リスト指定時は既定値を返す`() {
        val parsed = CommentCommandParser.parse(emptyList())
        assertEquals(CommentPosition.NAKA, parsed.position)
        assertEquals(CommentSize.MEDIUM, parsed.size)
        assertEquals(0xFFFFFFFF.toInt(), parsed.colorInt)
        assertEquals(CommentFont.DEFONT, parsed.font)
        assertFalse(parsed.isTranslucent)
        assertFalse(parsed.is184)
        assertFalse(parsed.isFull)
        assertFalse(parsed.isEnder)
        assertFalse(parsed.isInvisible)
        assertNull(parsed.customDurationMs)
    }

    @Test
    fun `位置・サイズ・フォント・色・透過・184フラグを公式it準拠の先勝ちで解釈する`() {
        val parsed = CommentCommandParser.parse(
            listOf(" UE ", "big", "mincho", "white", "_live", "184", "shita", "small", "gothic", "#123456")
        )
        assertEquals(CommentPosition.UE, parsed.position)
        assertEquals(CommentSize.BIG, parsed.size)
        assertEquals(CommentFont.MINCHO, parsed.font)
        assertEquals(0xFFFFFFFF.toInt(), parsed.colorInt)
        assertTrue(parsed.isTranslucent)
        assertTrue(parsed.is184)

        val reversed = CommentCommandParser.parse(listOf("shita", "ue", "big", "small", "gothic", "mincho"))
        assertEquals(CommentPosition.SHITA, reversed.position)
        assertEquals(CommentSize.BIG, reversed.size)
        assertEquals(CommentFont.GOTHIC, reversed.font)

        val defontParsed = CommentCommandParser.parse(listOf("defont", "gothic"))
        assertEquals(CommentFont.DEFONT, defontParsed.font)
    }

    @Test
    fun `標準色とプレミアムカラーおよびHEX表記をARGBへ変換する`() {
        assertEquals(0xFFFF0000.toInt(), CommentCommandParser.parse(listOf("red")).colorInt)
        assertEquals(0xFFFF6600.toInt(), CommentCommandParser.parse(listOf("passionorange")).colorInt)
        assertEquals(0xFFCCCC99.toInt(), CommentCommandParser.parse(listOf("niconicowhite")).colorInt)

        assertEquals(0xFFFF8800.toInt(), CommentCommandParser.parse(listOf("#f80")).colorInt)
        assertEquals(0xFF123456.toInt(), CommentCommandParser.parse(listOf("#123456")).colorInt)
        assertEquals(0x80112233.toInt(), CommentCommandParser.parse(listOf("#80112233")).colorInt)

        assertEquals(0xFFFFFFFF.toInt(), CommentCommandParser.parse(listOf("#zzz")).colorInt)
        assertEquals(0xFFFFFFFF.toInt(), CommentCommandParser.parse(listOf("#12345")).colorInt)
    }

    @Test
    fun `不正または符号付きのHEXコマンドは無視され後続の有効色を採用する`() {
        assertEquals(0xFFFF0000.toInt(), CommentCommandParser.parse(listOf("red", "#invalid")).colorInt)
        assertEquals(0xFFFF0000.toInt(), CommentCommandParser.parse(listOf("#invalid", "red", "blue")).colorInt)
        assertEquals(0xFF00FFFF.toInt(), CommentCommandParser.parse(listOf("cyan", "#12345")).colorInt)
        assertEquals(0xFFFF0000.toInt(), CommentCommandParser.parse(listOf("red", "#-12345")).colorInt)
        assertEquals(0xFF00FF00.toInt(), CommentCommandParser.parse(listOf("green", "#+123456")).colorInt)
        assertEquals(0xFFFFFF00.toInt(), CommentCommandParser.parse(listOf("yellow", "#")).colorInt)
        assertEquals(0xFF123456.toInt(), CommentCommandParser.parse(listOf("#123456", "red")).colorInt)
    }

    @Test
    fun `未知のコマンドは無視して他コマンドの解釈へ影響しない`() {
        val parsed = CommentCommandParser.parse(listOf("unknown_cmd", "ue", "cyan", "custom_flag"))
        assertEquals(CommentPosition.UE, parsed.position)
        assertEquals(0xFF00FFFF.toInt(), parsed.colorInt)
    }

    @Test
    fun `full・ender・invisibleフラグを大文字小文字や前後空白込みで解釈する`() {
        val parsed = CommentCommandParser.parse(listOf(" FULL ", "Ender", "invisible"))
        assertTrue(parsed.isFull)
        assertTrue(parsed.isEnder)
        assertTrue(parsed.isInvisible)
    }

    @Test
    fun `秒数指定コマンドは正の有限値のみ100msから60000msへクランプし先勝ちで解釈する`() {
        assertEquals(3_000L, CommentCommandParser.parse(listOf("@3")).customDurationMs)
        assertEquals(2_500L, CommentCommandParser.parse(listOf("@2.5")).customDurationMs)
        assertEquals(100L, CommentCommandParser.parse(listOf("@0.01")).customDurationMs)
        assertEquals(60_000L, CommentCommandParser.parse(listOf("@999")).customDurationMs)
        assertEquals(60_000L, CommentCommandParser.parse(listOf("@1e308")).customDurationMs)

        assertNull(CommentCommandParser.parse(listOf("@")).customDurationMs)
        assertNull(CommentCommandParser.parse(listOf("@0")).customDurationMs)
        assertNull(CommentCommandParser.parse(listOf("@-2")).customDurationMs)
        assertNull(CommentCommandParser.parse(listOf("@NaN")).customDurationMs)
        assertNull(CommentCommandParser.parse(listOf("@Infinity")).customDurationMs)
        assertNull(CommentCommandParser.parse(listOf("@abc")).customDurationMs)

        assertEquals(5_000L, CommentCommandParser.parse(listOf("@5", "@10", "@invalid")).customDurationMs)
        assertEquals(4_200L, CommentCommandParser.parse(listOf("@invalid", "@0", "@4.2", "@5")).customDurationMs)
    }
}
