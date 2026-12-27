package com.github.stm7128.hycohyco.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DanmakuFontSettingsTest {

    @Test
    fun `DanmakuFontModeのfromNameは未知値やnullでSYSTEMへ戻る`() {
        assertEquals(DanmakuFontMode.SYSTEM, DanmakuFontMode.fromName(null))
        assertEquals(DanmakuFontMode.SYSTEM, DanmakuFontMode.fromName(""))
        assertEquals(DanmakuFontMode.SYSTEM, DanmakuFontMode.fromName("UNKNOWN"))
        assertEquals(DanmakuFontMode.NOTO_COMPAT, DanmakuFontMode.fromName("NOTO_COMPAT"))
        assertEquals(DanmakuFontMode.CUSTOM, DanmakuFontMode.fromName("CUSTOM"))
    }

    @Test
    fun `カスタム表示名の追加更新削除が正しく動作する`() {
        val initial = DanmakuFontConfig()
        assertFalse(initial.hasAnyCustomFile)
        assertNull(initial.customFileNameOf(DanmakuFontSlot.MINCHO))

        val added = initial.withCustomFileName(DanmakuFontSlot.MINCHO, "  my_serif.otf  ")
        assertTrue(added.hasAnyCustomFile)
        assertEquals("my_serif.otf", added.customFileNameOf(DanmakuFontSlot.MINCHO))

        val cleared = added.withCustomFileName(DanmakuFontSlot.MINCHO, "   ")
        assertFalse(cleared.hasAnyCustomFile)
        assertNull(cleared.customFileNameOf(DanmakuFontSlot.MINCHO))
    }

    @Test
    fun `許可拡張子の判定はttfとotfとttcのみ大文字小文字を問わず許可する`() {
        assertTrue(DanmakuFontSpecs.isAllowedCustomFontExtension("NotoSansJP.otf"))
        assertTrue(DanmakuFontSpecs.isAllowedCustomFontExtension("font.TTF"))
        assertTrue(DanmakuFontSpecs.isAllowedCustomFontExtension("collection.ttc"))
        assertFalse(DanmakuFontSpecs.isAllowedCustomFontExtension("font.woff2"))
        assertFalse(DanmakuFontSpecs.isAllowedCustomFontExtension("font.txt"))
        assertFalse(DanmakuFontSpecs.isAllowedCustomFontExtension(".otf"))
        assertFalse(DanmakuFontSpecs.isAllowedCustomFontExtension("noext"))
    }

    @Test
    fun `表示用ファイル名の正規化はパス区切りと制御文字を除去する`() {
        assertEquals(
            "MyFont.otf",
            DanmakuFontSpecs.sanitizeDisplayFileName("/storage/emulated/0/Download/MyFont.otf\n"),
        )
        assertEquals(
            "WindowsFont.ttf",
            DanmakuFontSpecs.sanitizeDisplayFileName("C:\\Fonts\\WindowsFont.ttf"),
        )
        assertEquals("custom.font", DanmakuFontSpecs.sanitizeDisplayFileName("   "))
        val longName = "a".repeat(200) + ".otf"
        assertEquals(
            DanmakuFontSpecs.MAX_DISPLAY_FILE_NAME_LENGTH,
            DanmakuFontSpecs.sanitizeDisplayFileName(longName).length,
        )
    }

    @Test
    fun `パック状態と容量フォーマットが整合する`() {
        val partial = DanmakuFontPackStatus(
            installedFileCount = 2,
            totalExpectedCount = 3,
            notoTotalBytes = 1024L * 1024L,
            customSlotBytes = mapOf(DanmakuFontSlot.DEFONT to 2048L),
        )
        assertFalse(partial.isComplete)
        assertTrue(partial.hasPartialNotoFiles)
        assertEquals(2048L, partial.totalCustomBytes)
        assertEquals(1024L * 1024L + 2048L, partial.totalUsedBytes)

        val complete = partial.copy(installedFileCount = 3)
        assertTrue(complete.isComplete)
        assertFalse(complete.hasPartialNotoFiles)

        assertEquals("0 B", DanmakuFontSpecs.formatFontSizeBytes(-10L))
        assertEquals("512 B", DanmakuFontSpecs.formatFontSizeBytes(512L))
        assertEquals("2 KB", DanmakuFontSpecs.formatFontSizeBytes(2048L))
        assertEquals("14.7 MB", DanmakuFontSpecs.formatFontSizeBytes((14.7 * 1024 * 1024).toLong()))
    }
}
