package com.github.stm7128.hycohyco.player

import android.content.ComponentName
import android.content.Context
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
        ) { player, isTransitioning ->
            if (isTransitioning) {
                if (playbackManager.shouldPlayWhenReady) player.pause() else player.play()
                true
            } else {
                executeControllerTogglePlayPause(player)
            }
        }
    }

    /** ウィジェットからのスキップ操作を Main スレッド＋MediaController 優先で実行する。 */
    suspend fun seekByFromWidget(deltaMs: Long): WidgetCommandResult = withContext(mainDispatcher) {
        executeWidgetPlayerAction(
            actionLabel = "シーク(${deltaMs}ms)",
            fallbackAction = {
                if (!playbackManager.isTransitioning) playbackManager.seekBy(deltaMs)
                true
            },
        ) { player, isTransitioning ->
            if (isTransitioning) return@executeWidgetPlayerAction true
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

    private fun executeControllerTogglePlayPause(player: Player): Boolean {
        val action = resolvePlaybackToggleAction(
            mediaItemCount = player.mediaItemCount,
            isPlaying = player.isPlaying,
            playWhenReady = player.playWhenReady,
            playbackState = player.playbackState,
            currentPositionMs = player.currentPosition,
            durationMs = player.duration,
        )
        return when (action) {
            PlaybackToggleAction.NONE_NO_MEDIA -> false
            PlaybackToggleAction.PAUSE -> { player.pause(); true }
            PlaybackToggleAction.SEEK_TO_START_AND_PLAY -> { player.seekTo(0L); player.play(); true }
            PlaybackToggleAction.PREPARE_AND_PLAY -> { player.prepare(); player.play(); true }
            PlaybackToggleAction.PLAY -> { player.play(); true }
        }
    }

    private suspend fun executeWidgetPlayerAction(
        actionLabel: String,
        fallbackAction: () -> Boolean,
        controllerAction: (Player, Boolean) -> Boolean,
    ): WidgetCommandResult {
        val controllerFuture = connectMediaControllerAsync()
        var controller: MediaController? = null
        return try {
            controller = try {
                withTimeoutOrNull(MEDIA_CONTROLLER_TIMEOUT_MS) {
                    awaitFutureOnMain(controllerFuture)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                safeLogW(TAG, "MediaController 接続に失敗したためフォールバック判定へ移ります", e)
                null
            }

            executeWidgetActionWithSession(
                actionLabel = actionLabel,
                isTransitioning = playbackManager.isTransitioning,
                controller = controller,
                controllerAction = controllerAction,
                localMediaCountProvider = { playbackManager.exoPlayer.mediaItemCount },
                ensurePlaybackServiceStarted = ::ensurePlaybackServiceStarted,
                fallbackAction = fallbackAction,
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
