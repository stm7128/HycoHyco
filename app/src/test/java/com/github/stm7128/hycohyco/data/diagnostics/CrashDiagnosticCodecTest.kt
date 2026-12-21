package com.github.stm7128.hycohyco.data.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets

/**
 * [CrashDiagnosticCodec] と許可項目サニタイズ・上限・難読化記号互換性の単体テスト。
 */
class CrashDiagnosticCodecTest {

    @Test
    fun `許可項目とR8難読化後の識別子を保持し機密メッセージや絶対パスを除外する`() {
        val secretMsg = "user_session=secret_cookie_123 https://nicovideo.jp/watch/sm9?token=abc /data/user/0/app/file.db"
        val error = IllegalStateException(secretMsg).apply {
            stackTrace = arrayOf(
                StackTraceElement("a.b.c", "d", "/home/dev/secret/Main.kt", 42),
                StackTraceElement("o.x1.R8\$\$SyntheticClass", "<init>", "SourceFile", 12),
                StackTraceElement("com.github.stm7128.hycohyco.Foo", "bar-impl", "Foo.kt", 88),
                StackTraceElement("https://evil.example/leak", "m", "x.kt", 1),
                StackTraceElement("valid.Class", "cookie=abc", "x.kt", 2),
                StackTraceElement("valid.Native", "n", null, -2),
            )
        }

        val record = buildCrashDiagnosticRecord(error, appVersion = "1.12.0", apiLevel = 34)
        val encoded = CrashDiagnosticCodec.encodeBoundedJson(record)
        val jsonText = String(encoded, StandardCharsets.UTF_8)

        assertFalse(jsonText.contains("secret_cookie_123"))
        assertFalse(jsonText.contains("user_session"))
        assertFalse(jsonText.contains("token=abc"))
        assertFalse(jsonText.contains("/home/dev/secret"))
        assertFalse(jsonText.contains("/data/user/0"))
        assertFalse(jsonText.contains("sm9"))
        assertFalse(jsonText.contains("evil.example"))
        assertFalse(jsonText.contains("cookie=abc"))
        assertFalse(jsonText.contains("fileName"))

        val decoded = CrashDiagnosticCodec.decodeStrictJson(encoded)
        assertTrue(decoded is CrashRecordReadResult.Valid)
        val valid = (decoded as CrashRecordReadResult.Valid).record
        assertEquals(CRASH_DIAGNOSTICS_SCHEMA_VERSION, valid.schemaVersion)
        assertEquals("1.12.0", valid.appVersion)
        assertEquals(34, valid.apiLevel)
        assertEquals("java.lang.IllegalStateException", valid.exceptionType)
        assertEquals(4, valid.frames.size)
        assertEquals(CrashDiagnosticFrame("a.b.c", "d", 42), valid.frames[0])
        assertEquals(CrashDiagnosticFrame("o.x1.R8\$\$SyntheticClass", "<init>", 12), valid.frames[1])
        assertEquals(CrashDiagnosticFrame("com.github.stm7128.hycohyco.Foo", "bar-impl", 88), valid.frames[2])
        assertEquals(CrashDiagnosticFrame("valid.Native", "n", -2), valid.frames[3])

        val display = formatCrashDiagnosticForDisplay(valid)
        assertTrue(display.contains("\tat a.b.c.d(Unknown Source:42)"))
        assertTrue(display.contains("\tat valid.Native.n(Native Method)"))
        assertFalse(display.contains("Main.kt"))
    }

    @Test
    fun `フレーム数上限32件とバイトサイズ上限16KiBを厳守して妥当なJSONを生成する`() {
        val longClass = "a." + "b".repeat(190)
        val longMethod = "m" + "x".repeat(115)
        val manyFrames = (1..60).map { i ->
            CrashDiagnosticFrame(longClass, longMethod, i)
        }
        val encoded = CrashDiagnosticCodec.encodeBoundedJson(
            CrashDiagnosticRecord(
                appVersion = "1.12.0",
                apiLevel = 35,
                exceptionType = "java.lang.RuntimeException",
                frames = manyFrames,
            ),
        )
        assertTrue("16 KiB を超過: ${encoded.size}", encoded.size <= MAX_CRASH_RECORD_BYTES)
        val decoded = CrashDiagnosticCodec.decodeStrictJson(encoded) as CrashRecordReadResult.Valid
        assertTrue(decoded.record.frames.size <= MAX_CRASH_FRAMES)
        assertTrue(decoded.record.frames.isNotEmpty())
    }

    @Test
    fun `異常なアプリ版と未知の例外型や破損・旧スキーマ・追加キーJSONを拒否する`() {
        val sanitized = buildCrashDiagnosticRecord(
            RuntimeException("ignored"),
            appVersion = "1.0 /secret user_session=x",
            apiLevel = 0,
        )
        assertEquals("unknown", sanitized.appVersion)
        assertEquals(0, sanitized.apiLevel)

        val invalidSamples = listOf(
            "",
            "{broken",
            """{"schemaVersion":0,"appVersion":"1.0","apiLevel":34,"exceptionType":"java.lang.Error","frames":[]}""",
            """{"schemaVersion":2,"appVersion":"1.0","apiLevel":34,"exceptionType":"java.lang.Error","frames":[]}""",
            """{"schemaVersion":1,"appVersion":"1.0","apiLevel":34,"exceptionType":"java.lang.Error","frames":[],"extra":"x"}""",
            """{"schemaVersion":1,"appVersion":"1.0","apiLevel":34,"exceptionType":"https://bad","frames":[]}""",
            """{"schemaVersion":1,"appVersion":"1.0","apiLevel":34,"exceptionType":"java.lang.Error","frames":[{"className":"a.b","methodName":"c","lineNumber":1,"fileName":"leak.kt"}]}""",
            "a".repeat(MAX_CRASH_RECORD_BYTES + 1),
        )
        for (sample in invalidSamples) {
            val result = CrashDiagnosticCodec.decodeStrictJson(sample.toByteArray(StandardCharsets.UTF_8))
            assertEquals("拒否されるべき入力: $sample", CrashRecordReadResult.CorruptedOrUnsupported, result)
        }
    }

    @Test
    fun `合成サンプルは往復変換でき機密情報を含まない`() {
        val sample = createSyntheticCrashDiagnosticSample("1.12.0-debug", 34)
        val encoded = CrashDiagnosticCodec.encodeBoundedJson(sample)
        val decoded = CrashDiagnosticCodec.decodeStrictJson(encoded)
        assertEquals(CrashRecordReadResult.Valid(sample), decoded)
        assertTrue(formatCrashDiagnosticForDisplay(sample).contains("HycoHyco Crash Diagnostic (schema=1)"))
    }
}
