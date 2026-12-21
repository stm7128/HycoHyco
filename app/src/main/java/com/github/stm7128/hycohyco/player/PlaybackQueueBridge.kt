package com.github.stm7128.hycohyco.player

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * OS メディアコントロール・MediaSession へ公開するキュー前後スキップ可否。
 */
data class QueueSkipAvailability(
    val isQueueActive: Boolean = false,
    val canSkipPrevious: Boolean = false,
    val canSkipNext: Boolean = false,
)

/**
 * `player/` レイヤーが `ui/player/` の ViewModel に直接依存せず、
 * 再生キューの前後スキップ操作と有効状態を仲介するブリッジ。
 */
class PlaybackQueueBridge {
    private class NavigatorRegistration(
        val owner: Any,
        val onSkipPrevious: () -> Boolean,
        val onSkipNext: () -> Boolean,
    )

    private val lock = Any()
    private var registration: NavigatorRegistration? = null

    private val _availability = MutableStateFlow(QueueSkipAvailability())
    val availability: StateFlow<QueueSkipAvailability> = _availability.asStateFlow()

    /** 通常プレイヤーのスキップ実行ハンドラを登録する。 */
    fun attachNavigator(
        owner: Any,
        onSkipPrevious: () -> Boolean,
        onSkipNext: () -> Boolean,
    ) {
        synchronized(lock) {
            val ownerChanged = registration?.owner !== owner
            registration = NavigatorRegistration(
                owner = owner,
                onSkipPrevious = onSkipPrevious,
                onSkipNext = onSkipNext,
            )
            if (ownerChanged) {
                _availability.value = QueueSkipAvailability()
            }
        }
    }

    /** 現在登録中の `owner` と一致する場合のみ前後スキップ可否を更新する。 */
    fun updateAvailability(owner: Any, availability: QueueSkipAvailability) {
        synchronized(lock) {
            if (registration?.owner === owner) {
                _availability.value = availability
            }
        }
    }

    /** 現在登録中の `owner` と一致する場合のみハンドラを解除し、可否を無効化する。 */
    fun detachNavigator(owner: Any) {
        synchronized(lock) {
            if (registration?.owner === owner) {
                registration = null
                _availability.value = QueueSkipAvailability()
            }
        }
    }

    /** ショート再生など通常キュー外の再生開始時に、残留した通常キュー操作を無効化する。 */
    fun clearAvailabilityForExternalPlayback() {
        synchronized(lock) {
            _availability.value = QueueSkipAvailability()
        }
    }

    /** 前の動画へスキップする。キュー無効時または実行不可時は `false` を返す。 */
    fun requestSkipPrevious(): Boolean {
        val snapshot = _availability.value
        if (!snapshot.isQueueActive || !snapshot.canSkipPrevious) return false
        val handler = synchronized(lock) { registration?.onSkipPrevious } ?: return false
        return handler()
    }

    /** 次の動画へスキップする。キュー無効時または実行不可時は `false` を返す。 */
    fun requestSkipNext(): Boolean {
        val snapshot = _availability.value
        if (!snapshot.isQueueActive || !snapshot.canSkipNext) return false
        val handler = synchronized(lock) { registration?.onSkipNext } ?: return false
        return handler()
    }
}
