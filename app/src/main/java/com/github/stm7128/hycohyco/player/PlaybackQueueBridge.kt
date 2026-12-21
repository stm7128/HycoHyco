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
    private var isExternalPlaybackActive: Boolean = false
    private var playbackEpoch: Long = 0L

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
                playbackEpoch++
                isExternalPlaybackActive = false
                _availability.value = QueueSkipAvailability()
            }
        }
    }

    /**
     * 通常再生の明示的開始時に要求世代を発行する。
     * 非同期処理側で [activateAvailability] を呼ぶ際、外部再生クリアや所有者交代が
     * 先に発生していないかを検証するために使用する。
     */
    fun beginOwnerPlayback(owner: Any): Long {
        synchronized(lock) {
            if (registration?.owner !== owner) return INVALID_PLAYBACK_EPOCH
            return ++playbackEpoch
        }
    }

    /**
     * 発行済みの要求世代が最新かつ登録中の `owner` が一致する場合のみ、
     * 外部再生抑止を解除して可否を反映する。
     */
    fun activateAvailability(
        owner: Any,
        availability: QueueSkipAvailability,
        expectedEpoch: Long,
    ): Boolean {
        synchronized(lock) {
            if (registration?.owner !== owner) return false
            if (expectedEpoch == INVALID_PLAYBACK_EPOCH || expectedEpoch != playbackEpoch) {
                return false
            }
            isExternalPlaybackActive = false
            _availability.value = availability
            return true
        }
    }

    /** 登録中の `owner` と一致し、かつ外部再生中でない場合のみ前後スキップ可否を更新する。 */
    fun updateAvailability(owner: Any, availability: QueueSkipAvailability) {
        synchronized(lock) {
            if (registration?.owner !== owner || isExternalPlaybackActive) return
            _availability.value = availability
        }
    }

    /** 指定 `owner` が現在も登録中かつ外部再生中でないかを返す。 */
    fun isOwnerActive(owner: Any): Boolean =
        synchronized(lock) {
            !isExternalPlaybackActive && registration?.owner === owner
        }

    /** 現在登録中の `owner` と一致する場合のみハンドラを解除し、可否を無効化する。 */
    fun detachNavigator(owner: Any) {
        synchronized(lock) {
            if (registration?.owner === owner) {
                registration = null
                playbackEpoch++
                isExternalPlaybackActive = false
                _availability.value = QueueSkipAvailability()
            }
        }
    }

    /** ショート再生など通常キュー外の再生開始時に、残留操作と後続の通常更新を無効化する。 */
    fun clearAvailabilityForExternalPlayback() {
        synchronized(lock) {
            isExternalPlaybackActive = true
            playbackEpoch++
            _availability.value = QueueSkipAvailability()
        }
    }

    /** 前の動画へスキップする。キュー無効時・外部再生中・実行不可時は `false` を返す。 */
    fun requestSkipPrevious(): Boolean =
        dispatchSkip(
            canSkip = { it.canSkipPrevious },
            selectHandler = { it.onSkipPrevious },
        )

    /** 次の動画へスキップする。キュー無効時・外部再生中・実行不可時は `false` を返す。 */
    fun requestSkipNext(): Boolean =
        dispatchSkip(
            canSkip = { it.canSkipNext },
            selectHandler = { it.onSkipNext },
        )

    private inline fun dispatchSkip(
        canSkip: (QueueSkipAvailability) -> Boolean,
        selectHandler: (NavigatorRegistration) -> () -> Boolean,
    ): Boolean {
        val handler = synchronized(lock) {
            if (isExternalPlaybackActive) return false
            val currentRegistration = registration ?: return false
            val snapshot = _availability.value
            if (!snapshot.isQueueActive || !canSkip(snapshot)) return false
            selectHandler(currentRegistration)
        }
        return handler()
    }

    companion object {
        /** 所有者不一致等で通常再生世代を発行できなかった場合の無効値。 */
        const val INVALID_PLAYBACK_EPOCH: Long = 0L
    }
}
