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
 * 現在のシステムアニメーション倍率を取得し、動作中の変更にも追従する。
 *
 * Compose 側が既に `MotionDurationScale` を適用するため、
 * この値は **倍率 0 以下の静止図切替判定** にのみ使用し、再生時間の二重補正は行わない。
 */
@Composable
internal fun rememberSystemAnimatorDurationScale(): Float {
    val override = LocalGuideAnimationScaleOverride.current
    if (override != null) return override

    val context = LocalContext.current
    var scale by remember(context) { mutableFloatStateOf(readAnimatorDurationScale(context)) }

    DisposableEffect(context) {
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
