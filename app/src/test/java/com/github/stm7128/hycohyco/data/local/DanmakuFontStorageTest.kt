package com.github.stm7128.hycohyco.data.local

import com.github.stm7128.hycohyco.domain.model.DanmakuFontSlot
import java.io.ByteArrayInputStream
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DanmakuFontStorageTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun fakeOtfBytes(payload: String = "valid"): ByteArray =
        byteArrayOf('O'.code.toByte(), 'T'.code.toByte(), 'T'.code.toByte(), 'O'.code.toByte()) +
            payload.toByteArray(Charsets.UTF_8)

    private fun createStorage(validator: (File) -> Boolean = DanmakuFontStorage::hasValidFontMagicHeader) =
        DanmakuFontStorage(baseDir = tempFolder.newFolder("danmaku_fonts"), fontValidator = validator)

    @Test
    fun `マジックヘッダー判定がOTFとTTFとTTCを許可し不正データを拒否する`() {
        val dir = tempFolder.newFolder("headers")
        val otf = File(dir, "a.otf").apply { writeBytes(fakeOtfBytes()) }
        val ttf = File(dir, "b.ttf").apply { writeBytes(byteArrayOf(0x00, 0x01, 0x00, 0x00, 0x01)) }
        val ttc = File(dir, "c.ttc").apply { writeBytes("ttcfxxxx".toByteArray()) }
        val html = File(dir, "d.otf").apply { writeBytes("<html>not font</html>".toByteArray()) }
        val tiny = File(dir, "e.otf").apply { writeBytes(byteArrayOf(0x4F, 0x54)) }

        assertTrue(DanmakuFontStorage.hasValidFontMagicHeader(otf))
        assertTrue(DanmakuFontStorage.hasValidFontMagicHeader(ttf))
        assertTrue(DanmakuFontStorage.hasValidFontMagicHeader(ttc))
        assertFalse(DanmakuFontStorage.hasValidFontMagicHeader(html))
        assertFalse(DanmakuFontStorage.hasValidFontMagicHeader(tiny))
    }

    @Test
    fun `カスタムフォントの正常取り込みと容量集計と削除ができる`() = runTest {
        val storage = createStorage()
        val bytes = fakeOtfBytes("custom-font-data")

        val imported = storage.importCustomFontFromStream(
            input = ByteArrayInputStream(bytes),
            rawFileName = "/Downloads/MyCustom.otf",
            slot = DanmakuFontSlot.MINCHO,
        )
        assertTrue(imported.isSuccess)
        assertEquals("MyCustom.otf", imported.getOrNull())

        val storedFile = storage.customFileForSlot(DanmakuFontSlot.MINCHO)
        assertTrue(storedFile.isFile)
        assertArrayEquals(bytes, storedFile.readBytes())
        assertEquals(bytes.size.toLong(), storage.inspectPackStatus().customSlotBytes[DanmakuFontSlot.MINCHO])
        assertEquals(bytes.size.toLong(), storage.totalUsedBytes())

        assertTrue(storage.deleteCustomFont(DanmakuFontSlot.MINCHO))
        assertFalse(storedFile.exists())
        assertEquals(0L, storage.totalUsedBytes())
    }

    @Test
    fun `非対応拡張子と上限超過と破損フォントは拒否され一時ファイルを残さない`() = runTest {
        val storage = createStorage()

        val badExt = storage.importCustomFontFromStream(
            input = ByteArrayInputStream(fakeOtfBytes()),
            rawFileName = "font.woff2",
            slot = DanmakuFontSlot.DEFONT,
        )
        assertTrue(badExt.isFailure)

        val tooLarge = storage.importCustomFontFromStream(
            input = ByteArrayInputStream(fakeOtfBytes("0123456789ABCDEF")),
            rawFileName = "big.otf",
            slot = DanmakuFontSlot.DEFONT,
            maxBytes = 8L,
        )
        assertTrue(tooLarge.isFailure)
        assertFalse(storage.tempFileFor(storage.customFileForSlot(DanmakuFontSlot.DEFONT)).exists())

        val corrupt = storage.importCustomFontFromStream(
            input = ByteArrayInputStream("corrupt-text".toByteArray()),
            rawFileName = "broken.ttf",
            slot = DanmakuFontSlot.GOTHIC,
        )
        assertTrue(corrupt.isFailure)
        assertFalse(storage.customFileForSlot(DanmakuFontSlot.GOTHIC).exists())
        assertFalse(storage.tempFileFor(storage.customFileForSlot(DanmakuFontSlot.GOTHIC)).exists())
    }

    @Test
    fun `一括配置は1件でも検証失敗すると既存ファイルを破壊せず一時ファイルを掃除する`() {
        val storage = createStorage()
        storage.notoDir.mkdirs()
        val dest1 = storage.notoFileForSlot(DanmakuFontSlot.DEFONT)
        val dest2 = storage.notoFileForSlot(DanmakuFontSlot.GOTHIC)
        val oldBytes = fakeOtfBytes("existing")
        dest1.writeBytes(oldBytes)

        val tmp1 = storage.tempFileFor(dest1).apply { writeBytes(fakeOtfBytes("new-1")) }
        val tmp2 = storage.tempFileFor(dest2).apply { writeBytes("invalid-2".toByteArray()) }

        val result = storage.installValidatedBatch(listOf(tmp1 to dest1, tmp2 to dest2))
        assertTrue(result.isFailure)
        assertArrayEquals(oldBytes, dest1.readBytes())
        assertFalse(dest2.exists())
        assertFalse(tmp1.exists())
        assertFalse(tmp2.exists())
    }

    @Test
    fun `Notoパック削除はnoto配下のファイルとtmpを削除しカスタムは維持する`() = runTest {
        val storage = createStorage()
        storage.notoDir.mkdirs()
        storage.notoFileForSlot(DanmakuFontSlot.DEFONT).writeBytes(fakeOtfBytes("d"))
        storage.notoFileForSlot(DanmakuFontSlot.GOTHIC).writeBytes(fakeOtfBytes("g"))
        storage.notoFileForSlot(DanmakuFontSlot.MINCHO).writeBytes(fakeOtfBytes("m"))
        File(storage.notoDir, "leftover.tmp").writeBytes(byteArrayOf(1, 2, 3))
        assertTrue(storage.isNotoPackInstalled())

        val customRes = storage.importCustomFontFromStream(
            input = ByteArrayInputStream(fakeOtfBytes("custom")),
            rawFileName = "keep.otf",
            slot = DanmakuFontSlot.MINCHO,
        )
        assertTrue(customRes.isSuccess)

        assertTrue(storage.deleteNotoPack())
        assertFalse(storage.isNotoPackInstalled())
        assertEquals(0, storage.notoDir.listFiles()?.size ?: 0)
        assertTrue(storage.customFileForSlot(DanmakuFontSlot.MINCHO).isFile)
    }

    @Test
    fun `cleanupTempFilesはnotoとcustom配下のtmpのみ削除し本番フォントを保持する`() {
        val storage = createStorage()
        storage.notoDir.mkdirs()
        storage.customDir.mkdirs()
        val notoReal = storage.notoFileForSlot(DanmakuFontSlot.DEFONT).apply { writeBytes(fakeOtfBytes("n")) }
        val customReal = storage.customFileForSlot(DanmakuFontSlot.GOTHIC).apply { writeBytes(fakeOtfBytes("c")) }
        val notoTmp = storage.tempFileFor(notoReal).apply { writeBytes(byteArrayOf(1)) }
        val customTmp = storage.tempFileFor(customReal).apply { writeBytes(byteArrayOf(2)) }

        storage.cleanupTempFiles()

        assertTrue(notoReal.isFile)
        assertTrue(customReal.isFile)
        assertFalse(notoTmp.exists())
        assertFalse(customTmp.exists())
    }
}
