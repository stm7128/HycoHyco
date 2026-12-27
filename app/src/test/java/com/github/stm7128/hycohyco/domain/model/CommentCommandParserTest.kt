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
    fun `位置・サイズ・フォント・透過・184フラグを後勝ちで解釈する`() {
        val parsed = CommentCommandParser.parse(
            listOf(" UE ", "big", "mincho", "_live", "184", "shita", "small", "gothic")
        )
        assertEquals(CommentPosition.SHITA, parsed.position)
        assertEquals(CommentSize.SMALL, parsed.size)
        assertEquals(CommentFont.GOTHIC, parsed.font)
        assertTrue(parsed.isTranslucent)
        assertTrue(parsed.is184)

        val defontParsed = CommentCommandParser.parse(listOf("gothic", "defont"))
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
    fun `不正または符号付きのHEXコマンドは先行色を維持する`() {
        assertEquals(0xFFFF0000.toInt(), CommentCommandParser.parse(listOf("red", "#invalid")).colorInt)
        assertEquals(0xFF00FFFF.toInt(), CommentCommandParser.parse(listOf("cyan", "#12345")).colorInt)
        assertEquals(0xFFFF0000.toInt(), CommentCommandParser.parse(listOf("red", "#-12345")).colorInt)
        assertEquals(0xFF00FF00.toInt(), CommentCommandParser.parse(listOf("green", "#+123456")).colorInt)
        assertEquals(0xFFFFFF00.toInt(), CommentCommandParser.parse(listOf("yellow", "#")).colorInt)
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
    fun `秒数指定コマンドは正の有限値のみ100msから60000msへクランプし後勝ちで解釈する`() {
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

        assertEquals(4_200L, CommentCommandParser.parse(listOf("@5", "@4.2", "@invalid")).customDurationMs)
    }
}
