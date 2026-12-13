package com.github.stm7128.hycohyco.ui.player

import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import kotlin.math.roundToInt
import kotlin.math.roundToLong

private const val SEEK_PROGRESS_QUANTIZATION = 100f

internal fun isSeekBarAccessible(durationMs: Long): Boolean = durationMs > 0L

/**
 * 200ms 周期の再生位置更新による TalkBack 毎フレーム読み上げを抑えるため、
 * 進捗率を 1% 刻みに丸めた `0f..1f` の値を返す。
 */
internal fun resolveAccessibleSeekRatio(positionMs: Long, durationMs: Long): Float {
    if (durationMs <= 0L) return 0f
    val raw = (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    return (raw * SEEK_PROGRESS_QUANTIZATION).roundToInt() / SEEK_PROGRESS_QUANTIZATION
}

/**
 * Accessibility の `setProgress` 目標値（`0f..1f`）からシーク先ミリ秒を算出する。
 * 長さ未確定時および NaN は安全に `null` を返す。
 */
internal fun resolveSeekTargetFromProgress(targetProgress: Float, durationMs: Long): Long? {
    if (durationMs <= 0L || targetProgress.isNaN()) return null
    val clamped = targetProgress.coerceIn(0f, 1f)
    return (clamped * durationMs.toDouble()).roundToLong().coerceIn(0L, durationMs)
}

internal fun Modifier.hycoSeekBarSemantics(
    positionProvider: () -> Long,
    durationMs: Long,
    onSeekTo: (Long) -> Unit,
    label: String = "再生位置",
): Modifier = semantics {
    contentDescription = label
    if (isSeekBarAccessible(durationMs)) {
        val ratio = resolveAccessibleSeekRatio(positionProvider(), durationMs)
        progressBarRangeInfo = ProgressBarRangeInfo(current = ratio, range = 0f..1f)
        setProgress { targetValue ->
            val targetMs = resolveSeekTargetFromProgress(targetValue, durationMs) ?: return@setProgress false
            onSeekTo(targetMs)
            true
        }
    } else {
        progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
        stateDescription = "長さ未確定"
    }
}
