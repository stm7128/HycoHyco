package com.github.stm7128.hycohyco.ui

import com.github.stm7128.hycohyco.domain.model.ThemeSettings
import com.github.stm7128.hycohyco.domain.repository.ThemeRepository
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * テーマ設定監視の失敗が自動再試行対象の一時的障害かどうかを判定する。
 *
 * `IOException`（DataStore 読込・I/O 障害）のみ自動復旧を試み、
 * プログラム不整合等の通常例外は即座にエラー通知・手動再試行へ切り替える。
 */
internal fun isRetryableThemeObservationFailure(error: Throwable): Boolean = error is IOException

/**
 * テーマ設定の厳格監視（`themeSettingsStrict`）と有限リトライ復旧を担うコーディネーター。
 *
 * - 初回読込失敗は [ThemeUiState.LoadError] へ遷移し、空設定を書き込まず手動再試行を待つ。
 * - 正常取得後の監視失敗では直近の [ThemeUiState.Success.settings] を維持し、
 *   完了済みフラグや初回草稿を破棄しない。
 * - 自動リトライ対象は一時的な [IOException] に限定し、`Error` は捕捉せず伝播させる。
 * - 正常値 1 件だけの受信では失敗回数をリセットせず、一定期間（[stableResetDurationMs]）の
 *   安定受信後に次の障害が発生した場合のみ自動復旧回数をリセットする（常駐タイマー不使用）。
 * - 上限到達後または対象外例外時は手動再試行可能な状態（[ThemeUiState.Success.observationError]）へ移る。
 * - 世代管理（`generation`）で古い購読結果・例外・終了通知を無効化する。
 */
