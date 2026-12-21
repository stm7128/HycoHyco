package com.github.stm7128.hycohyco.data.diagnostics

/**
 * 端末内クラッシュ診断の形式・上限・許可項目定義。
 *
 * 例外メッセージ・自由文字列・URL・Cookie・ログ・アカウント/端末/動画識別子・履歴・画面・
 * 絶対パスは保持せず、スキーマ版・アプリ版・API レベル・例外型・許可済みのクラス/メソッド/行番号のみ扱う。
 */
const val CRASH_DIAGNOSTICS_SCHEMA_VERSION: Int = 1
const val MAX_CRASH_FRAMES: Int = 32
const val MAX_CRASH_RECORD_BYTES: Int = 16 * 1024

internal const val MAX_APP_VERSION_LENGTH: Int = 32
internal const val MAX_CLASS_NAME_LENGTH: Int = 200
internal const val MAX_METHOD_NAME_LENGTH: Int = 120
internal const val MIN_STACK_LINE_NUMBER: Int = -2
internal const val MAX_STACK_LINE_NUMBER: Int = 10_000_000
internal const val UNKNOWN_APP_VERSION: String = "unknown"
internal const val FALLBACK_EXCEPTION_TYPE: String = "java.lang.Throwable"

private val APP_VERSION_REGEX = Regex("^[A-Za-z0-9._+-]{1,$MAX_APP_VERSION_LENGTH}$")
private val CLASS_NAME_REGEX = Regex("^[A-Za-z_][A-Za-z0-9_.$]*$")
private val METHOD_NAME_REGEX = Regex("^(<init>|<clinit>|[A-Za-z_$][A-Za-z0-9_.$-]*)$")

/**
 * 許可済み識別子のみで構成されるスタックフレーム。ファイル名やパスは含めない。
 */
data class CrashDiagnosticFrame(
    val className: String,
    val methodName: String,
    val lineNumber: Int,
)

/**
 * 端末内に直近 1 件のみ保存する最小クラッシュ診断レコード。
 */
data class CrashDiagnosticRecord(
    val schemaVersion: Int = CRASH_DIAGNOSTICS_SCHEMA_VERSION,
    val appVersion: String,
    val apiLevel: Int,
    val exceptionType: String,
    val frames: List<CrashDiagnosticFrame>,
)

/**
 * 保存済みクラッシュ診断の読み込み結果。
 */
sealed interface CrashRecordReadResult {
    data object Empty : CrashRecordReadResult
    data class Valid(val record: CrashDiagnosticRecord) : CrashRecordReadResult
    data object CorruptedOrUnsupported : CrashRecordReadResult
    data object ReadError : CrashRecordReadResult
    /** 削除・無効化に失敗した旧記録が残存しているため非表示隔離中。 */
    data object PendingDeletion : CrashRecordReadResult
}

internal fun isValidAppVersion(value: String): Boolean =
    APP_VERSION_REGEX.matches(value)

internal fun sanitizeAppVersion(value: String): String =
    if (isValidAppVersion(value)) value else UNKNOWN_APP_VERSION

internal fun isValidClassName(value: String): Boolean =
    value.isNotEmpty() &&
        value.length <= MAX_CLASS_NAME_LENGTH &&
        !value.contains("..") &&
        CLASS_NAME_REGEX.matches(value)

internal fun isValidMethodName(value: String): Boolean =
    value.isNotEmpty() &&
        value.length <= MAX_METHOD_NAME_LENGTH &&
        !value.contains("..") &&
        METHOD_NAME_REGEX.matches(value)

internal fun isValidLineNumber(value: Int): Boolean =
    value in MIN_STACK_LINE_NUMBER..MAX_STACK_LINE_NUMBER

internal fun sanitizeExceptionType(throwable: Throwable): String {
    val rawName = try {
        throwable.javaClass.name
    } catch (_: Throwable) {
        return FALLBACK_EXCEPTION_TYPE
    }
    return if (isValidClassName(rawName)) rawName else FALLBACK_EXCEPTION_TYPE
}

