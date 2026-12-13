package com.github.stm7128.hycohyco.player

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.github.stm7128.hycohyco.player.model.PlaybackSnapshot
import com.github.stm7128.hycohyco.player.service.HycoPlaybackService
import com.github.stm7128.hycohyco.util.safeLogI
import com.github.stm7128.hycohyco.util.safeLogW
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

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
): WidgetCommandResult = when {
    mediaItemCount <= 0 -> WidgetCommandResult(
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
        safeLogW(TAG, "再生サービスの起動に失敗しました", e)
        false
    }
}

private const val TAG = "PlaybackCommandDispatcher"
private const val MEDIA_CONTROLLER_TIMEOUT_MS = 2_000L

/**
 * 再生操作とスレッド境界を一元管理するディスパッチャ。
 *
 * Glance コールバック等のバックグラウンドスレッドからの呼び出しを
 * [Dispatchers.Main.immediate] へ集約し、MediaController 経由での
 * [HycoPlaybackService] 連携を優先してバックグラウンド音声制限に適合させる。
 */
class PlaybackCommandDispatcher(
    private val context: Context,
    private val playbackManager: NicoPlaybackManager,
    private val snapshotStore: PlaybackSnapshotStore,
    private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
) {
    private val appContext = context.applicationContext

    /** 再生サービスを起動し、成否を返す。 */
    fun ensurePlaybackServiceStarted(): Boolean = startHycoPlaybackServiceSafely(appContext)

    /** Main スレッド上で現在のプレイヤー実状態を読み取り、[PlaybackSnapshotStore] を更新する。 */
    suspend fun syncSnapshotFromPlayer(): PlaybackSnapshot = withContext(mainDispatcher) {
        val snapshot = playbackManager.syncSnapshot()
            ?: snapshotStore.updateFromPlayer(playbackManager.exoPlayer)
        safeLogI(TAG, "プレイヤー実状態を同期しました (hasMedia=${snapshot.hasMedia}, isPlaying=${snapshot.isPlaying})")
        snapshot
    }

    /** ウィジェットからの再生/一時停止操作を Main スレッド＋MediaController 優先で実行する。 */
    suspend fun togglePlayPauseFromWidget(): WidgetCommandResult = withContext(mainDispatcher) {
        executeWidgetPlayerAction(
            actionLabel = "再生/一時停止",
            fallbackAction = { playbackManager.togglePlayPause(); true },
        ) { player ->
            val action = resolvePlaybackToggleAction(
                mediaItemCount = player.mediaItemCount,
                isPlaying = player.isPlaying,
                playWhenReady = player.playWhenReady,
                playbackState = player.playbackState,
                currentPositionMs = player.currentPosition,
                durationMs = player.duration,
            )
            when (action) {
                PlaybackToggleAction.NONE_NO_MEDIA -> false
                PlaybackToggleAction.PAUSE -> {
                    player.pause()
                    true
                }
                PlaybackToggleAction.SEEK_TO_START_AND_PLAY -> {
                    player.seekTo(0L)
                    player.play()
                    true
                }
                PlaybackToggleAction.PREPARE_AND_PLAY -> {
                    player.prepare()
                    player.play()
                    true
                }
                PlaybackToggleAction.PLAY -> {
                    player.play()
                    true
                }
            }
        }
    }

    /** ウィジェットからのスキップ操作を Main スレッド＋MediaController 優先で実行する。 */
    suspend fun seekByFromWidget(deltaMs: Long): WidgetCommandResult = withContext(mainDispatcher) {
        executeWidgetPlayerAction(
            actionLabel = "シーク(${deltaMs}ms)",
            fallbackAction = { playbackManager.seekBy(deltaMs); !playbackManager.isTransitioning },
        ) { player ->
            val targetMs = resolveSeekTargetMs(
                mediaItemCount = player.mediaItemCount,
                currentPositionMs = player.currentPosition,
                durationMs = player.duration,
                deltaMs = deltaMs,
            ) ?: return@executeWidgetPlayerAction false
            player.seekTo(targetMs)
            true
        }
    }

    private suspend fun executeWidgetPlayerAction(
        actionLabel: String,
        fallbackAction: () -> Boolean,
        block: (Player) -> Boolean,
    ): WidgetCommandResult {
        val controllerFuture = connectMediaControllerAsync()
        val controller = try {
            withTimeoutOrNull(MEDIA_CONTROLLER_TIMEOUT_MS) {
                awaitFutureOnMain(controllerFuture)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            safeLogW(TAG, "MediaController 接続に失敗したためフォールバック判定へ移ります", e)
            null
        }

        try {
            if (controller != null) {
                val itemCount = controller.mediaItemCount
                if (itemCount <= 0) {
                    safeLogI(TAG, "メディア不在のため $actionLabel を実行せず未再生表示・アプリ起動へ案内します")
                    return resolveWidgetCommandOutcome(mediaItemCount = 0, serviceStarted = true, executed = false)
                }
                val didExecute = block(controller)
                safeLogI(TAG, "MediaController 経由で $actionLabel を要求しました (executed=$didExecute)")
                return resolveWidgetCommandOutcome(
                    mediaItemCount = itemCount,
                    serviceStarted = true,
                    executed = didExecute,
                )
            }

            // MediaController が取得できなかった場合は、サービス起動できたときのみ直接操作する。
            val localPlayer = playbackManager.exoPlayer
            val localItemCount = localPlayer.mediaItemCount
            if (localItemCount <= 0) {
                safeLogI(TAG, "メディア不在のため $actionLabel を中止しました")
                return resolveWidgetCommandOutcome(mediaItemCount = 0, serviceStarted = true, executed = false)
            }
            if (!ensurePlaybackServiceStarted()) {
                safeLogW(TAG, "再生サービスを起動できないためバックグラウンド $actionLabel を中断しました")
                return resolveWidgetCommandOutcome(
                    mediaItemCount = localItemCount,
                    serviceStarted = false,
                    executed = false,
                )
            }
            val didExecute = fallbackAction()
            safeLogI(TAG, "フォールバック経路で $actionLabel を要求しました (executed=$didExecute)")
            return resolveWidgetCommandOutcome(
                mediaItemCount = localItemCount,
                serviceStarted = true,
                executed = didExecute,
            )
        } finally {
            if (controller != null) {
                controller.release()
            } else {
                MediaController.releaseFuture(controllerFuture)
            }
        }
    }

    private fun connectMediaControllerAsync(): ListenableFuture<MediaController> {
        val token = SessionToken(appContext, ComponentName(appContext, HycoPlaybackService::class.java))
        return MediaController.Builder(appContext, token).buildAsync()
    }

    private suspend fun <T> awaitFutureOnMain(future: ListenableFuture<T>): T =
        suspendCancellableCoroutine { continuation ->
            future.addListener(
                {
                    if (!continuation.isActive) return@addListener
                    try {
                        continuation.resume(future.get())
                    } catch (e: Exception) {
                        continuation.resumeWithException(e)
                    }
                },
                ContextCompat.getMainExecutor(appContext),
            )
            continuation.invokeOnCancellation {
                future.cancel(false)
            }
        }
}
