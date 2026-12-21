package com.github.stm7128.hycohyco.util

import android.webkit.CookieManager
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/** WebView ログイン用 Cookie の消去結果。 */
internal enum class WebLoginCookieClearResult {
    CLEARED,
    START_FAILED,
    COOKIES_REMAIN,
}

/** 消去コールバック・永続化結果・残留確認から [WebLoginCookieClearResult] を判定する。 */
internal fun evaluateWebLoginCookieClearResult(
    hasCookiesAfter: Boolean,
    flushFailed: Boolean,
): WebLoginCookieClearResult = when {
    hasCookiesAfter -> WebLoginCookieClearResult.COOKIES_REMAIN
    flushFailed -> WebLoginCookieClearResult.START_FAILED
    else -> WebLoginCookieClearResult.CLEARED
}

/**
 * WebView の Cookie 消去要求を直列化するキュー。
 * 消去中に届いた再ログイン等の要求は、実行中の消去完了後に改めて 1 回消去してから完了通知する。
 */
internal class WebLoginCookieClearQueue(
    private val startClear: (onComplete: (WebLoginCookieClearResult) -> Unit) -> Unit,
    private val onClearFinished: (result: WebLoginCookieClearResult) -> Unit = {},
    private val onStartError: (RuntimeException) -> Unit = {},
) {
    private val lock = Any()
    private var isClearing = false
    private var pendingClear = false
    private var activeWaiters = mutableListOf<(WebLoginCookieClearResult) -> Unit>()
    private var pendingWaiters = mutableListOf<(WebLoginCookieClearResult) -> Unit>()

    fun enqueue(onFinished: ((WebLoginCookieClearResult) -> Unit)? = null) {
        val shouldStart = synchronized(lock) {
            if (isClearing) {
                pendingClear = true
                if (onFinished != null) pendingWaiters.add(onFinished)
                false
            } else {
                isClearing = true
                if (onFinished != null) activeWaiters.add(onFinished)
                true
            }
        }
        if (shouldStart) {
            runNextClear()
        }
    }

    private fun runNextClear() {
        val started = try {
            startClear { result -> handleComplete(result, failedToStart = false) }
            true
        } catch (error: RuntimeException) {
            onStartError(error)
            false
        }
        if (!started) {
            handleComplete(WebLoginCookieClearResult.START_FAILED, failedToStart = true)
        }
    }

    private fun handleComplete(result: WebLoginCookieClearResult, failedToStart: Boolean) {
        if (!failedToStart) {
            onClearFinished(result)
        }
        val toNotify: List<(WebLoginCookieClearResult) -> Unit>
        val startAgain: Boolean
        synchronized(lock) {
            toNotify = activeWaiters
            activeWaiters = mutableListOf()
            if (pendingClear && !failedToStart) {
                pendingClear = false
                activeWaiters = pendingWaiters
                pendingWaiters = mutableListOf()
                startAgain = true
            } else {
                val extra = pendingWaiters
                pendingWaiters = mutableListOf()
                pendingClear = false
                isClearing = false
                if (extra.isNotEmpty()) {
                    return notifyAllAndFinish(toNotify + extra, result)
                }
                startAgain = false
            }
        }
        notifyAllAndFinish(toNotify, result)
        if (startAgain) {
            runNextClear()
        }
    }

    private fun notifyAllAndFinish(
        waiters: List<(WebLoginCookieClearResult) -> Unit>,
        result: WebLoginCookieClearResult,
    ) {
        for (waiter in waiters) {
            waiter(result)
        }
    }
}

/** テスト可能な CookieManager 消去実行本体。Cookie が元からない場合は [WebLoginCookieClearResult.CLEARED] を返す。 */
internal fun executeCookieManagerClear(
    removeAllCookies: ((Boolean) -> Unit) -> Unit,
    flushCookies: () -> Unit,
    hasCookies: () -> Boolean,
    onComplete: (WebLoginCookieClearResult) -> Unit,
    onWarning: (String) -> Unit = { safeLogW("WebLoginCookies", it) },
) {
    removeAllCookies { _ ->
        var flushFailed = false
        try {
            flushCookies()
        } catch (_: RuntimeException) {
            flushFailed = true
            onWarning("Cookie の消去結果を保存できませんでした")
        }
        val result = try {
            val remaining = hasCookies()
            if (remaining) {
                onWarning("ログイン用 Cookie を消去できませんでした")
            }
            evaluateWebLoginCookieClearResult(
                hasCookiesAfter = remaining,
                flushFailed = flushFailed,
            )
        } catch (_: RuntimeException) {
            onWarning("ログイン用 Cookie の残留状態を確認できませんでした")
            WebLoginCookieClearResult.START_FAILED
        }
        onComplete(result)
    }
}

private val defaultCookieClearQueue = WebLoginCookieClearQueue(
    startClear = { onComplete ->
        val cookies = CookieManager.getInstance()
        executeCookieManagerClear(
            removeAllCookies = { callback -> cookies.removeAllCookies(callback) },
            flushCookies = cookies::flush,
            hasCookies = cookies::hasCookies,
            onComplete = onComplete,
        )
    },
    onStartError = {
        safeLogW("WebLoginCookies", "ログイン用 Cookie の消去を開始できませんでした")
    },
)

/** WebView の Cookie の削除を直列化して実行し、完了後に任意コールバックを通知する。 */
internal fun clearWebLoginCookies(onFinished: (() -> Unit)? = null) {
    defaultCookieClearQueue.enqueue(onFinished?.let { callback -> { _ -> callback() } })
}

/** 残留 Cookie の消去完了と結果を待機する（直後の再ログインと異常終了後の残留防止用）。 */
internal suspend fun awaitClearWebLoginCookies(): WebLoginCookieClearResult =
    suspendCancellableCoroutine { cont ->
        defaultCookieClearQueue.enqueue { result ->
            if (cont.isActive) cont.resume(result)
        }
    }
