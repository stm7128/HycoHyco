package com.github.stm7128.hycohyco.player

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * スリープタイマーのモード
 */
enum class SleepTimerMode(val label: String, val minutes: Int?) {
    OFF("オフ", null),
    MIN_15("15分", 15),
    MIN_30("30分", 30),
    MIN_60("60分", 60),
    END_OF_VIDEO("この動画の終了時", null)
}

/**
 * スリープタイマー管理マネージャー
 */
class SleepTimerManager internal constructor(
    private val pausePlaybackAction: () -> Unit,
    mainDispatcher: CoroutineDispatcher = Dispatchers.Main,
) {
    constructor(playbackManager: NicoPlaybackManager) : this(
        pausePlaybackAction = { playbackManager.pause() },
        mainDispatcher = Dispatchers.Main,
    )

    private val scope = CoroutineScope(mainDispatcher + SupervisorJob())
    private var timerJob: Job? = null

    private val _currentMode = MutableStateFlow(SleepTimerMode.OFF)
    val currentMode: StateFlow<SleepTimerMode> = _currentMode.asStateFlow()

    private val _remainingSeconds = MutableStateFlow<Int?>(null)
    val remainingSeconds: StateFlow<Int?> = _remainingSeconds.asStateFlow()
    private val pendingVideoEndStop = AtomicBoolean(false)

    fun setTimer(mode: SleepTimerMode) {
        timerJob?.cancel()
        timerJob = null
        pendingVideoEndStop.set(false)
        _currentMode.value = mode

        val minutes = mode.minutes
        if (minutes == null) {
            _remainingSeconds.value = null
            return
        }

        val totalSeconds = minutes * 60
        _remainingSeconds.value = totalSeconds

        timerJob = scope.launch {
            var currentSec = totalSeconds
            while (isActive && currentSec > 0) {
                delay(1000L)
                currentSec--
                _remainingSeconds.value = currentSec
            }
            pausePlaybackAction()
            _currentMode.value = SleepTimerMode.OFF
            _remainingSeconds.value = null
        }
    }

    /**
     * 動画が終了した際に呼ばれるフック
     */
    fun onVideoEnded() {
        if (_currentMode.value == SleepTimerMode.END_OF_VIDEO) {
            pendingVideoEndStop.set(true)
            pausePlaybackAction()
            _currentMode.value = SleepTimerMode.OFF
            _remainingSeconds.value = null
        }
    }

    /**
     * 単曲リピート (`REPEAT_MODE_ONE`) の周回境界で呼ばれるフック。
     *
     * リピート中は `Player.STATE_ENDED` へ遷移しないため、
     * `END_OF_VIDEO` が有効な場合は周回終端で再生を停止し、未消費フラグを残さない。
     */
    fun onRepeatCycleEnded() {
        if (_currentMode.value == SleepTimerMode.END_OF_VIDEO) {
            pendingVideoEndStop.set(false)
            pausePlaybackAction()
            _currentMode.value = SleepTimerMode.OFF
            _remainingSeconds.value = null
        }
    }

    /** 動画終了時スリープタイマーによる停止要求を 1 回だけ消費する。 */
    fun consumePendingVideoEndStop(): Boolean = pendingVideoEndStop.getAndSet(false)

    /** 次の動画再生開始前に未消費の終了停止フラグをクリアする。 */
    fun clearPendingVideoEndStop() {
        pendingVideoEndStop.set(false)
    }

    fun cancelTimer() {
        setTimer(SleepTimerMode.OFF)
    }
}