internal class MainThemeObserver(
    private val themeRepository: ThemeRepository,
    private val scope: CoroutineScope,
    private val uiState: MutableStateFlow<ThemeUiState>,
    private val firstLaunchState: MutableStateFlow<FirstLaunchUiState>,
    private val maxAutoRetryAttempts: Int = MAX_THEME_AUTO_RETRY_ATTEMPTS,
    private val autoRetryDelaysMs: List<Long> = THEME_AUTO_RETRY_DELAYS_MS,
    private val stableResetDurationMs: Long = THEME_OBSERVATION_STABLE_RESET_MS,
    private val monotonicTimeMs: () -> Long = { System.nanoTime() / 1_000_000L },
) {
    private var observationJob: Job? = null
    private var observationGeneration = 0L
    private var hasReceivedSettings = false
    private var autoRetryAttempt = 0
    private var stableSinceMs: Long? = null
    private var isManualRetryInFlight = false

    val isObservationActive: Boolean
        get() = observationJob?.isActive == true

    /**
     * 初回起動時のテーマ監視を開始する。
     */
    fun start() {
        startObservation(isManualRetry = false)
    }

    /**
     * 初回読込失敗時、または正常取得後の監視停止時に手動再試行を実行する。
     *
     * 再試行進行中、またはエラー無しの正常監視中は重複購読を防ぐため無視する。
     */
    fun retry() {
        when (val current = uiState.value) {
            is ThemeUiState.LoadError -> {
                if (current.isRetrying || isManualRetryInFlight) return
                uiState.value = current.copy(isRetrying = true)
                startObservation(isManualRetry = true)
            }
            is ThemeUiState.Success -> {
                if (isManualRetryInFlight || current.isRetryingObservation) return
                if (current.observationError == null && isObservationActive) return
                uiState.value = current.copy(isRetryingObservation = true)
                startObservation(isManualRetry = true)
            }
            ThemeUiState.Loading -> {
                if (isObservationActive) return
                startObservation(isManualRetry = true)
            }
        }
    }

    /**
     * 初回セットアップの保存成功後、監視が停止・失敗状態であれば 1 回分の復旧監視を開始する。
     */
    fun ensureActiveForFirstLaunchConfirm() {
        val current = uiState.value as? ThemeUiState.Success ?: return
        if (current.settings.isFirstLaunchCompleted) {
            firstLaunchState.value = FirstLaunchUiState()
            return
        }
        if (current.observationError != null || !isObservationActive) {
            if (isManualRetryInFlight) return
            uiState.value = current.copy(isRetryingObservation = true)
            startObservation(isManualRetry = true)
        }
    }

    private fun startObservation(isManualRetry: Boolean) {
        val generation = ++observationGeneration
        if (isManualRetry) {
            // 利用者の明示的な手動再試行または初回保存確認では新しい自動復旧サイクルを開始する
            autoRetryAttempt = 0
            stableSinceMs = null
        }
        isManualRetryInFlight = isManualRetry
        observationJob?.cancel()
        observationJob = scope.launch {
            try {
                runObservationLoop(generation)
            } catch (e: CancellationException) {
                throw e
            } finally {
                if (generation == observationGeneration) {
                    isManualRetryInFlight = false
                }
            }
        }
    }

    private suspend fun runObservationLoop(generation: Long) {
        while (generation == observationGeneration) {
            try {
                themeRepository.themeSettingsStrict.collect { settings ->
                    if (generation != observationGeneration) return@collect
                    handleSettingsEmission(settings)
                }
                // 上流 Flow が正常完了してしまった場合（有限テスト Flow 等）
                if (generation != observationGeneration) return
                handleUnexpectedStreamCompletion()
                return
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (generation != observationGeneration) return
                val shouldRetry = handleObservationFailure(e)
                if (!shouldRetry) return
                val delayMs = autoRetryDelaysMs
                    .getOrElse(autoRetryAttempt - 1) { autoRetryDelaysMs.lastOrNull() ?: 0L }
                    .coerceAtLeast(0L)
                if (delayMs > 0L) {
                    delay(delayMs)
                }
            }
        }
    }

    private fun handleSettingsEmission(settings: ThemeSettings) {
        // 正常値 1 件だけで失敗回数を消さず、安定継続の開始時刻のみ記録する
        if (autoRetryAttempt > 0 && stableSinceMs == null) {
            stableSinceMs = monotonicTimeMs()
        }
        isManualRetryInFlight = false
        val current = (uiState.value as? ThemeUiState.Success)?.settings
        val effective = if (current?.isFirstLaunchCompleted == true && !settings.isFirstLaunchCompleted) {
            // 一度完了済みと確認できた状態を画面上で未完了へ巻き戻さない
            settings.copy(isFirstLaunchCompleted = true)
        } else {
            settings
        }
        hasReceivedSettings = true
        uiState.value = ThemeUiState.Success(
            settings = effective,
            observationError = null,
            isRetryingObservation = false,
        )
        if (effective.isFirstLaunchCompleted) {
            firstLaunchState.value = FirstLaunchUiState()
        }
    }

    private fun handleObservationFailure(error: Exception): Boolean {
        if (!hasReceivedSettings) {
            stableSinceMs = null
            isManualRetryInFlight = false
            uiState.value = ThemeUiState.LoadError(
                message = THEME_SETTINGS_LOAD_ERROR_MESSAGE,
                isRetrying = false,
            )
            return false
        }
        val nowMs = monotonicTimeMs()
        val lastStableMs = stableSinceMs
        if (lastStableMs != null && nowMs - lastStableMs >= stableResetDurationMs) {
            // 十分な安定期間を経過した後の独立した障害には新しい自動復旧機会を与える
            autoRetryAttempt = 0
        }
        stableSinceMs = null

        if (isRetryableThemeObservationFailure(error) && autoRetryAttempt < maxAutoRetryAttempts) {
            autoRetryAttempt++
            val current = uiState.value as? ThemeUiState.Success
            if (current != null && !current.isRetryingObservation) {
                uiState.value = current.copy(isRetryingObservation = true)
            }
            return true
        }
        isManualRetryInFlight = false
        val current = uiState.value as? ThemeUiState.Success
        if (current != null) {
            uiState.value = current.copy(
                observationError = THEME_SETTINGS_OBSERVATION_ERROR_MESSAGE,
                isRetryingObservation = false,
            )
        }
        if (firstLaunchState.value.isSaving) {
            firstLaunchState.value = firstLaunchState.value.copy(
                isSaving = false,
                saveError = FIRST_LAUNCH_CONFIRM_ERROR_MESSAGE,
            )
        }
        return false
    }

    private fun handleUnexpectedStreamCompletion() {
        stableSinceMs = null
        isManualRetryInFlight = false
        if (!hasReceivedSettings) {
            uiState.value = ThemeUiState.LoadError(
                message = THEME_SETTINGS_LOAD_ERROR_MESSAGE,
                isRetrying = false,
            )
            return
        }
        val current = uiState.value as? ThemeUiState.Success
        if (current != null && !current.settings.isFirstLaunchCompleted && firstLaunchState.value.isSaving) {
            firstLaunchState.value = firstLaunchState.value.copy(
                isSaving = false,
                saveError = FIRST_LAUNCH_CONFIRM_ERROR_MESSAGE,
            )
        }
        if (current != null) {
            uiState.value = current.copy(
                observationError = THEME_SETTINGS_OBSERVATION_ERROR_MESSAGE,
                isRetryingObservation = false,
            )
        }
    }
}
