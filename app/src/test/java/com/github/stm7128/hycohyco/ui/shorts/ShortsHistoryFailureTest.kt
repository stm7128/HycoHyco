package com.github.stm7128.hycohyco.ui.shorts

import com.github.stm7128.hycohyco.util.SafeLogConfig
import com.github.stm7128.hycohyco.util.SafeLogLevel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class ShortsHistoryFailureTest {
    @After
    fun 後処理() { SafeLogConfig.resetForTest() }

    @Test
    fun `保存失敗はデバッグでも例外詳細を出さず警告する`() = runBlocking {
        SafeLogConfig.isDebugBuild = true
        val messages = mutableListOf<String>()
        SafeLogConfig.logSink = { level, tag, message, error ->
            assertEquals(SafeLogLevel.WARN, level)
            assertEquals("ShortsQueueOperations", tag)
            assertNull(error)
            messages += message
        }
        saveShortHistorySafely { throw IllegalStateException("秘密の動画名とuser_session=secret") }
        assertEquals(listOf("ショートの視聴履歴を保存できませんでした"), messages)
    }

    @Test
    fun `保存キャンセルは同じ例外を再送出し警告しない`() = runBlocking {
        var logged = false
        SafeLogConfig.logSink = { _, _, _, _ -> logged = true }
        val cancellation = CancellationException("取消")
        try {
            saveShortHistorySafely { throw cancellation }
            fail("キャンセルが必要です")
        } catch (actual: CancellationException) {
            assertSame(cancellation, actual)
        }
        assertFalse(logged)
    }
}
