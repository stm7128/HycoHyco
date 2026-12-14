package com.github.stm7128.hycohyco.player

import android.content.Context
import android.content.Intent
import androidx.media3.common.Player
import com.github.stm7128.hycohyco.player.model.PlaybackSnapshot
import com.github.stm7128.hycohyco.player.service.HycoPlaybackService
import com.github.stm7128.hycohyco.util.safeLogI
import com.github.stm7128.hycohyco.util.safeLogW

private const val POLICY_TAG = "PlaybackCommandDispatcher"

/** ウィジェット等の外部操作から返却する実行結果。 */
data class WidgetCommandResult(
    val executed: Boolean,
    val shouldOpenApp: Boolean = false,
    val shouldResetWidget: Boolean = false,
)

/** 操作結果とメディア/サービス状態に応じたウィジェット後処理方針を純粋判定する。 */
internal fun resolveWidgetCommandOutcome(
    mediaItemCount: Int,
    serviceStarted: Boolean,
    executed: Boolean,
    isTransitioning: Boolean = false,
): WidgetCommandResult = when {
    !isTransitioning && mediaItemCount <= 0 -> WidgetCommandResult(
        executed = false,
        shouldOpenApp = true,
        shouldResetWidget = true,
    )
    !serviceStarted -> WidgetCommandResult(
        executed = false,
        shouldOpenApp = true,
        shouldResetWidget = false,
    )
    else -> WidgetCommandResult(
        executed = executed,
        shouldOpenApp = !executed,
        shouldResetWidget = false,
    )
}

/** 再生/一時停止トグル時に実行すべき操作種別。 */
internal enum class PlaybackToggleAction {
    NONE_NO_MEDIA,
    PAUSE,
    SEEK_TO_START_AND_PLAY,
    PREPARE_AND_PLAY,
    PLAY,
}

/** 再生・一時停止トグル時の操作内容を純粋判定する。 */
internal fun resolvePlaybackToggleAction(
    mediaItemCount: Int,
    isPlaying: Boolean,
    playWhenReady: Boolean,
    playbackState: Int,
    currentPositionMs: Long,
    durationMs: Long,
): PlaybackToggleAction {
    if (mediaItemCount <= 0) return PlaybackToggleAction.NONE_NO_MEDIA
    if (PlaybackSnapshot.isPlaybackActiveOrBuffering(isPlaying, playWhenReady, true, playbackState)) {
        return PlaybackToggleAction.PAUSE
    }
    val isAtEnd = playbackState == Player.STATE_ENDED ||
        (durationMs > 0L && currentPositionMs >= durationMs)
    return when {
        isAtEnd -> PlaybackToggleAction.SEEK_TO_START_AND_PLAY
        playbackState == Player.STATE_IDLE -> PlaybackToggleAction.PREPARE_AND_PLAY
        else -> PlaybackToggleAction.PLAY
    }
}

/** シーク差分適用後の移動先位置（ms）を算出する。対象メディア不在時は null。 */
internal fun resolveSeekTargetMs(
    mediaItemCount: Int,
    currentPositionMs: Long,
    durationMs: Long,
    deltaMs: Long,
): Long? {
    if (mediaItemCount <= 0) return null
    val maxTarget = if (durationMs > 0L) durationMs else Long.MAX_VALUE
    return (currentPositionMs + deltaMs).coerceIn(0L, maxTarget)
}

/** [HycoPlaybackService] を安全に起動し、失敗時は警告ログを記録する。 */
internal fun startHycoPlaybackServiceSafely(context: Context): Boolean {
    return try {
        context.startService(Intent(context, HycoPlaybackService::class.java))
        true
    } catch (e: Exception) {
        safeLogW(POLICY_TAG, "再生サービスの起動に失敗しました", e)
        false
    }
}

/** MediaController 接続済みまたはフォールバック経路のウィジェット操作判定を一元実行する。 */
internal fun executeWidgetActionWithSession(
    actionLabel: String,
    isTransitioning: Boolean,
    controller: Player?,
    controllerAction: (Player, Boolean) -> Boolean,
    localMediaCountProvider: () -> Int,
    ensurePlaybackServiceStarted: () -> Boolean,
    fallbackAction: () -> Boolean,
): WidgetCommandResult {
    if (controller != null) {
        val itemCount = controller.mediaItemCount
        if (!isTransitioning && itemCount <= 0) {
            safeLogI(POLICY_TAG, "メディア不在のため $actionLabel を実行せず未再生表示・アプリ起動へ案内します")
            return resolveWidgetCommandOutcome(mediaItemCount = 0, serviceStarted = true, executed = false)
        }
        val didExecute = controllerAction(controller, isTransitioning)
        safeLogI(POLICY_TAG, "MediaController 経由で $actionLabel を要求しました (executed=$didExecute, transitioning=$isTransitioning)")
        return resolveWidgetCommandOutcome(
            mediaItemCount = itemCount,
            serviceStarted = true,
            executed = didExecute,
            isTransitioning = isTransitioning,
        )
    }

    val localItemCount = localMediaCountProvider()
    if (!isTransitioning && localItemCount <= 0) {
        safeLogI(POLICY_TAG, "メディア不在のため $actionLabel を中止しました")
        return resolveWidgetCommandOutcome(mediaItemCount = 0, serviceStarted = true, executed = false)
    }
    if (!ensurePlaybackServiceStarted()) {
        safeLogW(POLICY_TAG, "再生サービスを起動できないためバックグラウンド $actionLabel を中断しました")
        return resolveWidgetCommandOutcome(
            mediaItemCount = localItemCount,
            serviceStarted = false,
            executed = false,
            isTransitioning = isTransitioning,
        )
    }
    val didExecute = fallbackAction()
    safeLogI(POLICY_TAG, "フォールバック経路で $actionLabel を要求しました (executed=$didExecute, transitioning=$isTransitioning)")
    return resolveWidgetCommandOutcome(
        mediaItemCount = localItemCount,
        serviceStarted = true,
        executed = didExecute,
        isTransitioning = isTransitioning,
    )
}
