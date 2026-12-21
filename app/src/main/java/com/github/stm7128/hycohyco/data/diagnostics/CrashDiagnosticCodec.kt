package com.github.stm7128.hycohyco.data.diagnostics

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import java.nio.charset.StandardCharsets

private const val KEY_SCHEMA_VERSION = "schemaVersion"
private const val KEY_APP_VERSION = "appVersion"
private const val KEY_API_LEVEL = "apiLevel"
private const val KEY_EXCEPTION_TYPE = "exceptionType"
private const val KEY_FRAMES = "frames"
private const val KEY_CLASS_NAME = "className"
private const val KEY_METHOD_NAME = "methodName"
private const val KEY_LINE_NUMBER = "lineNumber"

private val ALLOWED_ROOT_KEYS = setOf(
    KEY_SCHEMA_VERSION,
    KEY_APP_VERSION,
    KEY_API_LEVEL,
    KEY_EXCEPTION_TYPE,
    KEY_FRAMES,
)
private val ALLOWED_FRAME_KEYS = setOf(
    KEY_CLASS_NAME,
    KEY_METHOD_NAME,
    KEY_LINE_NUMBER,
)

/**
 * クラッシュ診断レコードの厳格な JSON シリアライザ／デシリアライザ。
 *
 * 書き込み側はリフレクションや `kotlinx.serialization` 初期化を避けるため手動生成し、
 * [MAX_CRASH_FRAMES] と [MAX_CRASH_RECORD_BYTES]（16 KiB）の上限を厳守する。
 * 読み込み側は許可キー集合・スキーマ版・識別子規則・上限を検証し、不正データは破損扱いとする。
 */
internal object CrashDiagnosticCodec {

    private val strictJson = Json {
        ignoreUnknownKeys = false
        isLenient = false
    }

    /**
     * 許可項目と上限サイズを厳守して UTF-8 JSON バイト列を生成する。
     * 上限を超えるフレームは末尾から省略し、常に妥当な JSON を返す。
     */
    fun encodeBoundedJson(record: CrashDiagnosticRecord): ByteArray {
        val safeVersion = sanitizeAppVersion(record.appVersion)
        val safeApi = if (record.apiLevel >= 1) record.apiLevel else 0
        val safeExceptionType = if (isValidClassName(record.exceptionType)) {
            record.exceptionType
        } else {
            FALLBACK_EXCEPTION_TYPE
        }

        val prefix = StringBuilder(256).apply {
            append('{')
            append('"').append(KEY_SCHEMA_VERSION).append("\":").append(CRASH_DIAGNOSTICS_SCHEMA_VERSION).append(',')
            append('"').append(KEY_APP_VERSION).append("\":\"")
            appendJsonEscaped(this, safeVersion)
            append("\",")
            append('"').append(KEY_API_LEVEL).append("\":").append(safeApi).append(',')
            append('"').append(KEY_EXCEPTION_TYPE).append("\":\"")
            appendJsonEscaped(this, safeExceptionType)
            append("\",")
            append('"').append(KEY_FRAMES).append("\":[")
        }.toString()

        val suffix = "]}"
        val builder = StringBuilder(prefix.length + 512)
        builder.append(prefix)

        var currentBytes = prefix.toByteArray(StandardCharsets.UTF_8).size +
            suffix.toByteArray(StandardCharsets.UTF_8).size
        var writtenFrames = 0

        for (frame in record.frames) {
            if (writtenFrames >= MAX_CRASH_FRAMES) break
            if (!isValidClassName(frame.className) || !isValidMethodName(frame.methodName)) continue
            val safeLine = if (isValidLineNumber(frame.lineNumber)) frame.lineNumber else -1

            val frameJson = buildString(128) {
                if (writtenFrames > 0) append(',')
                append('{')
                append('"').append(KEY_CLASS_NAME).append("\":\"")
                appendJsonEscaped(this, frame.className)
                append("\",")
                append('"').append(KEY_METHOD_NAME).append("\":\"")
                appendJsonEscaped(this, frame.methodName)
                append("\",")
                append('"').append(KEY_LINE_NUMBER).append("\":").append(safeLine)
                append('}')
            }
            val frameBytes = frameJson.toByteArray(StandardCharsets.UTF_8).size
            if (currentBytes + frameBytes > MAX_CRASH_RECORD_BYTES) break

            builder.append(frameJson)
            currentBytes += frameBytes
            writtenFrames++
        }

        builder.append(suffix)
        return builder.toString().toByteArray(StandardCharsets.UTF_8)
    }

