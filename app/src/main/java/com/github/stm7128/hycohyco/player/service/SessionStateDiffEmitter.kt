package com.github.stm7128.hycohyco.player.service

import androidx.annotation.OptIn
import androidx.media3.common.FlagSet
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.github.stm7128.hycohyco.player.NicoPlaybackTransitionGuard
import java.util.IdentityHashMap

/**
 * メタデータ差分比較用の純粋 Kotlin キー。
 *
 * 保証対象範囲: `title`, `artist`, `displayTitle`, `artworkUri`, `artworkData`（配列内容）,
 * `mediaType`, `videoId`, `extrasVideoId`（その他の任意 `extras` キーは比較対象外）。
 */
internal data class SessionMetadataKey(
    val title: String?,
    val artist: String?,
    val displayTitle: String?,
    val artworkUri: String?,
    val artworkData: ByteArray?,
    val mediaType: Int?,
    val videoId: String?,
    val extrasVideoId: String?,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SessionMetadataKey) return false
        return title == other.title &&
            artist == other.artist &&
            displayTitle == other.displayTitle &&
            artworkUri == other.artworkUri &&
            artworkData.contentEquals(other.artworkData) &&
            mediaType == other.mediaType &&
            videoId == other.videoId &&
            extrasVideoId == other.extrasVideoId
    }

    override fun hashCode(): Int {
        var result = title?.hashCode() ?: 0
        result = 31 * result + (artist?.hashCode() ?: 0)
        result = 31 * result + (displayTitle?.hashCode() ?: 0)
        result = 31 * result + (artworkUri?.hashCode() ?: 0)
        result = 31 * result + (artworkData?.contentHashCode() ?: 0)
        result = 31 * result + (mediaType ?: 0)
        result = 31 * result + (videoId?.hashCode() ?: 0)
        result = 31 * result + (extrasVideoId?.hashCode() ?: 0)
        return result
    }
}

/** 各リスナーへ最後に通知済みの公開仮想状態。 */
internal data class SessionVirtualSnapshot(
    val commandCodes: Set<Int>? = null,
    val playbackState: Int? = null,
    val playWhenReady: Boolean? = null,
    val isPlaying: Boolean? = null,
    val metadataKey: SessionMetadataKey? = null,
)

/** 現在の公開仮想状態（全フィールド確定済み）。 */
internal data class SessionVirtualState(
    val commandCodes: Set<Int>,
    val playbackState: Int,
    val playWhenReady: Boolean,
    val isPlaying: Boolean,
    val metadataKey: SessionMetadataKey,
)

/** 前回通知済みスナップショットとの差分フラグ。 */
internal data class SessionVirtualStateDiff(
    val commandsChanged: Boolean,
    val playbackStateChanged: Boolean,
    val playWhenReadyChanged: Boolean,
    val isPlayingChanged: Boolean,
    val metadataChanged: Boolean,
) {
    val hasAnyChange: Boolean
        get() = commandsChanged || playbackStateChanged || playWhenReadyChanged || isPlayingChanged || metadataChanged

    fun toEventCodes(): List<Int> = buildList(5) {
        if (commandsChanged) add(Player.EVENT_AVAILABLE_COMMANDS_CHANGED)
        if (playbackStateChanged) add(Player.EVENT_PLAYBACK_STATE_CHANGED)
        if (playWhenReadyChanged) add(Player.EVENT_PLAY_WHEN_READY_CHANGED)
        if (isPlayingChanged) add(Player.EVENT_IS_PLAYING_CHANGED)
        if (metadataChanged) add(Player.EVENT_MEDIA_METADATA_CHANGED)
    }
}

