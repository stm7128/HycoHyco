package com.github.stm7128.hycohyco.ui.player

import android.app.PictureInPictureParams
import android.content.BroadcastReceiver
import android.content.IntentFilter
import android.graphics.Rect
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.github.stm7128.hycohyco.player.NicoPlaybackManager
import com.github.stm7128.hycohyco.player.model.PlaybackSnapshot
import com.github.stm7128.hycohyco.player.model.isActiveOrBuffering
import com.github.stm7128.hycohyco.player.model.isPlaying
import com.github.stm7128.hycohyco.ui.shorts.ShortsViewModel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * プレイヤー映像サーフェスが Window 座標系の矩形を `MainActivity` へ報告するための CompositionLocal。
 * 下位 Composable が `Activity` へ直接キャストするのを防ぐ。
 */
val LocalPipSourceRectReporter = staticCompositionLocalOf<(PipSurfaceSource, PipRect?) -> Unit> {
    { _, _ -> }
}

/**
 * Android 8.0+ (API 26+) の PiP メディアコントロール (`RemoteAction`) 受信・動的更新、および
 * API 31+ (`Build.VERSION_CODES.S` 以上) 向けの `autoEnterEnabled`・アスペクト比・`sourceRectHint` を一元管理するコーディネーター。
 */
class PipAutoEnterCoordinator(
    private val activity: ComponentActivity,
    private val playerViewModel: PlayerViewModel,
    private val shortsViewModel: ShortsViewModel,
    private val playbackManager: NicoPlaybackManager,
) {
    private var mainRect: PipRect? = null
    private var miniRect: PipRect? = null
    private var lastAppliedSpec: PipAutoEnterSpec? = null
    private var lastAppliedInPipPlaying: Boolean? = null
    private var isAttached = false
    private var pipControlReceiver: BroadcastReceiver? = null

    /**
     * プレイヤー／ショート／再生状態の Flow と PiP 操作レシーバーを接続し、OS 側の PiP パラメータ・アクションを自動同期する。
     */
    fun attach() {
        if (isAttached) return
        isAttached = true
        registerControlReceiver()
        activity.lifecycleScope.launch {
            activity.repeatOnLifecycle(Lifecycle.State.STARTED) {
                val playerRelevantFlow = playerViewModel.uiState
                    .map {
                        Triple(
                            it.displayMode,
                            it.isAutoEnterPip,
                            it.videoDetail?.isPortraitVideo == true,
                        )
                    }
                    .distinctUntilChanged()
                val shortsActiveFlow = shortsViewModel.uiState
                    .map { it.isActiveOverlay }
                    .distinctUntilChanged()
                val playingFlow = playbackManager.playbackState
                    .map { it.isPlaying to it.isActiveOrBuffering }
                    .distinctUntilChanged()

                combine(playerRelevantFlow, shortsActiveFlow, playingFlow) { _, _, _ ->
                    Unit
                }.collect {
                    syncCurrentState()
                }
            }
        }
    }

    /**
     * Compose 側から報告された映像矩形を更新し、必要時のみ OS 側へ同期する。
     */
    fun reportSourceRect(source: PipSurfaceSource, rect: PipRect?) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        when (source) {
            PipSurfaceSource.MAIN -> mainRect = rect
            PipSurfaceSource.MINI -> miniRect = rect
        }
        syncCurrentState()
    }

    /**
     * PiP 復帰直後など、前回送信キャッシュを破棄して強制再同期する。
     */
    fun invalidateAndSync() {
        lastAppliedSpec = null
        lastAppliedInPipPlaying = null
        syncCurrentState()
    }

    private fun registerControlReceiver() {
        val receiver = PipRemoteActions.createControlReceiver(
            onRewind = { playbackManager.seekBy(-PipRemoteActions.PIP_SEEK_STEP_MS) },
            onPlay = {
                if (playerViewModel.uiState.value.nextVideoCountdownSeconds != null) {
                    playerViewModel.cancelNextVideoCountdown()
                }
                playbackManager.play()
                syncCurrentState()
            },
            onPause = {
                playbackManager.pause()
                syncCurrentState()
            },
            onForward = { playbackManager.seekBy(PipRemoteActions.PIP_SEEK_STEP_MS) },
        )
        ContextCompat.registerReceiver(
            activity,
            receiver,
            IntentFilter(PipRemoteActions.ACTION_PIP_MEDIA_CONTROL),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        pipControlReceiver = receiver
        activity.lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) {
                pipControlReceiver?.let { registered ->
                    try {
                        activity.unregisterReceiver(registered)
                    } catch (_: IllegalArgumentException) {
                    }
                }
                pipControlReceiver = null
            }
        })
    }

    private fun syncCurrentState() {
        if (activity.isFinishing || activity.isDestroyed) return

        val pState = playerViewModel.uiState.value
        val player = playbackManager.exoPlayer
        val currentIsPlaying = player.isPlaying
        val currentIsControlActive = PlaybackSnapshot.isPlaybackActiveOrBuffering(
            isPlaying = currentIsPlaying,
            playWhenReady = player.playWhenReady,
            hasMedia = player.mediaItemCount > 0,
            playbackState = player.playbackState,
        )
        if (activity.isInPictureInPictureMode) {
            if (lastAppliedInPipPlaying != currentIsControlActive) {
                val (aspectW, aspectH) = PipHelper.resolvePipAspectRatio(
                    isPortraitVideo = pState.videoDetail?.isPortraitVideo == true,
                )
                applyInPipActions(currentIsControlActive, aspectW, aspectH)
            }
            return
        }

        lastAppliedInPipPlaying = null
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return

        val spec = PipAutoEnterPolicy.resolveSpec(
            isShortsActive = shortsViewModel.uiState.value.isActiveOverlay,
            isPlaying = currentIsPlaying,
            isAutoEnterPip = pState.isAutoEnterPip,
            displayMode = pState.displayMode,
            isPortraitVideo = pState.videoDetail?.isPortraitVideo == true,
            mainRect = mainRect,
            miniRect = miniRect,
            isControlActive = currentIsControlActive,
        )
        if (spec.isEquivalentTo(lastAppliedSpec)) return
        applySpecApi31(spec)
    }

    private fun applyInPipActions(isPlaying: Boolean, aspectW: Int, aspectH: Int) {
        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(PipHelper.buildValidRational(aspectW, aspectH))
            .setActions(PipRemoteActions.buildActionsForActivity(activity, isPlaying))
        try {
            activity.setPictureInPictureParams(builder.build())
            lastAppliedInPipPlaying = isPlaying
        } catch (_: Throwable) {
            // PiP 終了遷移中などの例外ではアプリを落とさない
        }
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun applySpecApi31(spec: PipAutoEnterSpec) {
        val builder = PictureInPictureParams.Builder()
            .setAutoEnterEnabled(spec.autoEnterEnabled)
            .setSeamlessResizeEnabled(true)
            .setAspectRatio(
                PipHelper.buildValidRational(
                    aspectRatioWidth = spec.aspectRatioWidth,
                    aspectRatioHeight = spec.aspectRatioHeight,
                )
            )
            .setActions(PipRemoteActions.buildActionsForActivity(activity, spec.isControlActive))
        val rect = spec.sourceRect
        if (rect != null) {
            builder.setSourceRectHint(Rect(rect.left, rect.top, rect.right, rect.bottom))
        }
        try {
            activity.setPictureInPictureParams(builder.build())
            lastAppliedSpec = spec
        } catch (_: Throwable) {
            // 端末状態や画面遷移中の例外ではアプリを落とさない
        }
    }
}

/**
 * 映像サーフェスの Window 座標矩形を [LocalPipSourceRectReporter] へ安全に報告する共通 Modifier。
 * [pauseUpdates] が `true` の間（ミニプレイヤーのドラッグ中等）は IPC 更新を抑止し、解除時に最新座標を反映する。
 */
@Composable
fun Modifier.reportPipSourceRect(
    source: PipSurfaceSource,
    isActive: Boolean,
    pauseUpdates: Boolean = false,
): Modifier {
    val reportPipRect = LocalPipSourceRectReporter.current
    var latestRect by remember { mutableStateOf<PipRect?>(null) }

    DisposableEffect(source) {
        onDispose { reportPipRect(source, null) }
    }

    LaunchedEffect(isActive, pauseUpdates, latestRect) {
        if (!isActive) {
            reportPipRect(source, null)
        } else if (!pauseUpdates) {
            reportPipRect(source, latestRect)
        }
    }

    return this.onGloballyPositioned { coords ->
        if (coords.isAttached) {
            val bounds = coords.boundsInWindow()
            latestRect = PipRect(
                left = bounds.left.toInt(),
                top = bounds.top.toInt(),
                right = bounds.right.toInt(),
                bottom = bounds.bottom.toInt(),
            )
        }
    }
}
