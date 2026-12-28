package com.github.stm7128.hycohyco.player

import android.os.SystemClock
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
    MIN_45("45分", 45),
    MIN_60("60分", 60),
    CUSTOM("カスタム", null),
    END_OF_VIDEO("この動画の終了時", null)
}

/**
 * スリープタイマー管理マネージャー
 */
class SleepTimerManager internal constructor(
    private val pausePlaybackAction: () -> Unit,
    private val setVolumeAction: (Float) -> Unit = {},
    mainDispatcher: CoroutineDispatcher = Dispatchers.Main,
    private val elapsedRealtimeMs: () -> Long = { SystemClock.elapsedRealtime() },
) {
    constructor(playbackManager: NicoPlaybackManager) : this(
        pausePlaybackAction = { playbackManager.pause() },
        setVolumeAction = { playbackManager.setVolume(it) },
        mainDispatcher = Dispatchers.Main,
        elapsedRealtimeMs = { SystemClock.elapsedRealtime() },
    )

    private val scope = CoroutineScope(mainDispatcher + SupervisorJob())
    private var timerJob: Job? = null

    private val _currentMode = MutableStateFlow(SleepTimerMode.OFF)
    val currentMode: StateFlow<SleepTimerMode> = _currentMode.asStateFlow()

    private val _remainingSeconds = MutableStateFlow<Int?>(null)
    val remainingSeconds: StateFlow<Int?> = _remainingSeconds.asStateFlow()
    private val pendingVideoEndStop = AtomicBoolean(false)

    fun setTimer(mode: SleepTimerMode) {
        if (mode == SleepTimerMode.CUSTOM) {
            setCustomMinutes(DEFAULT_CUSTOM_MINUTES)
            return
        }
        val minutes = mode.minutes
        if (minutes == null) {
            stopAndReset(mode)
            return
        }
        startCountdown(mode, minutes * 60)
    }

    /** 任意分数（1〜180 分にクランプ）でカスタムスリープタイマーを開始する */
    fun setCustomMinutes(minutes: Int) {
        val safeMinutes = minutes.coerceIn(MIN_CUSTOM_MINUTES, MAX_CUSTOM_MINUTES)
        startCountdown(SleepTimerMode.CUSTOM, safeMinutes * 60)
    }

    /** カウントダウン中の残り時間を延長する（最大 180 分上限・フェードアウト中なら音量復元） */
    fun extendMinutes(deltaMinutes: Int = DEFAULT_EXTEND_MINUTES) {
        val currentRemaining = _remainingSeconds.value ?: return
        if (deltaMinutes <= 0) return
        val maxSeconds = MAX_CUSTOM_MINUTES * 60
        val nextSeconds = (currentRemaining.toLong() + deltaMinutes * 60L)
            .coerceAtMost(maxSeconds.toLong())
            .toInt()
        val currentMode = _currentMode.value
        val nextMode = if (currentMode.minutes != null) SleepTimerMode.CUSTOM else currentMode
        startCountdown(nextMode, nextSeconds)
    }

    private fun stopAndReset(mode: SleepTimerMode) {
        timerJob?.cancel()
        timerJob = null
        pendingVideoEndStop.set(false)
        setVolumeAction(FULL_VOLUME)
        _currentMode.value = mode
        _remainingSeconds.value = null
    }

    private fun startCountdown(mode: SleepTimerMode, totalSeconds: Int) {
        timerJob?.cancel()
        timerJob = null
        pendingVideoEndStop.set(false)
        setVolumeAction(FULL_VOLUME)
        val initialSeconds = totalSeconds.coerceAtLeast(1)
        val targetEndMs = elapsedRealtimeMs() + initialSeconds * 1000L
        _currentMode.value = mode
        _remainingSeconds.value = initialSeconds

        timerJob = scope.launch {
            while (isActive) {
                val remainingMs = targetEndMs - elapsedRealtimeMs()
                if (remainingMs <= 0L) break
                delay(remainingMs.coerceAtMost(1000L))
                val nextRemainingMs = targetEndMs - elapsedRealtimeMs()
                val nextSec = if (nextRemainingMs <= 0L) 0 else ((nextRemainingMs + 999L) / 1000L).toInt()
                _remainingSeconds.value = nextSec
                if (nextSec in 1..FADE_OUT_SECONDS) {
                    setVolumeAction(nextSec.toFloat() / FADE_OUT_SECONDS.toFloat())
                }
                if (nextSec <= 0) break
            }
            if (!isActive) return@launch
            try {
                pausePlaybackAction()
            } finally {
                setVolumeAction(FULL_VOLUME)
                _currentMode.value = SleepTimerMode.OFF
                _remainingSeconds.value = null
            }
        }
    }

    /**
     * 動画が終了した際に呼ばれるフック
     */
    fun onVideoEnded() {
        if (_currentMode.value == SleepTimerMode.END_OF_VIDEO) {
            pendingVideoEndStop.set(true)
            try {
                pausePlaybackAction()
            } finally {
                setVolumeAction(FULL_VOLUME)
                _currentMode.value = SleepTimerMode.OFF
                _remainingSeconds.value = null
            }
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
            try {
                pausePlaybackAction()
            } finally {
                setVolumeAction(FULL_VOLUME)
                _currentMode.value = SleepTimerMode.OFF
                _remainingSeconds.value = null
            }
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

    companion object {
        const val MIN_CUSTOM_MINUTES = 1
        const val MAX_CUSTOM_MINUTES = 180
        const val DEFAULT_CUSTOM_MINUTES = 20
        const val DEFAULT_EXTEND_MINUTES = 10
        const val FADE_OUT_SECONDS = 10
        private const val FULL_VOLUME = 1.0f
    }
}
