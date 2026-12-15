package com.github.stm7128.hycohyco.data.api

/**
 * 429 レート制限の待機期限を共有する API 系統区分。
 * 別系統や別セッション世代へ待機期限を波及させないために分離する。
 */
enum class CloudRateLimitGroup {
    WATCH_LATER,
    OWNED_MYLIST_LIST,
    OWNED_MYLIST_DETAIL,
    PUBLIC_MYLIST_DETAIL,
    SERIES_DETAIL,
    WATCH_HISTORY,
}

/**
 * セッション世代と API 系統ごとに 429 待機期限を保持・判定するプロセス共有トラッカー。
 * 画面の再生成やシートの開閉を跨いでも期限を保持し、遅い応答による期限短縮を防ぐ。
 */
class CloudRateLimitTracker(
    private val clockMs: () -> Long = System::currentTimeMillis,
    private val defaultCooldownSeconds: Long = DEFAULT_COOLDOWN_SECONDS,
) {
    private data class Key(
        val sessionGeneration: Long,
        val group: CloudRateLimitGroup,
    )

    private val lock = Any()
    private val deadlines = HashMap<Key, Long>()

    /**
     * 送信前に待機期限を確認し、待機中なら HTTP 送信を行わず 429 例外を送出する。
     */
    fun checkAllowed(sessionGeneration: Long, group: CloudRateLimitGroup) {
        val key = Key(sessionGeneration, group)
        val now = clockMs()
        val until = synchronized(lock) {
            val current = deadlines[key]
            if (current != null && now >= current) {
                deadlines.remove(key)
                null
            } else {
                current
            }
        } ?: return

        val remainSec = ((until - now + 999L) / 1000L).coerceAtLeast(1L)
        throw NicoApiException(
            statusCode = 429,
            retryAfterSeconds = remainSec,
            message = "レート制限中のため、あと約 ${remainSec} 秒待ってから再試行してください",
        )
    }

    /**
     * 429 応答を受信した際に待機期限を記録する。既存のより長い期限は短縮しない。
     */
    fun recordRateLimit(
        sessionGeneration: Long,
        group: CloudRateLimitGroup,
        retryAfterSeconds: Long?,
    ) {
        val cooldownSec = (retryAfterSeconds ?: defaultCooldownSeconds).coerceAtLeast(1L)
        val candidateUntil = clockMs() + cooldownSec * 1000L
        val key = Key(sessionGeneration, group)
        synchronized(lock) {
            val existing = deadlines[key]
            if (existing == null || candidateUntil > existing) {
                deadlines[key] = candidateUntil
            }
        }
    }

    companion object {
        const val DEFAULT_COOLDOWN_SECONDS = 60L
    }
}
