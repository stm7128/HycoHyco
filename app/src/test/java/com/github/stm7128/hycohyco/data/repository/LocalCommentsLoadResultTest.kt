package com.github.stm7128.hycohyco.data.repository

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempFile

class LocalCommentsLoadResultTest {

    private fun load(content: String?) =
        if (content == null) {
            loadSanitizedLocalCommentsFileResult(null)
        } else {
            val file = createTempFile("comments", ".json").toFile()
            try {
                file.writeText(content)
                loadSanitizedLocalCommentsFileResult(file.absolutePath)
            } finally {
                file.delete()
            }
        }

    @Test
    fun `コメントなしの正常応答は利用可能として扱う`() {
        val result = load("""{"meta":{"status":200},"data":{"threads":[]}}""")
        assertTrue(result.available)
        assertTrue(result.comments.isEmpty())
    }

    @Test
    fun `取得失敗マーカーとエラー応答はコメントなしと区別する`() {
        assertFalse(load("{}").available)
        assertFalse(load("""{"meta":{"status":500},"data":null}""").available)
        assertFalse(load("壊れたJSON").available)
        assertFalse(load(null).available)
        assertFalse(loadSanitizedLocalCommentsFileResult(File("存在しない/comments.json").path).available)
    }
}
