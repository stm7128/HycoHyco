package com.github.stm7128.hycohyco.ui.player

import android.app.Activity
import android.app.PendingIntent
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import com.github.stm7128.hycohyco.R

/** PiP ウィンドウ上に配置する操作種別（純粋判定用）。 */
internal enum class PipControlButton(
    val controlType: Int,
    val requestCode: Int,
    val title: String,
    val contentDescription: String,
    val iconRes: Int,
) {
    REWIND_10S(
        controlType = PipRemoteActions.CONTROL_REWIND,
        requestCode = PipRemoteActions.REQUEST_REWIND,
        title = "10秒戻る",
        contentDescription = "10秒戻す",
        iconRes = R.drawable.ic_pip_rewind,
    ),
    PLAY(
        controlType = PipRemoteActions.CONTROL_PLAY,
        requestCode = PipRemoteActions.REQUEST_PLAY,
        title = "再生",
        contentDescription = "再生を再開",
        iconRes = R.drawable.ic_pip_play,
    ),
    PAUSE(
        controlType = PipRemoteActions.CONTROL_PAUSE,
        requestCode = PipRemoteActions.REQUEST_PAUSE,
        title = "一時停止",
        contentDescription = "再生を一時停止",
        iconRes = R.drawable.ic_pip_pause,
    ),
    FORWARD_10S(
        controlType = PipRemoteActions.CONTROL_FORWARD,
        requestCode = PipRemoteActions.REQUEST_FORWARD,
        title = "10秒進む",
        contentDescription = "10秒進める",
        iconRes = R.drawable.ic_pip_forward,
    ),
}

/**
 * Picture-in-Picture (PiP) 小窓のメディアコントロール用 [RemoteAction] 生成・受信ヘルパー。
 *
 * `MediaSession` の OS 自動推論のみに頼ると HyperOS 4 等でアイコンが描画されない端末があるため、
 * 白単色ベクター `Icon` と状態別 `requestCode`・明示的パッケージ指定 `PendingIntent` を組み合わせた
 * [RemoteAction] 群を `PictureInPictureParams.Builder.setActions` へ明示設定する。
 */
internal object PipRemoteActions {
    const val ACTION_PIP_MEDIA_CONTROL = "com.github.stm7128.hycohyco.ACTION_PIP_MEDIA_CONTROL"
    const val EXTRA_PIP_CONTROL_TYPE = "pip_control_type"
    const val CONTROL_REWIND = 1
    const val CONTROL_PLAY = 2
    const val CONTROL_PAUSE = 3
    const val CONTROL_FORWARD = 4
    const val REQUEST_PLAY = 101
    const val REQUEST_PAUSE = 102
    const val REQUEST_REWIND = 103
    const val REQUEST_FORWARD = 104
    const val PIP_SEEK_STEP_MS = 10_000L
    private const val PREFERRED_MAX_ACTIONS = 3

    /** 再生状態と端末上限数に応じて PiP へ並べるボタン構成を純粋判定する。 */
    internal fun resolveControlButtons(
        isPlaying: Boolean,
        maxActions: Int = PREFERRED_MAX_ACTIONS,
    ): List<PipControlButton> {
        if (maxActions <= 0) return emptyList()
        val playPause = if (isPlaying) PipControlButton.PAUSE else PipControlButton.PLAY
        if (maxActions < PREFERRED_MAX_ACTIONS) {
            return listOf(playPause)
        }
        return listOf(
            PipControlButton.REWIND_10S,
            playPause,
            PipControlButton.FORWARD_10S,
        )
    }

    /** 呼び出し元 [Activity] の最大アクション数に収まる [RemoteAction] リストを構築する。 */
    fun buildActionsForActivity(activity: Activity, isPlaying: Boolean): List<RemoteAction> {
        val maxActions = runCatching { activity.maxNumPictureInPictureActions }
            .getOrDefault(PREFERRED_MAX_ACTIONS)
        return buildActions(activity, isPlaying = isPlaying, maxActions = maxActions)
    }

    /** 指定 [Context] と再生状態から [RemoteAction] リストを構築する。 */
    fun buildActions(
        context: Context,
        isPlaying: Boolean,
        maxActions: Int = PREFERRED_MAX_ACTIONS,
    ): List<RemoteAction> =
        resolveControlButtons(isPlaying = isPlaying, maxActions = maxActions).map { button ->
            val intent = Intent(ACTION_PIP_MEDIA_CONTROL)
                .setPackage(context.packageName)
                .putExtra(EXTRA_PIP_CONTROL_TYPE, button.controlType)
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                button.requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            RemoteAction(
                Icon.createWithResource(context, button.iconRes),
                button.title,
                button.contentDescription,
                pendingIntent,
            )
        }

    /** PiP 小窓上のメディアコントロール押下を受信する非公開 [BroadcastReceiver] を生成する。 */
    fun createControlReceiver(
        onRewind: () -> Unit,
        onPlay: () -> Unit,
        onPause: () -> Unit,
        onForward: () -> Unit,
    ): BroadcastReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != ACTION_PIP_MEDIA_CONTROL) return
            when (intent.getIntExtra(EXTRA_PIP_CONTROL_TYPE, 0)) {
                CONTROL_REWIND -> onRewind()
                CONTROL_PLAY -> onPlay()
                CONTROL_PAUSE -> onPause()
                CONTROL_FORWARD -> onForward()
            }
        }
    }
}