/** 仮想状態の現在値から差分を算出し、全フィールド更新済みスナップショットを返す。 */
internal fun computeVirtualStateDiff(
    previous: SessionVirtualSnapshot,
    current: SessionVirtualState,
): Pair<SessionVirtualStateDiff, SessionVirtualSnapshot> {
    val diff = SessionVirtualStateDiff(
        commandsChanged = previous.commandCodes != current.commandCodes,
        playbackStateChanged = previous.playbackState != current.playbackState,
        playWhenReadyChanged = previous.playWhenReady != current.playWhenReady,
        isPlayingChanged = previous.isPlaying != current.isPlaying,
        metadataChanged = previous.metadataKey != current.metadataKey,
    )
    val nextSnapshot = SessionVirtualSnapshot(
        commandCodes = current.commandCodes,
        playbackState = current.playbackState,
        playWhenReady = current.playWhenReady,
        isPlaying = current.isPlaying,
        metadataKey = current.metadataKey,
    )
    return diff to nextSnapshot
}

/**
 * Media3 の `Player.Commands` / `Player.Events` 構築を抽象化し、
 * Android ランタイムと JVM 単体テスト双方で同一パスを実行するためのブリッジ。
 */
internal interface SessionNotificationBridge {
    fun readCommandCodes(player: Player): Set<Int>
    fun buildCommands(codes: Set<Int>): Player.Commands
    fun extractCommandCodes(commands: Player.Commands): Set<Int>
    fun extractEventCodes(events: Player.Events): List<Int>
    fun dispatchCommandsChanged(listener: Player.Listener, codes: Set<Int>)
    fun dispatchEvents(listener: Player.Listener, player: Player, eventCodes: List<Int>)
}

/** Android ランタイム向け標準 Media3 実装。 */
@OptIn(UnstableApi::class)
internal object Media3SessionNotificationBridge : SessionNotificationBridge {
    override fun readCommandCodes(player: Player): Set<Int> =
        extractCommandCodes(player.availableCommands)

    override fun buildCommands(codes: Set<Int>): Player.Commands {
        val builder = Player.Commands.Builder()
        codes.forEach { builder.add(it) }
        return builder.build()
    }

    override fun extractCommandCodes(commands: Player.Commands): Set<Int> {
        val codes = LinkedHashSet<Int>(commands.size())
        for (i in 0 until commands.size()) codes.add(commands.get(i))
        return codes
    }

    override fun extractEventCodes(events: Player.Events): List<Int> {
        val codes = ArrayList<Int>(events.size())
        for (i in 0 until events.size()) codes.add(events.get(i))
        return codes
    }

    override fun dispatchCommandsChanged(listener: Player.Listener, codes: Set<Int>) {
        listener.onAvailableCommandsChanged(buildCommands(codes))
    }

    override fun dispatchEvents(listener: Player.Listener, player: Player, eventCodes: List<Int>) {
        if (eventCodes.isEmpty()) return
        val flags = FlagSet.Builder().apply {
            eventCodes.forEach(::add)
        }.build()
        listener.onEvents(player, Player.Events(flags))
    }
}

internal fun MediaMetadata.toSessionMetadataKey(videoId: String?): SessionMetadataKey =
    SessionMetadataKey(
        title = title?.toString(),
        artist = artist?.toString(),
        displayTitle = displayTitle?.toString(),
        artworkUri = artworkUri?.toString(),
        artworkData = artworkData,
        mediaType = mediaType,
        videoId = videoId,
        extrasVideoId = extras?.getString(NicoPlaybackTransitionGuard.EXTRA_SESSION_VIDEO_ID),
    )

/**
 * リスナー単位で仮想状態の最終通知済みスナップショットを管理し、
 * 重複通知防止・自己解除耐性・複数リスナー差分配信を保証する。
 */
