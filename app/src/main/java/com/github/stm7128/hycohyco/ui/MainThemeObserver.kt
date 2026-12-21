package com.github.stm7128.hycohyco.ui

import com.github.stm7128.hycohyco.domain.model.ThemeSettings
import com.github.stm7128.hycohyco.domain.repository.ThemeRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * テーマ設定の厳格監視（`themeSettingsStrict`）と有限リトライ復旧を担うコーディネーター。
 *
 * - 初回読込失敗は [ThemeUiState.LoadError] へ遷移し、空設定を書き込まず手動再試行を待つ。
 * - 正常取得後の監視失敗では直近の [ThemeUiState.Success.settings] を維持し、
 *   完了済みフラグや初回草稿を破棄しない。
 * - 一時的な例外には上限回数・段階待機付きの自動再購読を行い、
 *   上限到達後は手動再試行可能な状態（[ThemeUiState.Success.observationError]）へ移る。
 * - 世代管理（`generation`）で古い購読結果・例外・終了通知を無効化する。
 */
internal class MainThemeObserver(
    private val themeRepository: ThemeRepository,
    private val scope: CoroutineScope,
    private val uiState: MutableStateFlow<ThemeUiState>,
    private val firstLaunchState: MutableStateFlow<FirstLaunchUiState>,
    private val maxAutoRetryAttempts: Int = MAX_THEME_AUTO_RETRY_ATTEMPTS,
    private val autoRetryDelaysMs: List<Long> = THEME_AUTO_RETRY_DELAYS_MS,
) {
    private var observationJob: Job? = null
    private var observationGeneration = 0L
    private var hasReceivedSettings = false
    private var autoRetryAttempt = 0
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
            autoRetryAttempt = 0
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
            } catch (_: Throwable) {
                if (generation != observationGeneration) return
                val shouldRetry = handleObservationFailure()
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
        autoRetryAttempt = 0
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

    private fun handleObservationFailure(): Boolean {
        if (!hasReceivedSettings) {
            isManualRetryInFlight = false
            uiState.value = ThemeUiState.LoadError(
                message = THEME_SETTINGS_LOAD_ERROR_MESSAGE,
                isRetrying = false,
            )
            return false
        }
        if (autoRetryAttempt < maxAutoRetryAttempts) {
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
