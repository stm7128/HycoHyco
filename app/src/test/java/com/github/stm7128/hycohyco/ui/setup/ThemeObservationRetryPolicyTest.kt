package com.github.stm7128.hycohyco.ui.setup

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.github.stm7128.hycohyco.data.local.ThemePreferencesDataSource
import com.github.stm7128.hycohyco.data.repository.ThemeRepositoryImpl
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.domain.model.ThemeSettings
import com.github.stm7128.hycohyco.ui.FIRST_LAUNCH_CONFIRM_ERROR_MESSAGE
import com.github.stm7128.hycohyco.ui.FirstLaunchUiState
import com.github.stm7128.hycohyco.ui.MAX_THEME_AUTO_RETRY_ATTEMPTS
import com.github.stm7128.hycohyco.ui.MainThemeObserver
import com.github.stm7128.hycohyco.ui.THEME_OBSERVATION_STABLE_RESET_MS
import com.github.stm7128.hycohyco.ui.THEME_SETTINGS_OBSERVATION_ERROR_MESSAGE
import com.github.stm7128.hycohyco.ui.ThemeUiState
import java.io.IOException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * M73-F2-Y01: 自動リトライ対象の限定（IOException のみ / Error 非捕捉）と
 * 安定継続期間ベースのリトライ上限管理の JVM 単体テスト。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ThemeObservationRetryPolicyTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `正常値emit直後にIOExceptionを繰り返しても失敗回数がリセットされず上限で停止する`() = runTest(testDispatcher) {
        var subscriptions = 0
        val repo = SwitchableThemeRepository {
            subscriptions++
            flow {
                emit(ThemeSettings(themeMode = AppThemeMode.HYPER_OS, isFirstLaunchCompleted = true))
                throw IOException("flaky read failure #$subscriptions")
            }
        }
        val uiState = MutableStateFlow<ThemeUiState>(ThemeUiState.Loading)
        val firstLaunchState = MutableStateFlow(FirstLaunchUiState())
        val observerScope = CoroutineScope(testDispatcher + SupervisorJob())
        try {
            val observer = MainThemeObserver(
                themeRepository = repo,
                scope = observerScope,
                uiState = uiState,
                firstLaunchState = firstLaunchState,
                monotonicTimeMs = { testScheduler.currentTime },
            )
            observer.start()
            advanceUntilIdle()

            // 初回 1 + 自動リトライ MAX 回で停止し、正常値 1 件だけの通知では無限継続しない
            assertEquals(1 + MAX_THEME_AUTO_RETRY_ATTEMPTS, subscriptions)
            val failed = uiState.value as ThemeUiState.Success
            assertEquals(THEME_SETTINGS_OBSERVATION_ERROR_MESSAGE, failed.observationError)
            assertFalse(failed.isRetryingObservation)
            assertEquals(AppThemeMode.HYPER_OS, failed.settings.themeMode)
        } finally {
            observerScope.cancel()
        }
    }

    private fun prefsWith(completed: Boolean, mode: AppThemeMode = AppThemeMode.HYPER_OS) =
        androidx.datastore.preferences.core.preferencesOf(
            booleanPreferencesKey("is_first_launch_completed") to completed,
            stringPreferencesKey("app_theme_mode") to mode.name,
        )

    @Test
    fun `十分な安定期間を経過した後の独立したIOExceptionでは新たな自動復旧機会を与える`() = runTest(testDispatcher) {
        val store = ControllableThemeStore()
        store.updateData { prefsWith(completed = true) }
        val repo = ThemeRepositoryImpl(ThemePreferencesDataSource(store))
        val uiState = MutableStateFlow<ThemeUiState>(ThemeUiState.Loading)
        val scope = CoroutineScope(testDispatcher + SupervisorJob())
        try {
            val observer = MainThemeObserver(repo, scope, uiState, MutableStateFlow(FirstLaunchUiState())) {
                testScheduler.currentTime
            }
            observer.start()
            runCurrent()
            store.remainingReadFailures = MAX_THEME_AUTO_RETRY_ATTEMPTS - 1
            store.emitError(IOException("first outage"))
            advanceUntilIdle()
            assertNull((uiState.value as ThemeUiState.Success).observationError)
            val subsAfterFirst = store.subscriptionCount

            advanceTimeBy(THEME_OBSERVATION_STABLE_RESET_MS)
            runCurrent()
            store.emitError(IOException("second outage"))
            advanceUntilIdle()
            assertEquals(subsAfterFirst + 1, store.subscriptionCount)
            assertNull((uiState.value as ThemeUiState.Success).observationError)
            assertFalse((uiState.value as ThemeUiState.Success).isRetryingObservation)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `リトライ対象外の例外では自動再試行せず直近設定を維持し手動再試行可能にする`() = runTest(testDispatcher) {
        val store = ControllableThemeStore()
        store.updateData { prefsWith(completed = false, mode = AppThemeMode.MATERIAL_YOU) }
        val repo = ThemeRepositoryImpl(ThemePreferencesDataSource(store))
        val uiState = MutableStateFlow<ThemeUiState>(ThemeUiState.Loading)
        val firstLaunchState = MutableStateFlow(FirstLaunchUiState(isSaving = true))
        val scope = CoroutineScope(testDispatcher + SupervisorJob())
        try {
            val observer = MainThemeObserver(repo, scope, uiState, firstLaunchState) {
                testScheduler.currentTime
            }
            observer.start()
            runCurrent()
            assertEquals(1, store.subscriptionCount)

            store.emitError(IllegalStateException("unexpected state"))
            advanceUntilIdle()
            assertEquals(1, store.subscriptionCount)
            val failed = uiState.value as ThemeUiState.Success
            assertEquals(THEME_SETTINGS_OBSERVATION_ERROR_MESSAGE, failed.observationError)
            assertFalse(failed.isRetryingObservation)
            assertEquals(AppThemeMode.MATERIAL_YOU, failed.settings.themeMode)
            assertFalse(firstLaunchState.value.isSaving)
            assertEquals(FIRST_LAUNCH_CONFIRM_ERROR_MESSAGE, firstLaunchState.value.saveError)

            observer.retry()
            advanceUntilIdle()
            assertEquals(2, store.subscriptionCount)
            assertNull((uiState.value as ThemeUiState.Success).observationError)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `Error系の深刻な例外は握りつぶされず伝播する`() = runTest(testDispatcher) {
        val capturedErrors = mutableListOf<Throwable>()
        val handler = CoroutineExceptionHandler { _, throwable -> capturedErrors.add(throwable) }
        val store = ControllableThemeStore()
        store.updateData { prefsWith(completed = true) }
        val repo = ThemeRepositoryImpl(ThemePreferencesDataSource(store))
        val uiState = MutableStateFlow<ThemeUiState>(ThemeUiState.Loading)
        val scope = CoroutineScope(testDispatcher + SupervisorJob() + handler)
        try {
            val observer = MainThemeObserver(repo, scope, uiState, MutableStateFlow(FirstLaunchUiState())) {
                testScheduler.currentTime
            }
            observer.start()
            runCurrent()
            val fatalError = AssertionError("fatal jvm error")
            store.emitError(fatalError)
            advanceUntilIdle()
            assertEquals(1, capturedErrors.size)
            assertSame(fatalError, capturedErrors.single())
            assertEquals(1, store.subscriptionCount)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `自動復旧中の手動再試行連打と旧世代例外が新世代に影響しない`() = runTest(testDispatcher) {
        val store = ControllableThemeStore()
        store.updateData { prefsWith(completed = true) }
        val repo = ThemeRepositoryImpl(ThemePreferencesDataSource(store))
        val uiState = MutableStateFlow<ThemeUiState>(ThemeUiState.Loading)
        val scope = CoroutineScope(testDispatcher + SupervisorJob())
        try {
            val observer = MainThemeObserver(repo, scope, uiState, MutableStateFlow(FirstLaunchUiState())) {
                testScheduler.currentTime
            }
            observer.start()
            runCurrent()
            store.emitError(IOException("transient"))
            runCurrent()
            assertTrue((uiState.value as ThemeUiState.Success).isRetryingObservation)
            observer.retry()
            runCurrent()
            assertEquals(1, store.subscriptionCount)
            advanceUntilIdle()
            assertEquals(2, store.subscriptionCount)
            assertNull((uiState.value as ThemeUiState.Success).observationError)
        } finally {
            scope.cancel()
        }

        val oldEvents = MutableSharedFlow<Result<ThemeSettings>>(extraBufferCapacity = 4)
        val newEvents = MutableSharedFlow<Result<ThemeSettings>>(extraBufferCapacity = 4)
        var subIndex = 0
        val genRepo = SwitchableThemeRepository {
            val source = if (subIndex++ == 0) oldEvents else newEvents
            flow { source.collect { emit(it.getOrThrow()) } }
        }
        val uiState2 = MutableStateFlow<ThemeUiState>(ThemeUiState.Loading)
        val scope2 = CoroutineScope(testDispatcher + SupervisorJob())
        try {
            val observer2 = MainThemeObserver(genRepo, scope2, uiState2, MutableStateFlow(FirstLaunchUiState()))
            observer2.start()
            runCurrent()
            oldEvents.emit(Result.success(ThemeSettings(themeMode = AppThemeMode.HYPER_OS, isFirstLaunchCompleted = true)))
            runCurrent()
            uiState2.value = (uiState2.value as ThemeUiState.Success).copy(
                observationError = THEME_SETTINGS_OBSERVATION_ERROR_MESSAGE,
            )
            observer2.retry()
            runCurrent()
            newEvents.emit(Result.success(ThemeSettings(themeMode = AppThemeMode.MATERIAL_YOU, isFirstLaunchCompleted = true)))
            runCurrent()
            // 旧世代からの遅延例外が無効化され新世代の正常状態を破壊しない
            oldEvents.emit(Result.failure(IOException("stale generation failure")))
            runCurrent()
            val finalState = uiState2.value as ThemeUiState.Success
            assertNull(finalState.observationError)
            assertFalse(finalState.isRetryingObservation)
            assertEquals(AppThemeMode.MATERIAL_YOU, finalState.settings.themeMode)
        } finally {
            scope2.cancel()
        }
    }
}
