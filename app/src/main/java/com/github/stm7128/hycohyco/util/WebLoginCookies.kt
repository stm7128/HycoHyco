package com.github.stm7128.hycohyco.util

import android.webkit.CookieManager
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * WebView の Cookie 消去要求を直列化するキュー。
 * 消去中に届いた再ログイン等の要求は、実行中の消去完了後に改めて 1 回消去してから完了通知する。
 */
internal class WebLoginCookieClearQueue(
    private val startClear: (onComplete: (Boolean) -> Unit) -> Unit,
    private val onClearFinished: (removed: Boolean) -> Unit = {},
    private val onStartError: (RuntimeException) -> Unit = {},
) {
    private val lock = Any()
    private var isClearing = false
    private var pendingClear = false
    private var activeWaiters = mutableListOf<() -> Unit>()
    private var pendingWaiters = mutableListOf<() -> Unit>()

    fun enqueue(onFinished: (() -> Unit)? = null) {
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
            startClear { removed -> handleComplete(removed, failedToStart = false) }
            true
        } catch (error: RuntimeException) {
            onStartError(error)
            false
        }
        if (!started) {
            handleComplete(removed = false, failedToStart = true)
        }
    }

    private fun handleComplete(removed: Boolean, failedToStart: Boolean) {
        if (!failedToStart) {
            onClearFinished(removed)
        }
        val toNotify: List<() -> Unit>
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
                    return notifyAllAndFinish(toNotify + extra)
                }
                startAgain = false
            }
        }
        notifyAllAndFinish(toNotify)
        if (startAgain) {
            runNextClear()
        }
    }

    private fun notifyAllAndFinish(waiters: List<() -> Unit>) {
        for (waiter in waiters) {
            waiter()
        }
    }
}

private val defaultCookieClearQueue = WebLoginCookieClearQueue(
    startClear = { onComplete ->
        val cookies = CookieManager.getInstance()
        val hadCookies = cookies.hasCookies()
        cookies.removeAllCookies { removed ->
            try {
                cookies.flush()
                if (hadCookies && !removed && cookies.hasCookies()) {
                    safeLogW("WebLoginCookies", "ログイン用 Cookie を消去できませんでした")
                }
            } catch (_: RuntimeException) {
                safeLogW("WebLoginCookies", "Cookie の消去結果を保存できませんでした")
            } finally {
                onComplete(removed)
            }
        }
    },
    onStartError = {
        safeLogW("WebLoginCookies", "ログイン用 Cookie の消去を開始できませんでした")
    },
)

/** WebView の Cookie の削除を直列化して実行し、完了後に任意コールバックを通知する。 */
internal fun clearWebLoginCookies(onFinished: (() -> Unit)? = null) {
    defaultCookieClearQueue.enqueue(onFinished)
}

/** 残留 Cookie の消去完了を待機する（直後の再ログインと異常終了後の残留防止用）。 */
internal suspend fun awaitClearWebLoginCookies() = suspendCancellableCoroutine { cont ->
    clearWebLoginCookies {
        if (cont.isActive) cont.resume(Unit)
    }
}
