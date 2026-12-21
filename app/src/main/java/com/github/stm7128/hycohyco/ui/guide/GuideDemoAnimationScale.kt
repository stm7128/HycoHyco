package com.github.stm7128.hycohyco.ui.guide

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

/**
 * テスト時にシステムのアニメーション倍率を差し替えるための CompositionLocal。
 * `null` の場合は端末の `Settings.Global.ANIMATOR_DURATION_SCALE` を監視する。
 */
val LocalGuideAnimationScaleOverride = compositionLocalOf<Float?> { null }

/**
 * 現在のシステムアニメーション倍率を取得し、`enabled == true`（ガイド表示中）のみ
 * 動作中の変更を追従監視する。
 *
 * - 非表示中は `ContentObserver` を登録しない。
 * - `enabled` が `true` に戻ったフレームで同期的に最新値を再読込し、
 *   倍率 0 での一瞬の誤再生を防ぐ。
 * - Compose 側が既に `MotionDurationScale` を適用するため、
 *   この値は **倍率 0 以下の静止図切替判定** にのみ使用し、再生時間の二重補正は行わない。
 */
@Composable
internal fun rememberSystemAnimatorDurationScale(enabled: Boolean = true): Float {
    val override = LocalGuideAnimationScaleOverride.current
    if (override != null) return override

    val context = LocalContext.current
    // enabled をキーに含め、再表示フレームで即座に最新のシステム設定を読み直す
    var scale by remember(context, enabled) { mutableFloatStateOf(readAnimatorDurationScale(context)) }

    DisposableEffect(context, enabled) {
        if (!enabled) {
            return@DisposableEffect onDispose {}
        }
        scale = readAnimatorDurationScale(context)
        val resolver = context.contentResolver
        val uri = Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE)
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                scale = readAnimatorDurationScale(context)
            }
        }
        try {
            resolver.registerContentObserver(uri, false, observer)
        } catch (_: Exception) {
            // ContentObserver 登録失敗時は初期値を維持する
        }
        onDispose {
            try {
                resolver.unregisterContentObserver(observer)
            } catch (_: Exception) {
                // 既に解除済みの場合は無視する
            }
        }
    }
    return scale
}

private fun readAnimatorDurationScale(context: Context): Float = runCatching {
    Settings.Global.getFloat(
        context.contentResolver,
        Settings.Global.ANIMATOR_DURATION_SCALE,
        1f,
    )
}.getOrDefault(1f)