/**
 * 未捕捉 JVM 例外から許可項目のみを抽出し、[CrashDiagnosticRecord] を構築する。
 *
 * 例外メッセージや `toString()`、ファイルパスは一切参照しない。
 * R8 難読化後の識別子（例: `a.b.c`、`R8$$...`）も許可文字規則の範囲で保持する。
 */
fun buildCrashDiagnosticRecord(
    throwable: Throwable,
    appVersion: String,
    apiLevel: Int,
): CrashDiagnosticRecord {
    val safeVersion = sanitizeAppVersion(appVersion)
    val safeApi = if (apiLevel >= 1) apiLevel else 0
    val safeExceptionType = sanitizeExceptionType(throwable)
    val rawTrace = try {
        throwable.stackTrace
    } catch (_: Throwable) {
        null
    }

    val safeFrames = ArrayList<CrashDiagnosticFrame>(MAX_CRASH_FRAMES)
    if (rawTrace != null) {
        var index = 0
        while (index < rawTrace.size && safeFrames.size < MAX_CRASH_FRAMES) {
            val element = rawTrace[index]
            index++
            if (element == null) continue
            val className = element.className ?: continue
            val methodName = element.methodName ?: continue
            if (!isValidClassName(className) || !isValidMethodName(methodName)) continue
            val line = element.lineNumber
            val safeLine = if (isValidLineNumber(line)) line else -1
            safeFrames.add(
                CrashDiagnosticFrame(
                    className = className,
                    methodName = methodName,
                    lineNumber = safeLine,
                ),
            )
        }
    }

    return CrashDiagnosticRecord(
        schemaVersion = CRASH_DIAGNOSTICS_SCHEMA_VERSION,
        appVersion = safeVersion,
        apiLevel = safeApi,
        exceptionType = safeExceptionType,
        frames = safeFrames,
    )
}

/**
 * プレビュー・クリップボードコピー用に R8 `retrace` 互換形式で整形する。
 * ファイル名や絶対パスを含めないため、位置情報は `Unknown Source:<line>` 表記を用いる。
 */
fun formatCrashDiagnosticForDisplay(record: CrashDiagnosticRecord): String = buildString {
    appendLine("HycoHyco Crash Diagnostic (schema=${record.schemaVersion})")
    appendLine("AppVersion: ${record.appVersion}")
    appendLine("API: ${record.apiLevel}")
    appendLine("Exception: ${record.exceptionType}")
    append("StackTrace:")
    if (record.frames.isEmpty()) {
        append("\n\t(フレームなし)")
        return@buildString
    }
    for (frame in record.frames) {
        append("\n\tat ")
        append(frame.className)
        append('.')
        append(frame.methodName)
        when {
            frame.lineNumber == -2 -> append("(Native Method)")
            frame.lineNumber > 0 -> append("(Unknown Source:${frame.lineNumber})")
            else -> append("(Unknown Source)")
        }
    }
}

/**
 * デバッグビルドの実機確認・単体テスト向けに、実際のクラッシュを起こさずに
 * 表示・コピー・削除・無効化・アカウント切替破棄を確認するための合成サンプルを生成する。
 */
fun createSyntheticCrashDiagnosticSample(
    appVersion: String,
    apiLevel: Int,
): CrashDiagnosticRecord = CrashDiagnosticRecord(
    schemaVersion = CRASH_DIAGNOSTICS_SCHEMA_VERSION,
    appVersion = sanitizeAppVersion(appVersion),
    apiLevel = if (apiLevel >= 1) apiLevel else 0,
    exceptionType = "java.lang.IllegalStateException",
    frames = listOf(
        CrashDiagnosticFrame("a.b.c", "d", 42),
        CrashDiagnosticFrame("com.github.stm7128.hycohyco.player.SyntheticSample", "verifyPreview", 12),
        CrashDiagnosticFrame("com.github.stm7128.hycohyco.HycoHycoApp", "onCreate", 26),
    ),
)
