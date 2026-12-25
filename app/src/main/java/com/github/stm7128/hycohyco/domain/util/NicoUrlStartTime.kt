package com.github.stm7128.hycohyco.domain.util

import java.net.URLDecoder

private const val MAX_START_SECONDS = 24.0 * 3600.0 * 365.0
private const val ACTION_VIEW_NAME = "android.intent.action.VIEW"
private const val ACTION_SEND_NAME = "android.intent.action.SEND"

/**
 * 外部 Intent の種別ごとに解析経路を分離する。
 * `ACTION_VIEW` は URL 厳密検証のみ、`ACTION_SEND` は共有文解析を使用する。
 */
fun resolveExternalNicoIntent(
    action: String?,
    viewData: String?,
    sendText: String?,
): NicoParsedIntent? = when (action) {
    ACTION_VIEW_NAME -> viewData?.let(NicoUrlParser::parseUrlString)
    ACTION_SEND_NAME -> sendText?.let(NicoUrlParser::parse)
    else -> null
}

/**
 * 秒数または "mm:ss" / "hh:mm:ss" 形式の開始時間をミリ秒に変換する。
 * 不正値・非有限値・負数は `0L` を返す。
 */
internal fun parseNicoStartMs(param: String?): Long {
    if (param.isNullOrBlank()) return 0L
    val decoded = runCatching { URLDecoder.decode(param, "UTF-8") }.getOrDefault(param).trim()
    if (decoded.isEmpty()) return 0L

    // 1. 純粋な秒数 (例: "120" や "120.5")
    decoded.toDoubleOrNull()?.let { seconds ->
        if (!seconds.isFinite() || seconds < 0.0 || seconds > MAX_START_SECONDS) return 0L
        return (seconds * 1000.0).toLong()
    }

    // 2. "mm:ss" または "hh:mm:ss" 形式 (例: "01:23", "1:15:30")
    val parts = decoded.split(":")
    if (parts.size !in 2..3) return 0L
    val numbers = parts.map { it.toLongOrNull()?.takeIf { value -> value >= 0L } ?: return 0L }
    val totalSeconds = when (numbers.size) {
        2 -> {
            val m = numbers[0]
            val s = numbers[1]
            if (m > MAX_START_SECONDS.toLong() / 60L || s > MAX_START_SECONDS.toLong()) return 0L
            m * 60L + s
        }
        else -> {
            val h = numbers[0]
            val m = numbers[1]
            val s = numbers[2]
            if (h > MAX_START_SECONDS.toLong() / 3600L || m > MAX_START_SECONDS.toLong() / 60L || s > MAX_START_SECONDS.toLong()) {
                return 0L
            }
            h * 3600L + m * 60L + s
        }
    }
    return if (totalSeconds > MAX_START_SECONDS.toLong()) 0L else totalSeconds * 1000L
}
