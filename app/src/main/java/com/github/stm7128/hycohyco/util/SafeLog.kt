package com.github.stm7128.hycohyco.util

import android.util.Log

internal enum class SafeLogLevel {
    DEBUG,
    INFO,
    WARN,
    ERROR,
}

private const val MAX_DEBUG_CAUSE_DEPTH = 8
private const val MAX_DEBUG_STACKTRACE_CHARS = 16_384

/**
 * ビルド種別と出力先を制御するログ設定。
 *
 * Release ビルド（[isDebugBuild] == `false`）ではデバッグログを抑止し、
 * 警告・エラーでも例外の完全なメッセージやスタックトレースを出さず例外種別のみを付加する。
 * Debug ビルドでも未加工の [Throwable] は最終出力先へ渡さず、原因例外を含めてマスクした文字列を出力する。
 */
internal object SafeLogConfig {
    @Volatile
    var isDebugBuild: Boolean = false

    @Volatile
    internal var logSink: (SafeLogLevel, String, String, Throwable?) -> Unit = defaultAndroidLogSink

    internal fun resetForTest() {
        isDebugBuild = false
        logSink = defaultAndroidLogSink
    }
}

private val SENSITIVE_COOKIE_REGEX = Regex(
    "(?i)\\b(user_session|domand_bid|nicosid|cookie|authorization)\\s*([=:])\\s*(?:\"([^\"\\r\\n]+)\"|'([^'\\r\\n]+)'|([^;\\s&\"']+))"
)
private val RAW_USER_SESSION_REGEX = Regex("\\buser_session_[A-Za-z0-9_.-]+")
private val BEARER_TOKEN_REGEX = Regex("(?i)\\bBearer\\s+[^\\s\"']+")
private val SENSITIVE_PARAM_REGEX = Regex(
    "(?i)\\b(token|postKey|deleteKey|nicoruKey|accessRightKey|password|secret|sessionId)\\s*([=:])\\s*(?:\"([^\"\\r\\n]+)\"|'([^'\\r\\n]+)'|([^\\s&;,\")']+))"
)
private val URL_QUERY_REGEX = Regex("(https?://[^\\s?#]+)\\?[^\\s#\"')]+")
// 閉じ引用符がない例外断片も行末まで隠し、次のスタックフレームは残す。
private val JSON_SENSITIVE_VALUE_REGEX = Regex(
    """(?i)("(?:user_session|domand_bid|nicosid|cookie|authorization|token|postKey|deleteKey|nicoruKey|accessRightKey|password|secret|sessionId)"\s*:\s*")(?:\\[^\r\n]?|[^"\\\r\n])*+"""
)

/** ログ文字列から認証 Cookie・トークン・URL クエリをマスクする。 */
internal fun sanitizeLogText(text: String): String {
    if (text.isEmpty()) return text
    return text
        .replace(JSON_SENSITIVE_VALUE_REGEX) { "${it.groupValues[1]}[REDACTED]" }
        .replace(BEARER_TOKEN_REGEX, "Bearer [REDACTED]")
        .replace(SENSITIVE_COOKIE_REGEX) { match ->
            "${match.groupValues[1]}${match.groupValues[2]}[REDACTED]"
        }
        .replace(RAW_USER_SESSION_REGEX, "user_session_[REDACTED]")
        .replace(SENSITIVE_PARAM_REGEX) { match ->
            "${match.groupValues[1]}${match.groupValues[2]}[REDACTED]"
        }
        .replace(URL_QUERY_REGEX) { match ->
            "${match.groupValues[1]}?[REDACTED]"
        }
}

internal fun resolveErrorTypeName(throwable: Throwable): String {
    return throwable::class.java.simpleName.ifBlank {
        throwable::class.java.name.substringAfterLast('.').ifBlank { "Throwable" }
    }
}

private fun formatSingleDebugThrowable(throwable: Throwable): String {
    val typeName = resolveErrorTypeName(throwable)
    val detail = throwable.message?.let(::sanitizeLogText)?.takeIf { it.isNotBlank() }
    return if (detail != null) "$typeName: $detail" else typeName
}

private fun appendDebugThrowableSummary(
    throwable: Throwable,
    visited: MutableSet<Throwable>,
    depth: Int,
): String {
    if (!visited.add(throwable)) return "${resolveErrorTypeName(throwable)} (circular)"
    val parts = mutableListOf(formatSingleDebugThrowable(throwable))
    if (depth < MAX_DEBUG_CAUSE_DEPTH) {
        val suppressed = throwable.suppressed
        if (suppressed.isNotEmpty()) {
            val suppressedSummaries = suppressed.map { appendDebugThrowableSummary(it, visited, depth + 1) }
            parts += "suppressed=[${suppressedSummaries.joinToString(", ")}]"
        }
        val cause = throwable.cause
        if (cause != null) {
            parts += "caused by ${appendDebugThrowableSummary(cause, visited, depth + 1)}"
        }
    }
    return parts.joinToString("; ")
}