internal class SessionStateRegistry<L : Any, P : Any>(
    private val onDetachProxy: (P) -> Unit,
) {
    private class Entry<L : Any, P : Any>(
        val listener: L,
        val proxy: P,
        var snapshot: SessionVirtualSnapshot = SessionVirtualSnapshot(),
    )

    private val entries = IdentityHashMap<L, Entry<L, P>>()

    fun contains(listener: L): Boolean = entries.containsKey(listener)

    fun register(listener: L, proxy: P): Boolean {
        if (entries.containsKey(listener)) return false
        entries[listener] = Entry(listener = listener, proxy = proxy)
        return true
    }

    fun unregister(listener: L): P? = entries.remove(listener)?.proxy

    fun notifyCommandsIfChanged(listener: L, codes: Set<Int>, emit: (Set<Int>) -> Unit): Boolean {
        val entry = entries[listener] ?: return false
        if (entry.snapshot.commandCodes == codes) return false
        entry.snapshot = entry.snapshot.copy(commandCodes = codes)
        emit(codes)
        return true
    }

    fun notifyPlaybackStateIfChanged(listener: L, state: Int, emit: (Int) -> Unit): Boolean {
        val entry = entries[listener] ?: return false
        if (entry.snapshot.playbackState == state) return false
        entry.snapshot = entry.snapshot.copy(playbackState = state)
        emit(state)
        return true
    }

    fun notifyPlayWhenReadyIfChanged(listener: L, playWhenReady: Boolean, emit: (Boolean) -> Unit): Boolean {
        val entry = entries[listener] ?: return false
        if (entry.snapshot.playWhenReady == playWhenReady) return false
        entry.snapshot = entry.snapshot.copy(playWhenReady = playWhenReady)
        emit(playWhenReady)
        return true
    }

    fun notifyIsPlayingIfChanged(listener: L, isPlaying: Boolean, emit: (Boolean) -> Unit): Boolean {
        val entry = entries[listener] ?: return false
        if (entry.snapshot.isPlaying == isPlaying) return false
        entry.snapshot = entry.snapshot.copy(isPlaying = isPlaying)
        emit(isPlaying)
        return true
    }

    fun notifyMetadataIfChanged(listener: L, key: SessionMetadataKey, emit: () -> Unit): Boolean {
        val entry = entries[listener] ?: return false
        if (entry.snapshot.metadataKey == key) return false
        entry.snapshot = entry.snapshot.copy(metadataKey = key)
        emit()
        return true
    }

    fun notifyAllVirtualDiffs(
        current: SessionVirtualState,
        emit: (listener: L, diff: SessionVirtualStateDiff) -> Unit,
    ) {
        val snapshot = entries.values.toList()
        for (entry in snapshot) {
            if (!entries.containsKey(entry.listener)) continue
            val (diff, nextSnapshot) = computeVirtualStateDiff(entry.snapshot, current)
            if (!diff.hasAnyChange) continue
            entry.snapshot = nextSnapshot
            emit(entry.listener, diff)
        }
    }

    fun disposeAll() {
        val snapshot = entries.values.toList()
        entries.clear()
        for (entry in snapshot) {
            onDetachProxy(entry.proxy)
        }
    }
}

/** 差分に応じて単一リスナーへ個別コールバックと `onEvents` を整合発行する（自己解除耐性付き）。 */
internal fun dispatchVirtualStateDiff(
    registry: SessionStateRegistry<Player.Listener, Player.Listener>,
    sessionPlayer: Player,
    delegate: Player.Listener,
    currentState: SessionVirtualState,
    resolvedMetadata: MediaMetadata,
    diff: SessionVirtualStateDiff,
    notificationBridge: SessionNotificationBridge,
) {
    if (diff.commandsChanged && registry.contains(delegate)) {
        notificationBridge.dispatchCommandsChanged(delegate, currentState.commandCodes)
    }
    if (diff.playbackStateChanged && registry.contains(delegate)) {
        delegate.onPlaybackStateChanged(currentState.playbackState)
    }
    if (diff.playWhenReadyChanged && registry.contains(delegate)) {
        delegate.onPlayWhenReadyChanged(
            currentState.playWhenReady,
            Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST,
        )
    }
    if (diff.isPlayingChanged && registry.contains(delegate)) {
        delegate.onIsPlayingChanged(currentState.isPlaying)
    }
    if (diff.metadataChanged && registry.contains(delegate)) {
        delegate.onMediaMetadataChanged(resolvedMetadata)
    }
    if (registry.contains(delegate)) {
        notificationBridge.dispatchEvents(delegate, sessionPlayer, diff.toEventCodes())
    }
}
