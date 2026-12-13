package com.github.stm7128.hycohyco.util

import android.util.Log

/**
 * JVM 単体テスト環境で [android.util.Log] が未モックの場合にも安全に無視するログ出力ラッパー。
 */
internal fun safeLogD(tag: String, message: String) {
    try {
        Log.d(tag, message)
    } catch (_: Throwable) {
    }
}

internal fun safeLogW(tag: String, message: String, throwable: Throwable? = null) {
    try {
        if (throwable != null) {
            Log.w(tag, message, throwable)
        } else {
            Log.w(tag, message)
        }
    } catch (_: Throwable) {
    }
}

internal fun safeLogE(tag: String, message: String, throwable: Throwable? = null) {
    try {
        if (throwable != null) {
            Log.e(tag, message, throwable)
        } else {
            Log.e(tag, message)
        }
    } catch (_: Throwable) {
    }
}
