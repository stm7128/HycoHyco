package com.github.stm7128.hycohyco.data.api

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException

class BoundedResponseBodyTest {
    @Test
    fun `申告長が上限を超える応答は本文を読まない`() {
        assertThrows(IOException::class.java) {
            readBoundedResponse(declaredSize = 5, maxBytes = 4) { _, _ -> error("本文を読んではいけない") }
        }
    }

    @Test
    fun `実際の長さが上限ちょうどの応答は受け入れる`() {
        val bytes = byteArrayOf(1, 2, 3, 4)
        val input = bytes.inputStream()
        assertArrayEquals(bytes, readBoundedResponse(declaredSize = null, maxBytes = bytes.size) { buffer, count ->
            input.read(buffer, 0, count)
        })
    }

    @Test
    fun `長さ不明または過少申告でも上限の次の一バイトで止まる`() {
        listOf(null, 2L).forEach { declared ->
            val input = ByteArray(10).inputStream()
            assertThrows(IOException::class.java) {
                readBoundedResponse(declared, maxBytes = 4) { buffer, count -> input.read(buffer, 0, count) }
            }
            assertEquals(5, input.available())
        }
    }
}
