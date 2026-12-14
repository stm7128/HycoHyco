package com.github.stm7128.hycohyco.player.service

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.github.stm7128.hycohyco.player.PlaybackQueueBridge

/**
 * 共有 [Player]（`ExoPlayer`）の非所有セッションラッパー。
 *
 * - Media3 `1.11.1` の `ForwardingPlayer.release()` は基底 `Player.release()` を無条件に呼ぶため、
 *   [release] は [dispose] のみを呼び、共有 `ExoPlayer` を破棄しない。
 * - `ForwardingPlayer.isCommandAvailable(int)` は [getAvailableCommands] を経由しないため、
 *   両メソッドをオーバーライドして公開コマンドと実行可否を一致させる。
 * - [ForwardingPlayerListener] により `onTimelineChanged` 等すべての標準コールバックを欠落なく転送しつつ、
 *   [SessionStateRegistry] で仮想再生状態の差分・イベントフラグ整合を管理する。
 */
@OptIn(UnstableApi::class)
class QueueAwareSessionPlayer internal constructor(
    player: Player,
    private val queueBridge: PlaybackQueueBridge,
    private val controlDelegate: PlaybackSessionControlDelegate = object : PlaybackSessionControlDelegate {},
    private val notificationBridge: SessionNotificationBridge = Media3SessionNotificationBridge,
) : ForwardingPlayer(player) {

    constructor(
        player: Player,
        queueBridge: PlaybackQueueBridge,
        controlDelegate: PlaybackSessionControlDelegate = object : PlaybackSessionControlDelegate {},
    ) : this(
        player = player,
        queueBridge = queueBridge,
        controlDelegate = controlDelegate,
        notificationBridge = Media3SessionNotificationBridge,
    )

    private val registry = SessionStateRegistry<Player.Listener, Player.Listener>(
        onDetachProxy = { proxy -> wrappedPlayer.removeListener(proxy) },
    )

    internal fun computeMergedCommandCodes(
        baseCodes: Set<Int> = notificationBridge.readCommandCodes(wrappedPlayer),
    ): Set<Int> = mergeQueueCommandCodes(
        baseCommands = baseCodes,
        availability = queueBridge.availability.value,
        isTransitioning = controlDelegate.isTransitioning,
    )

    override fun getAvailableCommands(): Player.Commands =
        notificationBridge.buildCommands(computeMergedCommandCodes())

    override fun isCommandAvailable(command: Int): Boolean =
        computeMergedCommandCodes().contains(command)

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

    override fun getCurrentPosition(): Long =
        if (controlDelegate.isTransitioning) 0L else super.getCurrentPosition()

    override fun getContentPosition(): Long =
        if (controlDelegate.isTransitioning) 0L else super.getContentPosition()

    override fun getBufferedPosition(): Long =
        if (controlDelegate.isTransitioning) 0L else super.getBufferedPosition()

    override fun getDuration(): Long =
        if (controlDelegate.isTransitioning) C.TIME_UNSET else super.getDuration()

    override fun getContentDuration(): Long =
        if (controlDelegate.isTransitioning) C.TIME_UNSET else super.getContentDuration()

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

    /** 登録済みリスナーごとに差分のある仮想状態・コマンドと対応イベントを通知する。 */
    fun refreshSessionState() {
        val resolvedMetadata = mediaMetadata
        val resolvedVideoId = controlDelegate.resolveSessionVideoId(super.getCurrentMediaItem()?.mediaId)
        val currentState = SessionVirtualState(
            commandCodes = computeMergedCommandCodes(),
            playbackState = playbackState,
            playWhenReady = playWhenReady,
            isPlaying = isPlaying,
            metadataKey = resolvedMetadata.toSessionMetadataKey(resolvedVideoId),
        )
        registry.notifyAllVirtualDiffs(currentState) { delegate, diff ->
            dispatchVirtualStateDiff(
                registry = registry,
                sessionPlayer = this,
                delegate = delegate,
                currentState = currentState,
                resolvedMetadata = resolvedMetadata,
                diff = diff,
                notificationBridge = notificationBridge,
            )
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

    private fun createProxyListener(delegate: Player.Listener): Player.Listener {
        val suppressedVirtualizedEvents = LinkedHashSet<Int>()
        return object : ForwardingPlayerListener(delegate) {
            override fun onAvailableCommandsChanged(availableCommands: Player.Commands) {
                val mergedCodes = computeMergedCommandCodes(
                    baseCodes = notificationBridge.extractCommandCodes(availableCommands),
                )
                val emitted = registry.notifyCommandsIfChanged(delegate, mergedCodes) { codes ->
                    notificationBridge.dispatchCommandsChanged(delegate, codes)
                }
                if (!emitted) suppressedVirtualizedEvents.add(Player.EVENT_AVAILABLE_COMMANDS_CHANGED)
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                val resolved = controlDelegate.resolveSessionPlaybackState(playbackState)
                val emitted = registry.notifyPlaybackStateIfChanged(delegate, resolved) {
                    delegate.onPlaybackStateChanged(it)
                }
                if (!emitted) suppressedVirtualizedEvents.add(Player.EVENT_PLAYBACK_STATE_CHANGED)
            }

            @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
            override fun onPlayerStateChanged(playWhenReady: Boolean, playbackState: Int) {
                delegate.onPlayerStateChanged(
                    controlDelegate.resolveSessionPlayWhenReady(playWhenReady),
                    controlDelegate.resolveSessionPlaybackState(playbackState),
                )
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                val resolved = controlDelegate.resolveSessionPlayWhenReady(playWhenReady)
                val emitted = registry.notifyPlayWhenReadyIfChanged(delegate, resolved) {
                    delegate.onPlayWhenReadyChanged(it, reason)
                }
                if (!emitted) suppressedVirtualizedEvents.add(Player.EVENT_PLAY_WHEN_READY_CHANGED)
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                val resolved = controlDelegate.resolveSessionIsPlaying(isPlaying)
                val emitted = registry.notifyIsPlayingIfChanged(delegate, resolved) {
                    delegate.onIsPlayingChanged(it)
                }
                if (!emitted) suppressedVirtualizedEvents.add(Player.EVENT_IS_PLAYING_CHANGED)
            }

            override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
                val resolved = controlDelegate.resolveSessionMediaMetadata(mediaMetadata)
                val resolvedVideoId = controlDelegate.resolveSessionVideoId(super@QueueAwareSessionPlayer.getCurrentMediaItem()?.mediaId)
                val key = resolved.toSessionMetadataKey(resolvedVideoId)
                val emitted = registry.notifyMetadataIfChanged(delegate, key) {
                    delegate.onMediaMetadataChanged(resolved)
                }
                if (!emitted) suppressedVirtualizedEvents.add(Player.EVENT_MEDIA_METADATA_CHANGED)
            }

            override fun onEvents(player: Player, events: Player.Events) {
                val suppressed = if (suppressedVirtualizedEvents.isEmpty()) emptySet() else suppressedVirtualizedEvents.toSet()
                suppressedVirtualizedEvents.clear()
                if (!registry.contains(delegate)) return
                val eventCodes = notificationBridge.extractEventCodes(events)
                val remaining = if (suppressed.isEmpty()) eventCodes else eventCodes.filterNot { it in suppressed }
                if (remaining.isNotEmpty()) {
                    notificationBridge.dispatchEvents(delegate, this@QueueAwareSessionPlayer, remaining)
                }
            }
        }
    }
}