internal fun formatSafeLogSummary(
    message: String,
    throwable: Throwable?,
    debugBuild: Boolean = SafeLogConfig.isDebugBuild,
): String {
    val sanitizedMessage = sanitizeLogText(message)
    if (throwable == null) return sanitizedMessage
    if (!debugBuild) {
        return "$sanitizedMessage [${resolveErrorTypeName(throwable)}]"
    }
    val visited = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<Throwable, Boolean>())
    val summary = appendDebugThrowableSummary(throwable, visited, depth = 0)
    return "$sanitizedMessage [$summary]"
}

internal fun formatSafeDebugLogMessage(message: String, throwable: Throwable): String {
    val summary = formatSafeLogSummary(message, throwable, debugBuild = true)
    val sanitizedTrace = sanitizeLogText(throwable.stackTraceToString())
    val clippedTrace = if (sanitizedTrace.length > MAX_DEBUG_STACKTRACE_CHARS) {
        sanitizedTrace.take(MAX_DEBUG_STACKTRACE_CHARS) + "...[truncated]"
    } else {
        sanitizedTrace
    }
    return "$summary\n$clippedTrace"
}

private fun writePlatformLog(level: SafeLogLevel, tag: String, message: String) {
    when (level) {
        SafeLogLevel.DEBUG -> Log.d(tag, message)
        SafeLogLevel.INFO -> Log.i(tag, message)
        SafeLogLevel.WARN -> Log.w(tag, message)
        SafeLogLevel.ERROR -> Log.e(tag, message)
    }
}

/**
 * 最終出力先（既定は `android.util.Log`）向けのシンクを生成する。
 * 引数に未加工の [Throwable] が渡された場合でも、プラットフォーム側へはサニタイズ済み文字列のみ渡す。
 */
internal fun createAndroidLogSink(
    writer: (SafeLogLevel, String, String) -> Unit = ::writePlatformLog,
): (SafeLogLevel, String, String, Throwable?) -> Unit = { level, tag, message, throwable ->
    val safeMessage = when {
        throwable == null -> sanitizeLogText(message)
        SafeLogConfig.isDebugBuild -> formatSafeDebugLogMessage(message, throwable)
        else -> formatSafeLogSummary(message, throwable, debugBuild = false)
    }
    try {
        writer(level, tag, safeMessage)
    } catch (_: Throwable) {
        // JVM 単体テスト環境で android.util.Log が未モックの場合は無視
    }
}

private val defaultAndroidLogSink = createAndroidLogSink()

/** Debug ビルド時のみ要約ログを出力する。 */
internal fun safeLogD(tag: String, message: String) {
    if (!SafeLogConfig.isDebugBuild) return
    SafeLogConfig.logSink(SafeLogLevel.DEBUG, tag, sanitizeLogText(message), null)
}

/** 運用上の状態ログをサニタイズして出力する。 */
internal fun safeLogI(tag: String, message: String) {
    SafeLogConfig.logSink(SafeLogLevel.INFO, tag, sanitizeLogText(message), null)
}

/** Release では例外種別と要約のみ出力し、Debug でも未加工 Throwable を最終出力先へ渡さない。 */
internal fun safeLogW(tag: String, message: String, throwable: Throwable? = null) {
    val debug = SafeLogConfig.isDebugBuild
    val formatted = when {
        throwable == null -> sanitizeLogText(message)
        debug -> formatSafeDebugLogMessage(message, throwable)
        else -> formatSafeLogSummary(message, throwable, debugBuild = false)
    }
    SafeLogConfig.logSink(SafeLogLevel.WARN, tag, formatted, null)
}

/** Release では例外種別と要約のみ出力し、Debug でも未加工 Throwable を最終出力先へ渡さない。 */
internal fun safeLogE(tag: String, message: String, throwable: Throwable? = null) {
    val debug = SafeLogConfig.isDebugBuild
    val formatted = when {
        throwable == null -> sanitizeLogText(message)
        debug -> formatSafeDebugLogMessage(message, throwable)
        else -> formatSafeLogSummary(message, throwable, debugBuild = false)
    }
    SafeLogConfig.logSink(SafeLogLevel.ERROR, tag, formatted, null)
}
