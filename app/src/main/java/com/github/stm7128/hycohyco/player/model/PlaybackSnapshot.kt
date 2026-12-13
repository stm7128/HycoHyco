package com.github.stm7128.hycohyco.player.model

import androidx.media3.common.Player

/**
 * ホーム画面ウィジェット等の外部 UI 向けに再生状態を集約する不変スナップショット。
 *
 * 200ms 周期の再生位置ポーリング値は保持せず、状態遷移およびメタデータ更新時のみ生成する。
 */
data class PlaybackSnapshot(
    val isPlaying: Boolean = false,
    val playWhenReady: Boolean = false,
    val hasMedia: Boolean = false,
    val playbackState: Int = Player.STATE_IDLE,
    val title: String = "",
    val artist: String = "",
    val videoId: String = "",
) {
    /** 実再生中、またはメディア保持状態で再生待機中のバッファリングである場合に true を返す。 */
    val isActiveOrBuffering: Boolean
        get() = isPlaybackActiveOrBuffering(isPlaying, playWhenReady, hasMedia, playbackState)

    companion object {
        val Empty = PlaybackSnapshot()

        /** 操作ボタン表示およびトグル判定で共通利用する「再生中または再生待機中バッファリング」判定。 */
        fun isPlaybackActiveOrBuffering(
            isPlaying: Boolean,
            playWhenReady: Boolean,
            hasMedia: Boolean,
            playbackState: Int,
        ): Boolean = isPlaying || (hasMedia && playWhenReady && playbackState == Player.STATE_BUFFERING)

        /** 取得済みのプリミティブ値から不変スナップショットを生成する。 */
        fun create(
            isPlaying: Boolean,
            playWhenReady: Boolean,
            mediaItemCount: Int,
            playbackState: Int,
            title: String?,
            artist: String?,
            mediaId: String?,
        ): PlaybackSnapshot {
            if (mediaItemCount <= 0) {
                return PlaybackSnapshot(
                    isPlaying = false,
                    playWhenReady = false,
                    hasMedia = false,
                    playbackState = playbackState,
                    title = "",
                    artist = "",
                    videoId = "",
                )
            }
            return PlaybackSnapshot(
                isPlaying = isPlaying,
                playWhenReady = playWhenReady,
                hasMedia = true,
                playbackState = playbackState,
                title = title?.trim().orEmpty(),
                artist = artist?.trim().orEmpty(),
                videoId = mediaId?.trim().orEmpty(),
            )
        }

        /** Media3 [Player] の状態と統合メタデータからスナップショットを抽出する（Main スレッドで呼び出すこと）。 */
        fun fromPlayer(player: Player): PlaybackSnapshot {
            val currentItem = player.currentMediaItem
            val playerMetadata = player.mediaMetadata
            val itemMetadata = currentItem?.mediaMetadata
            val resolvedTitle = playerMetadata.title?.toString()?.takeIf { it.isNotBlank() }
                ?: playerMetadata.displayTitle?.toString()?.takeIf { it.isNotBlank() }
                ?: itemMetadata?.title?.toString()?.takeIf { it.isNotBlank() }
                ?: itemMetadata?.displayTitle?.toString()
            val resolvedArtist = playerMetadata.artist?.toString()?.takeIf { it.isNotBlank() }
                ?: itemMetadata?.artist?.toString()
            return create(
                isPlaying = player.isPlaying,
                playWhenReady = player.playWhenReady,
                mediaItemCount = player.mediaItemCount,
                playbackState = player.playbackState,
                title = resolvedTitle,
                artist = resolvedArtist,
                mediaId = currentItem?.mediaId,
            )
        }
    }
}
