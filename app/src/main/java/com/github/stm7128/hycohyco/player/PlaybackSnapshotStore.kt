package com.github.stm7128.hycohyco.player

import androidx.media3.common.Player
import com.github.stm7128.hycohyco.player.model.PlaybackSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 再生状態スナップショットを単一経路で保持・公開するストア。
 *
 * [Player.Listener.onEvents] 経由で整合したスナップショットを受け取り、
 * [StateFlow] により同一内容の重複配信を抑止しながら購読側へ通知する。
 */
class PlaybackSnapshotStore {

    private val _snapshot = MutableStateFlow(PlaybackSnapshot.Empty)
    val snapshot: StateFlow<PlaybackSnapshot> = _snapshot.asStateFlow()

    @Volatile
    var isPlayerAttached: Boolean = false
        private set

    /** プレイヤー実体が初期化されたことを記録し、現在状態でスナップショットを同期する。 */
    fun markPlayerAttached() {
        isPlayerAttached = true
    }

    /** 指定したスナップショットで現在値を更新する。 */
    fun update(snapshot: PlaybackSnapshot) {
        _snapshot.value = snapshot
    }

    /** [Player] の現在状態とメタデータを抽出して反映する（Main スレッド専用）。 */
    fun updateFromPlayer(player: Player): PlaybackSnapshot {
        val next = PlaybackSnapshot.fromPlayer(player)
        _snapshot.value = next
        return next
    }

    /** 既知の最終スナップショットを空状態へ戻し、未アタッチ状態にする。 */
    fun reset() {
        isPlayerAttached = false
        _snapshot.value = PlaybackSnapshot.Empty
    }

    companion object {
        /** スナップショットに影響する [Player.Event] 一覧。 */
        val SNAPSHOT_AFFECTING_EVENTS: IntArray = intArrayOf(
            Player.EVENT_IS_PLAYING_CHANGED,
            Player.EVENT_PLAY_WHEN_READY_CHANGED,
            Player.EVENT_PLAYBACK_STATE_CHANGED,
            Player.EVENT_MEDIA_ITEM_TRANSITION,
            Player.EVENT_MEDIA_METADATA_CHANGED,
            Player.EVENT_TIMELINE_CHANGED,
            Player.EVENT_PLAYER_ERROR,
        )

        /** 発火した [Player.Events] にスナップショット再計算が必要な変更が含まれるか判定する。 */
        fun hasSnapshotAffectingEvent(events: Player.Events): Boolean =
            events.containsAny(*SNAPSHOT_AFFECTING_EVENTS)

        /** 単一の [Player.Event] 定数がスナップショット再計算対象かどうか判定する。 */
        fun isSnapshotAffectingEventId(eventId: Int): Boolean =
            eventId in SNAPSHOT_AFFECTING_EVENTS
    }
}
