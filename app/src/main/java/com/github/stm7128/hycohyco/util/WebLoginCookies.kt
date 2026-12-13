package com.github.stm7128.hycohyco.util

import com.github.stm7128.hycohyco.util.safeLogW
import android.webkit.CookieManager

/** WebView の Cookie の削除結果を受け取ってから保存する。 */
internal fun clearWebLoginCookies() {
    try {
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
            }
        }
    } catch (_: RuntimeException) {
        safeLogW("WebLoginCookies", "ログイン用 Cookie の消去を開始できませんでした")
    }
}
