package com.github.stm7128.hycohyco.player.service

import androidx.annotation.OptIn
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.github.stm7128.hycohyco.player.PlaybackQueueBridge
import com.github.stm7128.hycohyco.player.QueueSkipAvailability

/**
 * 共有 [Player]（`ExoPlayer`）の非所有セッションラッパー。
 *
 * - Media3 `1.11.1` の `ForwardingPlayer.release()` は基底 `Player.release()` を無条件に呼ぶため、
 *   [release] は [dispose] のみを呼び、共有 `ExoPlayer` を破棄しない。
 * - `ForwardingPlayer.isCommandAvailable(int)` は [getAvailableCommands] を経由しないため、
 *   両メソッドをオーバーライドして公開コマンドと実行可否を一致させる。
 */
@OptIn(UnstableApi::class)
class QueueAwareSessionPlayer(
    player: Player,
    private val queueBridge: PlaybackQueueBridge,
    private val controlDelegate: PlaybackSessionControlDelegate = object : PlaybackSessionControlDelegate {},
) : ForwardingPlayer(player) {

    private val registry = SessionListenerRegistry<Player.Listener, Player.Listener>(
        onDetachProxy = { proxy -> wrappedPlayer.removeListener(proxy) },
    )

    override fun getAvailableCommands(): Player.Commands =
        mergeQueueCommands(
            base = wrappedPlayer.availableCommands,
            availability = queueBridge.availability.value,
            isTransitioning = controlDelegate.isTransitioning,
        )

    override fun isCommandAvailable(command: Int): Boolean =
        availableCommands.contains(command)

    override fun seekToPrevious() {
        val snapshot = queueBridge.availability.value
        if (snapshot.isQueueActive) {
            if (snapshot.canSkipPrevious) queueBridge.requestSkipPrevious()
            return
        }
        super.seekToPrevious()
    }

    override fun seekToPreviousMediaItem() {
        val snapshot = queueBridge.availability.value
        if (snapshot.isQueueActive) {
            if (snapshot.canSkipPrevious) queueBridge.requestSkipPrevious()
            return
        }
        super.seekToPreviousMediaItem()
    }

    override fun seekToNext() {
        val snapshot = queueBridge.availability.value
        if (snapshot.isQueueActive) {
            if (snapshot.canSkipNext) queueBridge.requestSkipNext()
            return
        }
        super.seekToNext()
    }

    override fun seekToNextMediaItem() {
        val snapshot = queueBridge.availability.value
        if (snapshot.isQueueActive) {
            if (snapshot.canSkipNext) queueBridge.requestSkipNext()
            return
        }
        super.seekToNextMediaItem()
    }

    override fun play() {
        if (controlDelegate.handleSessionPlay()) return
        super.play()
    }

    override fun pause() {
        if (controlDelegate.handleSessionPause()) return
        super.pause()
    }

    override fun setPlayWhenReady(playWhenReady: Boolean) {
        if (controlDelegate.handleSessionSetPlayWhenReady(playWhenReady)) return
        super.setPlayWhenReady(playWhenReady)
    }

    override fun prepare() {
        if (controlDelegate.handleSessionPrepare()) return
        super.prepare()
    }

    override fun seekTo(positionMs: Long) {
        if (controlDelegate.handleSessionSeek()) return
        super.seekTo(positionMs)
    }

    override fun seekTo(mediaItemIndex: Int, positionMs: Long) {
        if (controlDelegate.handleSessionSeek()) return
        super.seekTo(mediaItemIndex, positionMs)
    }

    override fun seekBack() {
        if (controlDelegate.handleSessionSeek()) return
        super.seekBack()
    }

    override fun seekForward() {
        if (controlDelegate.handleSessionSeek()) return
        super.seekForward()
    }

    override fun seekToDefaultPosition() {
        if (controlDelegate.handleSessionSeek()) return
        super.seekToDefaultPosition()
    }

    override fun seekToDefaultPosition(mediaItemIndex: Int) {
        if (controlDelegate.handleSessionSeek()) return
        super.seekToDefaultPosition(mediaItemIndex)
    }

    override fun stop() {
        if (controlDelegate.handleSessionStop()) return
        super.stop()
    }

    override fun getPlaybackState(): Int =
        controlDelegate.resolveSessionPlaybackState(super.getPlaybackState())

    override fun getPlayWhenReady(): Boolean =
        controlDelegate.resolveSessionPlayWhenReady(super.getPlayWhenReady())

    override fun isPlaying(): Boolean =
        controlDelegate.resolveSessionIsPlaying(super.isPlaying())

    override fun getMediaMetadata(): MediaMetadata =
        controlDelegate.resolveSessionMediaMetadata(super.getMediaMetadata())

    override fun addListener(listener: Player.Listener) {
        if (registry.contains(listener)) return
        val proxy = createProxyListener(listener)
        if (registry.register(listener, proxy)) {
            wrappedPlayer.addListener(proxy)
        }
    }

    override fun removeListener(listener: Player.Listener) {
        val proxy = registry.unregister(listener) ?: return
        wrappedPlayer.removeListener(proxy)
    }

    /** 登録済みリスナーごとに差分がある場合のみ最新コマンドとイベントを通知する。 */
    fun refreshSessionState() {
        val merged = availableCommands
        val mergedCodes = merged.toCodeSet()
        val flags = androidx.media3.common.FlagSet.Builder()
            .add(Player.EVENT_AVAILABLE_COMMANDS_CHANGED)
            .build()
        val events = Player.Events(flags)
        registry.notifyAllIfChanged(mergedCodes) { delegate ->
            delegate.onAvailableCommandsChanged(merged)
            if (registry.contains(delegate)) {
                delegate.onEvents(this, events)
            }
        }
    }

    /**
     * 基底 [wrappedPlayer] に登録したプロキシリスナーを全解除する。
     * 非所有ラッパーのため共有 `ExoPlayer.release()` は呼ばない。
     */
    fun dispose() {
        registry.disposeAll()
    }

    /**
     * 防御的オーバーライド: 共有 `ExoPlayer` の誤破棄を防ぐため [dispose] のみ実行する。
     */
    override fun release() {
        dispose()
    }

    private fun Player.Commands.toCodeSet(): Set<Int> {
        val codes = LinkedHashSet<Int>(size())
        for (i in 0 until size()) codes.add(get(i))
        return codes
    }

    private fun createProxyListener(delegate: Player.Listener): Player.Listener {
        return object : Player.Listener {
            override fun onAvailableCommandsChanged(availableCommands: Player.Commands) {
                val merged = mergeQueueCommands(
                    base = availableCommands,
                    availability = queueBridge.availability.value,
                    isTransitioning = controlDelegate.isTransitioning,
                )
                registry.notifyIfChanged(delegate, merged.toCodeSet()) {
                    it.onAvailableCommandsChanged(merged)
                }
            }

            override fun onEvents(player: Player, events: Player.Events) {
                if (registry.contains(delegate)) {
                    delegate.onEvents(this@QueueAwareSessionPlayer, events)
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                delegate.onPlaybackStateChanged(controlDelegate.resolveSessionPlaybackState(playbackState))
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                delegate.onPlayWhenReadyChanged(controlDelegate.resolveSessionPlayWhenReady(playWhenReady), reason)
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                delegate.onIsPlayingChanged(controlDelegate.resolveSessionIsPlaying(isPlaying))
            }

            override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
                delegate.onMediaMetadataChanged(controlDelegate.resolveSessionMediaMetadata(mediaMetadata))
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                delegate.onPlayerError(error)
            }

            override fun onPlayerErrorChanged(error: androidx.media3.common.PlaybackException?) {
                delegate.onPlayerErrorChanged(error)
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int,
            ) {
                delegate.onPositionDiscontinuity(oldPosition, newPosition, reason)
            }

            override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
                delegate.onMediaItemTransition(mediaItem, reason)
            }

            override fun onRepeatModeChanged(repeatMode: Int) {
                delegate.onRepeatModeChanged(repeatMode)
            }

            override fun onPlaybackParametersChanged(playbackParameters: androidx.media3.common.PlaybackParameters) {
                delegate.onPlaybackParametersChanged(playbackParameters)
            }
        }
    }
}
