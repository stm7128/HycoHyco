package com.github.stm7128.hycohyco.util

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class ReleaseLogSanitizationTest {

    private data class RecordedLog(
        val level: SafeLogLevel,
        val tag: String,
        val message: String,
        val throwable: Throwable?,
    )

    @After
    fun tearDown() {
        SafeLogConfig.resetForTest()
    }

    @Test
    fun `Release モードではデバッグログを抑止し例外種別と要約のみ出力して機密を漏らさない`() {
        val records = mutableListOf<RecordedLog>()
        SafeLogConfig.isDebugBuild = false
        SafeLogConfig.logSink = { level, tag, message, throwable ->
            records += RecordedLog(level, tag, message, throwable)
        }

        val sensitiveException = IOException(
            "failed cookie=user_session=super-secret-session; domand_bid=bid-secret Authorization: Bearer tok123 https://nvapi.nicovideo.jp/v1/x?postKey=pk999"
        )

        safeLogD("TestTag", "debug only secret user_session=abc")
        safeLogW("TestTag", "マイリスト更新失敗 user_session=inline-secret", sensitiveException)
        safeLogE("TestTag", "コメント投稿失敗 https://nvapi.nicovideo.jp/v1/comment?deleteKey=dk123", IllegalStateException("raw secret message"))

        assertEquals(2, records.size)
        val warn = records[0]
        val error = records[1]

        assertEquals(SafeLogLevel.WARN, warn.level)
        assertNull(warn.throwable)
        assertTrue(warn.message.contains("マイリスト更新失敗"))
        assertTrue(warn.message.contains("[IOException]"))
        assertFalse(warn.message.contains("super-secret-session"))
        assertFalse(warn.message.contains("bid-secret"))
        assertFalse(warn.message.contains("tok123"))
        assertFalse(warn.message.contains("pk999"))
        assertFalse(warn.message.contains("inline-secret"))

        assertEquals(SafeLogLevel.ERROR, error.level)
        assertNull(error.throwable)
        assertTrue(error.message.contains("[IllegalStateException]"))
        assertFalse(error.message.contains("raw secret message"))
        assertFalse(error.message.contains("dk123"))
    }

    @Test
    fun `Debug モードではデバッグログと診断詳細を残しつつインライン機密をマスクする`() {
        val records = mutableListOf<RecordedLog>()
        SafeLogConfig.isDebugBuild = true
        SafeLogConfig.logSink = { level, tag, message, throwable ->
            records += RecordedLog(level, tag, message, throwable)
        }

        val ex = IllegalStateException("認証失敗 cookie: user_session=secret-cookie-val")
        safeLogD("TestTag", "debug active domand_bid=bid99")
        safeLogE("TestTag", "fetch failed", ex)

        assertEquals(2, records.size)
        assertEquals(SafeLogLevel.DEBUG, records[0].level)
        assertFalse(records[0].message.contains("bid99"))
        assertTrue(records[0].message.contains("domand_bid=[REDACTED]"))

        assertEquals(SafeLogLevel.ERROR, records[1].level)
        assertTrue(records[1].message.contains("IllegalStateException"))
        assertFalse(records[1].message.contains("secret-cookie-val"))
        assertEquals(ex, records[1].throwable)
    }
}
