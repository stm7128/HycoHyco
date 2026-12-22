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

        val rootCause = IllegalArgumentException("cause cookie user_session=\"nested-secret\" token: \"tok-quoted\"")
        val suppressedError = IllegalStateException("suppressed domand_bid=suppressed-bid Bearer sup-bearer")
        val ex = IllegalStateException("認証失敗 cookie: user_session=secret-cookie-val", rootCause).apply {
            addSuppressed(suppressedError)
        }
        safeLogD("TestTag", "debug active domand_bid=bid99")
        safeLogE("TestTag", "fetch failed", ex)

        assertEquals(2, records.size)
        assertEquals(SafeLogLevel.DEBUG, records[0].level)
        assertFalse(records[0].message.contains("bid99"))
        assertTrue(records[0].message.contains("domand_bid=[REDACTED]"))

        assertEquals(SafeLogLevel.ERROR, records[1].level)
        assertTrue(records[1].message.contains("IllegalStateException"))
        assertTrue(records[1].message.contains("IllegalArgumentException"))
        assertFalse(records[1].message.contains("secret-cookie-val"))
        assertFalse(records[1].message.contains("nested-secret"))
        assertFalse(records[1].message.contains("tok-quoted"))
        assertFalse(records[1].message.contains("suppressed-bid"))
        assertFalse(records[1].message.contains("sup-bearer"))
        assertNull(records[1].throwable)
    }

    @Test
    fun `Debug モードで最終出力先まで未加工 Throwable と原因例外の機密が渡らない`() {
        val written = mutableListOf<Triple<SafeLogLevel, String, String>>()
        SafeLogConfig.isDebugBuild = true
        val androidSink = createAndroidLogSink { level, tag, message ->
            written += Triple(level, tag, message)
        }
        SafeLogConfig.logSink = androidSink

        val cause = IOException("cause user_session_777_rawCauseSecret https://nvapi.nicovideo.jp/x?accessRightKey=ark99")
        val error = IllegalStateException("outer domand_bid=outer-bid-secret", cause)
        safeLogW("FinalTag", "外周メッセージ", error)
        androidSink(SafeLogLevel.ERROR, "DirectTag", "直接送信", error)

        assertEquals(2, written.size)
        for ((_, _, body) in written) {
            assertFalse(body.contains("user_session_777_rawCauseSecret"))
            assertFalse(body.contains("ark99"))
            assertFalse(body.contains("outer-bid-secret"))
            assertTrue(body.contains("[REDACTED]"))
            assertTrue(body.contains("IOException"))
        }
    }

    @Test
    fun `JSON形式の引用符付き機密を途中切れとエスケープ引用符を含めて例外とスタックから除去する`() {
        val written = mutableListOf<String>()
        SafeLogConfig.isDebugBuild = true
        SafeLogConfig.logSink = createAndroidLogSink { _, _, message -> written += message }
        val cause = IOException("{\"accessRightKey\":\"ark\\\"secret-tail\", \"password\":\"unfinished-secret")
        val error = IllegalStateException("outer", cause)
        safeLogE("JsonTag", "payload", error)
        assertEquals(1, written.size)
        assertFalse(written.single().contains("ark"))
        assertFalse(written.single().contains("secret-tail"))
        assertFalse(written.single().contains("unfinished-secret"))
        assertTrue(written.single().contains("\"accessRightKey\":\"[REDACTED]"))
        assertTrue(written.single().contains("IOException"))
    }
}
