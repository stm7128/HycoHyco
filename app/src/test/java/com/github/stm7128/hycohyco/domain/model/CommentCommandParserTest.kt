package com.github.stm7128.hycohyco.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    }

    @Test
    fun `位置・サイズ・フォント・透過・184フラグを後勝ちで解釈する`() {
        val parsed = CommentCommandParser.parse(
            listOf(" UE ", "big", "mincho", "_live", "184", "shita", "small", "gothic")
        )
        assertEquals(CommentPosition.SHITA, parsed.position)
        assertEquals(CommentSize.SMALL, parsed.size)
        assertEquals(CommentFont.DEFONT, parsed.font)
        assertTrue(parsed.isTranslucent)
        assertTrue(parsed.is184)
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
    fun `未知のコマンドは無視して他コマンドの解釈へ影響しない`() {
        val parsed = CommentCommandParser.parse(listOf("unknown_cmd", "ue", "cyan", "custom_flag"))
        assertEquals(CommentPosition.UE, parsed.position)
        assertEquals(0xFF00FFFF.toInt(), parsed.colorInt)
    }
}
