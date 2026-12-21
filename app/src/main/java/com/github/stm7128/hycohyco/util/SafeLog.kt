package com.github.stm7128.hycohyco.util

import android.util.Log

internal enum class SafeLogLevel {
    DEBUG,
    INFO,
    WARN,
    ERROR,
}

/**
 * ビルド種別と出力先を制御するログ設定。
 *
 * Release ビルド（[isDebugBuild] == `false`）ではデバッグログを抑止し、
 * 警告・エラーでも例外の完全なメッセージやスタックトレースを出さず例外種別のみを付加する。
 */
internal object SafeLogConfig {
    @Volatile
    var isDebugBuild: Boolean = false

    @Volatile
    internal var logSink: (SafeLogLevel, String, String, Throwable?) -> Unit = ::defaultAndroidLogSink

    internal fun resetForTest() {
        isDebugBuild = false
        logSink = ::defaultAndroidLogSink
    }
}

private val SENSITIVE_COOKIE_REGEX = Regex(
    "(?i)\\b(user_session|domand_bid|nicosid|cookie|authorization)\\s*([=:])\\s*([^;\\s&\"']+)"
)
private val RAW_USER_SESSION_REGEX = Regex("\\buser_session_[A-Za-z0-9_.-]+")
private val BEARER_TOKEN_REGEX = Regex("(?i)\\bBearer\\s+[^\\s\"']+")
private val SENSITIVE_PARAM_REGEX = Regex(
    "(?i)\\b(token|postKey|deleteKey|nicoruKey|accessRightKey|password|secret|sessionId)\\s*=\\s*([^\\s&;,\")']+)"
)
private val URL_QUERY_REGEX = Regex("(https?://[^\\s?#]+)\\?[^\\s#\"')]+")

/** ログ文字列から認証 Cookie・トークン・URL クエリをマスクする。 */
internal fun sanitizeLogText(text: String): String {
    if (text.isEmpty()) return text
    return text
        .replace(BEARER_TOKEN_REGEX, "Bearer [REDACTED]")
        .replace(SENSITIVE_COOKIE_REGEX) { match ->
            "${match.groupValues[1]}${match.groupValues[2]}[REDACTED]"
        }
        .replace(RAW_USER_SESSION_REGEX, "user_session_[REDACTED]")
        .replace(SENSITIVE_PARAM_REGEX) { match ->
            "${match.groupValues[1]}=[REDACTED]"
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

internal fun formatSafeLogSummary(
    message: String,
    throwable: Throwable?,
    debugBuild: Boolean = SafeLogConfig.isDebugBuild,
): String {
    val sanitizedMessage = sanitizeLogText(message)
    if (throwable == null) return sanitizedMessage
    val typeName = resolveErrorTypeName(throwable)
    if (!debugBuild) {
        return "$sanitizedMessage [$typeName]"
    }
    val detail = throwable.message?.let(::sanitizeLogText)?.takeIf { it.isNotBlank() }
    return if (detail != null) {
        "$sanitizedMessage [$typeName: $detail]"
    } else {
        "$sanitizedMessage [$typeName]"
    }
}

private fun defaultAndroidLogSink(
    level: SafeLogLevel,
    tag: String,
    message: String,
    throwable: Throwable?,
) {
    try {
        when (level) {
            SafeLogLevel.DEBUG -> Log.d(tag, message)
            SafeLogLevel.INFO -> Log.i(tag, message)
            SafeLogLevel.WARN -> if (throwable != null) Log.w(tag, message, throwable) else Log.w(tag, message)
            SafeLogLevel.ERROR -> if (throwable != null) Log.e(tag, message, throwable) else Log.e(tag, message)
        }
    } catch (_: Throwable) {
        // JVM 単体テスト環境で android.util.Log が未モックの場合は無視
    }
}

/** Debug ビルド時のみ要約ログを出力する。 */
internal fun safeLogD(tag: String, message: String) {
    if (!SafeLogConfig.isDebugBuild) return
    SafeLogConfig.logSink(SafeLogLevel.DEBUG, tag, sanitizeLogText(message), null)
}

/** 運用上の状態ログをサニタイズして出力する。 */
internal fun safeLogI(tag: String, message: String) {
    SafeLogConfig.logSink(SafeLogLevel.INFO, tag, sanitizeLogText(message), null)
}

/** Release では例外種別と要約のみ出力し、生例外全文やスタックトレースを抑止する。 */
internal fun safeLogW(tag: String, message: String, throwable: Throwable? = null) {
    val debug = SafeLogConfig.isDebugBuild
    val formatted = formatSafeLogSummary(message, throwable, debug)
    SafeLogConfig.logSink(SafeLogLevel.WARN, tag, formatted, if (debug) throwable else null)
}

/** Release では例外種別と要約のみ出力し、生例外全文やスタックトレースを抑止する。 */
internal fun safeLogE(tag: String, message: String, throwable: Throwable? = null) {
    val debug = SafeLogConfig.isDebugBuild
    val formatted = formatSafeLogSummary(message, throwable, debug)
    SafeLogConfig.logSink(SafeLogLevel.ERROR, tag, formatted, if (debug) throwable else null)
}
