package com.github.stm7128.hycohyco.ui.designsystem.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.View
import android.view.Window
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import java.util.WeakHashMap

/**
 * 同一 Window に対する `FLAG_SECURE` 要求を参照カウント管理し、
 * 元から立っていたフラグを誤って解除しないよう復元するレジストリ。
 */
internal object SecureWindowFlagRegistry {
    private data class Entry(var count: Int, val hadFlagBefore: Boolean)

    private val entries = WeakHashMap<Window, Entry>()

    fun acquire(window: Window) {
        val existing = entries[window]
        if (existing != null) {
            existing.count++
            return
        }
        val hadFlag = (window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0
        entries[window] = Entry(count = 1, hadFlagBefore = hadFlag)
        if (!hadFlag) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    fun release(window: Window) {
        val existing = entries[window] ?: return
        existing.count--
        if (existing.count <= 0) {
            entries.remove(window)
            if (!existing.hadFlagBefore) {
                window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
    }
}

private tailrec fun Context.findHostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findHostActivity()
    else -> null
}

private fun View.findSecureTargetWindows(): List<Window> {
    val dialogWindow = (parent as? DialogWindowProvider)?.window
    val activityWindow = context.findHostActivity()?.window
    return listOfNotNull(dialogWindow, activityWindow).distinct()
}

/**
 * 表示中の認証画面に限定してスクリーンショット・画面録画・履歴サムネイルを保護する。
 * 離脱時（[enabled] が false または dispose 時）に元のウィンドウ状態へ戻す。
 */
@Composable
fun HycoSecureWindowEffect(enabled: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, enabled) {
        if (!enabled) {
            return@DisposableEffect onDispose {}
        }
        val windows = view.findSecureTargetWindows()
        windows.forEach(SecureWindowFlagRegistry::acquire)
        onDispose {
            windows.forEach(SecureWindowFlagRegistry::release)
        }
    }
}