    /**
     * バイト列を厳格に検証して復元する。破損・旧/未知スキーマ・超過サイズは
     * [CrashRecordReadResult.CorruptedOrUnsupported] を返す。
     */
    fun decodeStrictJson(bytes: ByteArray): CrashRecordReadResult {
        if (bytes.isEmpty() || bytes.size > MAX_CRASH_RECORD_BYTES) {
            return CrashRecordReadResult.CorruptedOrUnsupported
        }
        val text = try {
            StandardCharsets.UTF_8.newDecoder()
                .decode(java.nio.ByteBuffer.wrap(bytes))
                .toString()
        } catch (_: Throwable) {
            return CrashRecordReadResult.CorruptedOrUnsupported
        }

        val root = try {
            strictJson.parseToJsonElement(text).jsonObject
        } catch (_: Throwable) {
            return CrashRecordReadResult.CorruptedOrUnsupported
        }

        if (root.keys != ALLOWED_ROOT_KEYS) {
            return CrashRecordReadResult.CorruptedOrUnsupported
        }

        val schemaVersion = root.requireInt(KEY_SCHEMA_VERSION)
            ?: return CrashRecordReadResult.CorruptedOrUnsupported
        if (schemaVersion != CRASH_DIAGNOSTICS_SCHEMA_VERSION) {
            return CrashRecordReadResult.CorruptedOrUnsupported
        }

        val appVersion = root.requireString(KEY_APP_VERSION)
            ?: return CrashRecordReadResult.CorruptedOrUnsupported
        if (!isValidAppVersion(appVersion)) {
            return CrashRecordReadResult.CorruptedOrUnsupported
        }

        val apiLevel = root.requireInt(KEY_API_LEVEL)
            ?: return CrashRecordReadResult.CorruptedOrUnsupported
        if (apiLevel < 0) {
            return CrashRecordReadResult.CorruptedOrUnsupported
        }

        val exceptionType = root.requireString(KEY_EXCEPTION_TYPE)
            ?: return CrashRecordReadResult.CorruptedOrUnsupported
        if (!isValidClassName(exceptionType)) {
            return CrashRecordReadResult.CorruptedOrUnsupported
        }

        val framesElement = root[KEY_FRAMES] as? JsonArray
            ?: return CrashRecordReadResult.CorruptedOrUnsupported
        if (framesElement.size > MAX_CRASH_FRAMES) {
            return CrashRecordReadResult.CorruptedOrUnsupported
        }

        val frames = ArrayList<CrashDiagnosticFrame>(framesElement.size)
        for (item in framesElement) {
            val obj = item as? JsonObject ?: return CrashRecordReadResult.CorruptedOrUnsupported
            if (obj.keys != ALLOWED_FRAME_KEYS) {
                return CrashRecordReadResult.CorruptedOrUnsupported
            }
            val className = obj.requireString(KEY_CLASS_NAME)
                ?: return CrashRecordReadResult.CorruptedOrUnsupported
            val methodName = obj.requireString(KEY_METHOD_NAME)
                ?: return CrashRecordReadResult.CorruptedOrUnsupported
            val lineNumber = obj.requireInt(KEY_LINE_NUMBER)
                ?: return CrashRecordReadResult.CorruptedOrUnsupported
            if (!isValidClassName(className) || !isValidMethodName(methodName) || !isValidLineNumber(lineNumber)) {
                return CrashRecordReadResult.CorruptedOrUnsupported
            }
            frames.add(CrashDiagnosticFrame(className, methodName, lineNumber))
        }

        return CrashRecordReadResult.Valid(
            CrashDiagnosticRecord(
                schemaVersion = schemaVersion,
                appVersion = appVersion,
                apiLevel = apiLevel,
                exceptionType = exceptionType,
                frames = frames,
            ),
        )
    }

    private fun JsonObject.requireString(key: String): String? {
        val primitive = this[key] as? JsonPrimitive ?: return null
        return if (primitive.isString) primitive.content else null
    }

    private fun JsonObject.requireInt(key: String): Int? {
        val primitive = this[key] as? JsonPrimitive ?: return null
        return if (!primitive.isString) primitive.intOrNull else null
    }

    private fun appendJsonEscaped(target: StringBuilder, value: String) {
        for (ch in value) {
            when (ch) {
                '"' -> target.append("\\\"")
                '\\' -> target.append("\\\\")
                '\n' -> target.append("\\n")
                '\r' -> target.append("\\r")
                '\t' -> target.append("\\t")
                else -> if (ch.code in 0x00..0x1F) {
                    target.append("\\u")
                    target.append(ch.code.toString(16).padStart(4, '0'))
                } else {
                    target.append(ch)
                }
            }
        }
    }
}
