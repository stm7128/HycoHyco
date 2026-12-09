package com.github.stm7128.hycohyco.ui.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.github.stm7128.hycohyco.player.NicoPlaybackManager
import org.koin.core.context.GlobalContext

/** Glance が発行する操作インテントを受け取り、再生操作を中継する非公開レシーバー。 */
class HycoPlayerWidgetActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        try {
            val playbackManager = GlobalContext.getOrNull()?.get<NicoPlaybackManager>() ?: return
            when (intent.action) {
                HycoPlayerWidgetKeys.ACTION_TOGGLE_PLAY_PAUSE -> togglePlayback(context, playbackManager)
                HycoPlayerWidgetKeys.ACTION_SEEK_BACKWARD -> playbackManager.seekBy(-SEEK_INTERVAL_MS)
                HycoPlayerWidgetKeys.ACTION_SEEK_FORWARD -> playbackManager.seekBy(SEEK_INTERVAL_MS)
            }
        } catch (_: Exception) {
            // 再生マネージャーを利用できない場合は操作を中止する。
        }
    }

    private fun togglePlayback(context: Context, playbackManager: NicoPlaybackManager) {
        playbackManager.togglePlayPause()
        val player = playbackManager.exoPlayer
        val mediaItem = player.currentMediaItem
        HycoWidgetUpdater.updatePlaybackState(
            context = context,
            isPlaying = player.isPlaying,
            hasMedia = player.mediaItemCount > 0,
            title = mediaItem?.mediaMetadata?.title?.toString() ?: "",
            artist = mediaItem?.mediaMetadata?.artist?.toString() ?: "",
            videoId = mediaItem?.mediaId ?: ""
        )
    }

    private companion object {
        const val SEEK_INTERVAL_MS = 10_000L
    }
}
