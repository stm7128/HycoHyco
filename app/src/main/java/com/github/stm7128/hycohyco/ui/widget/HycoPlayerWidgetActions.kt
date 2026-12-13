package com.github.stm7128.hycohyco.ui.widget

import android.content.Context
import android.util.Log
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import com.github.stm7128.hycohyco.player.PlaybackCommandDispatcher
import com.github.stm7128.hycohyco.player.PlaybackSnapshotStore
import com.github.stm7128.hycohyco.player.model.PlaybackSnapshot
import org.koin.core.context.GlobalContext

/**
 * Glance ウィジェット上の再生制御ボタン操作を受け付ける公開 ActionCallback。
 *
 * R8 / Glance のリフレクション生成要件に従い、引数なしコンストラクタを持つ公開通常クラスとして定義する。
 */
class HycoWidgetPlaybackAction : ActionCallback {

    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        val command = parameters[KEY_COMMAND].orEmpty()
        Log.i(TAG, "ウィジェット操作を受信しました (glanceId=$glanceId, command=$command)")

        if (command !in SUPPORTED_COMMANDS) {
            Log.w(TAG, "未定義のウィジェット操作コマンドを無視しました: $command")
            return
        }

        val koin = GlobalContext.getOrNull()
        val snapshotStore = koin?.getOrNull<PlaybackSnapshotStore>()
        if (snapshotStore == null || !snapshotStore.isPlayerAttached) {
            Log.i(TAG, "稼働中プレイヤーが存在しないためウィジェット表示を未再生へ補正します")
            HycoWidgetUpdater.applySnapshotDirect(context, PlaybackSnapshot.Empty)
            return
        }

        val dispatcher = koin.getOrNull<PlaybackCommandDispatcher>()
        if (dispatcher == null) {
            Log.w(TAG, "PlaybackCommandDispatcher を取得できないため未再生表示へ補正します")
            HycoWidgetUpdater.applySnapshotDirect(context, PlaybackSnapshot.Empty)
            return
        }

        val result = when (command) {
            CMD_TOGGLE_PLAY_PAUSE -> dispatcher.togglePlayPauseFromWidget()
            CMD_SEEK_BACKWARD -> dispatcher.seekByFromWidget(-SEEK_INTERVAL_MS)
            CMD_SEEK_FORWARD -> dispatcher.seekByFromWidget(SEEK_INTERVAL_MS)
            else -> return
        }
        Log.i(
            TAG,
            "ウィジェット再生操作要求完了 (command=$command, executed=${result.executed}, shouldReset=${result.shouldResetWidget}, shouldOpenApp=${result.shouldOpenApp})",
        )
        // 操作直後の未確定状態でストアを上書きしない。確定同期は Player.Listener.onEvents に委ね、
        // 再生不能時は BAL 制限に抵触する BroadcastReceiver からの startActivity を行わず、
        // 未再生表示へ補正して既存の actionStartActivity<MainActivity>() 導線（タップしてアプリを開く）へ誘導する。
        if (result.shouldResetWidget || result.shouldOpenApp) {
            HycoWidgetUpdater.applySnapshotDirect(context, PlaybackSnapshot.Empty)
        }
    }

    companion object {
        private const val TAG = "HycoWidgetAction"
        private const val SEEK_INTERVAL_MS = 10_000L
        val KEY_COMMAND = ActionParameters.Key<String>("widget_playback_command")
        const val CMD_TOGGLE_PLAY_PAUSE = "toggle_play_pause"
        const val CMD_SEEK_BACKWARD = "seek_backward"
        const val CMD_SEEK_FORWARD = "seek_forward"
        private val SUPPORTED_COMMANDS = setOf(
            CMD_TOGGLE_PLAY_PAUSE,
            CMD_SEEK_BACKWARD,
            CMD_SEEK_FORWARD,
        )
    }
}
