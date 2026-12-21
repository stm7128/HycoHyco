package com.github.stm7128.hycohyco.ui.setup

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.github.stm7128.hycohyco.data.local.ThemePreferencesDataSource
import com.github.stm7128.hycohyco.data.repository.ThemeRepositoryImpl
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.domain.model.DarkThemeConfig
import com.github.stm7128.hycohyco.domain.model.ThemeSettings
import com.github.stm7128.hycohyco.ui.FirstLaunchUiState
import com.github.stm7128.hycohyco.ui.MAX_THEME_AUTO_RETRY_ATTEMPTS
import com.github.stm7128.hycohyco.ui.MainThemeObserver
import com.github.stm7128.hycohyco.ui.MainViewModel
import com.github.stm7128.hycohyco.ui.THEME_AUTO_RETRY_DELAYS_MS
import com.github.stm7128.hycohyco.ui.THEME_SETTINGS_OBSERVATION_ERROR_MESSAGE
import com.github.stm7128.hycohyco.ui.ThemeUiState
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * M73-F1-B01: 正常読込後のテーマ設定監視復旧・有限再試行・競合防止の回帰テスト。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ThemeObservationRecoveryTest {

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
    fun `正常取得後のIOExceptionから待機後に自動復旧し監視中の設定変更も反映される`() = runTest(testDispatcher) {
        val store = ControllableThemeStore()
        store.edit {
            it[booleanPreferencesKey("is_first_launch_completed")] = true
            it[stringPreferencesKey("app_theme_mode")] = AppThemeMode.HYPER_OS.name
        }
        val repo = ThemeRepositoryImpl(ThemePreferencesDataSource(store))
        val vm = MainViewModel(repo)
        advanceUntilIdle()
        assertEquals(1, store.subscriptionCount)

        // 監視が IOException で中断しても直近設定を維持し完了状態を巻き戻さない
        store.emitError(IOException("/data/user/0/secret.pb io error"))
        runCurrent()
        val retrying = vm.uiState.value as ThemeUiState.Success
        assertEquals(AppThemeMode.HYPER_OS, retrying.settings.themeMode)
        assertTrue(retrying.settings.isFirstLaunchCompleted)
        assertTrue(retrying.isRetryingObservation)
        assertNull(retrying.observationError)

        // 失敗中に設定変更（テーマ・ダーク・ダイナミック・AMOLED・ブラー）を永続化
        store.edit {
            it[stringPreferencesKey("app_theme_mode")] = AppThemeMode.MATERIAL_YOU.name
            it[stringPreferencesKey("dark_theme_config")] = DarkThemeConfig.DARK.name
            it[booleanPreferencesKey("is_dynamic_color")] = false
            it[booleanPreferencesKey("is_amoled_black")] = true
            it[booleanPreferencesKey("is_blur_enabled")] = false
        }

        // 待機時間前は再購読しない（高頻度リトライ禁止）
        advanceTimeBy(THEME_AUTO_RETRY_DELAYS_MS[0] - 1L)
        assertEquals(1, store.subscriptionCount)

        // 待機時間到達で自動再購読し、最新値へ収束
        advanceTimeBy(1L)
        runCurrent()
        assertEquals(2, store.subscriptionCount)
        val recovered = vm.uiState.value as ThemeUiState.Success
        assertNull(recovered.observationError)
        assertFalse(recovered.isRetryingObservation)
        assertEquals(AppThemeMode.MATERIAL_YOU, recovered.settings.themeMode)
        assertEquals(DarkThemeConfig.DARK, recovered.settings.darkThemeConfig)
        assertFalse(recovered.settings.isDynamicColor)
        assertTrue(recovered.settings.isAmoledBlack)
        assertFalse(recovered.settings.isBlurEnabled)
        assertTrue(recovered.settings.isFirstLaunchCompleted)

        // 復旧後の通常変更にも継続して追従
        vm.setDarkThemeConfig(DarkThemeConfig.LIGHT)
        advanceUntilIdle()
        assertEquals(DarkThemeConfig.LIGHT, (vm.uiState.value as ThemeUiState.Success).settings.darkThemeConfig)
    }

    @Test
    fun `自動復旧上限に到達したら停止し手動再試行で復旧する`() = runTest(testDispatcher) {
        val store = ControllableThemeStore()
        store.edit {
            it[booleanPreferencesKey("is_first_launch_completed")] = true
            it[stringPreferencesKey("app_theme_mode")] = AppThemeMode.HYPER_OS.name
        }
        val repo = ThemeRepositoryImpl(ThemePreferencesDataSource(store))
        val vm = MainViewModel(repo)
        advanceUntilIdle()
        assertEquals(1, store.subscriptionCount)

        // すべての再読込が失敗する状態で中断
        store.alwaysFailRead = IOException("/internal/path denied")
        store.emitError(IOException("transient"))
        advanceUntilIdle()

        // 初回 1 + 自動リトライ MAX 回で停止し、無限リトライしない
        assertEquals(1 + MAX_THEME_AUTO_RETRY_ATTEMPTS, store.subscriptionCount)
        val failed = vm.uiState.value as ThemeUiState.Success
        assertEquals(THEME_SETTINGS_OBSERVATION_ERROR_MESSAGE, failed.observationError)
        assertFalse(failed.observationError!!.contains("/internal/path"))
        assertFalse(failed.isRetryingObservation)
        assertEquals(AppThemeMode.HYPER_OS, failed.settings.themeMode)
        assertTrue(failed.settings.isFirstLaunchCompleted)

        // 障害解消後に手動再試行すると復旧し、設定変更にも追従
        store.alwaysFailRead = null
        store.edit { it[stringPreferencesKey("app_theme_mode")] = AppThemeMode.MATERIAL_YOU.name }
        vm.retryThemeObservation()
        advanceUntilIdle()

        val recovered = vm.uiState.value as ThemeUiState.Success
        assertNull(recovered.observationError)
        assertFalse(recovered.isRetryingObservation)
        assertEquals(AppThemeMode.MATERIAL_YOU, recovered.settings.themeMode)
    }

    @Test
    fun `初回草稿は監視失敗中も破棄されず保存成功と監視失敗の競合後に自動復旧で完了する`() = runTest(testDispatcher) {
        val store = ControllableThemeStore()
        val repo = ThemeRepositoryImpl(ThemePreferencesDataSource(store))
        val vm = MainViewModel(repo)
        advanceUntilIdle()

        vm.selectFirstLaunchThemeMode(AppThemeMode.MATERIAL_YOU)
        // 監視失敗と自動再試行 1 回失敗後も草稿を維持
        store.remainingReadFailures = 1
        store.emitError(IOException("temp"))
        advanceTimeBy(THEME_AUTO_RETRY_DELAYS_MS[0] - 1L)
        assertEquals(AppThemeMode.MATERIAL_YOU, vm.firstLaunchState.value.draftThemeMode)

        // その間に確定保存が成功 → 再試行 2 回目で true を受信し完了へ進む
        vm.confirmFirstLaunch()
        advanceUntilIdle()
        val completed = vm.uiState.value as ThemeUiState.Success
        assertTrue(completed.settings.isFirstLaunchCompleted)
        assertEquals(AppThemeMode.MATERIAL_YOU, completed.settings.themeMode)
        assertFalse(vm.firstLaunchState.value.isSaving)
        assertNull(vm.firstLaunchState.value.saveError)
    }

    @Test
    fun `再試行連打でも多重購読せず古い世代の結果と例外は無効化される`() = runTest(testDispatcher) {
        val store = ControllableThemeStore()
        store.edit {
            it[booleanPreferencesKey("is_first_launch_completed")] = true
            it[stringPreferencesKey("app_theme_mode")] = AppThemeMode.HYPER_OS.name
        }
        val repo = ThemeRepositoryImpl(ThemePreferencesDataSource(store))
        val vm = MainViewModel(repo)
        advanceUntilIdle()

        store.alwaysFailRead = IOException("down")
        store.emitError(IOException("initial drop"))
        advanceUntilIdle()
        val subsBeforeRetry = store.subscriptionCount

        // 遅延ゲートで手動再試行を待機中に連打
        val gate = CompletableDeferred<Unit>()
        store.alwaysFailRead = null
        store.pendingFirstRead = gate
        vm.retryThemeObservation()
        vm.retryThemeObservation()
        vm.retryThemeObservation()
        runCurrent()
        assertEquals(subsBeforeRetry + 1, store.subscriptionCount)

        gate.complete(Unit)
        advanceUntilIdle()
        assertNull((vm.uiState.value as ThemeUiState.Success).observationError)
        // 正常稼働中の再試行呼出は無視
        vm.retryThemeObservation()
        runCurrent()
        assertEquals(subsBeforeRetry + 1, store.subscriptionCount)

        // 古い世代の遅延結果・例外が無効化されることを直接確認
        val oldFlow = MutableSharedFlow<ThemeSettings>(extraBufferCapacity = 4)
        val newFlow = MutableSharedFlow<ThemeSettings>(extraBufferCapacity = 4)
        var subIndex = 0
        val genRepo = SwitchableThemeRepository { if (subIndex++ == 0) oldFlow else newFlow }
        val uiState = MutableStateFlow<ThemeUiState>(ThemeUiState.Loading)
        val firstLaunchState = MutableStateFlow(FirstLaunchUiState())
        val observerScope = CoroutineScope(testDispatcher + SupervisorJob())
        try {
            val observer = MainThemeObserver(genRepo, observerScope, uiState, firstLaunchState)
            observer.start()
            runCurrent()
            oldFlow.emit(ThemeSettings(themeMode = AppThemeMode.HYPER_OS, isFirstLaunchCompleted = false))
            runCurrent()
            uiState.value = (uiState.value as ThemeUiState.Success).copy(
                observationError = THEME_SETTINGS_OBSERVATION_ERROR_MESSAGE,
            )
            observer.retry()
            runCurrent()
            newFlow.emit(ThemeSettings(themeMode = AppThemeMode.MATERIAL_YOU, isFirstLaunchCompleted = true))
            runCurrent()
            // 古い世代から未完了設定が流れても上書き・巻き戻ししない
            oldFlow.emit(ThemeSettings(themeMode = AppThemeMode.HYPER_OS, isFirstLaunchCompleted = false))
            runCurrent()
            val finalState = uiState.value as ThemeUiState.Success
            assertEquals(AppThemeMode.MATERIAL_YOU, finalState.settings.themeMode)
            assertTrue(finalState.settings.isFirstLaunchCompleted)
        } finally {
            observerScope.cancel()
        }
    }

    @Test
    fun `監視FlowのCancellationExceptionは再送出されエラー状態へ落とさない`() = runTest(testDispatcher) {
        val store = ControllableThemeStore()
        store.edit {
            it[booleanPreferencesKey("is_first_launch_completed")] = true
            it[stringPreferencesKey("app_theme_mode")] = AppThemeMode.HYPER_OS.name
        }
        val repo = ThemeRepositoryImpl(ThemePreferencesDataSource(store))
        val uiState = MutableStateFlow<ThemeUiState>(ThemeUiState.Loading)
        val firstLaunchState = MutableStateFlow(FirstLaunchUiState())
        val observerScope = CoroutineScope(testDispatcher + SupervisorJob())
        try {
            val observer = MainThemeObserver(repo, observerScope, uiState, firstLaunchState)
            observer.start()
            runCurrent()
            assertEquals(1, store.subscriptionCount)
            assertEquals(AppThemeMode.HYPER_OS, (uiState.value as ThemeUiState.Success).settings.themeMode)

            store.emitError(CancellationException("cancelled"))
            runCurrent()
            val after = uiState.value as ThemeUiState.Success
            assertNull(after.observationError)
            assertFalse(after.isRetryingObservation)
            assertEquals(1, store.subscriptionCount)
            assertFalse(observer.isObservationActive)
        } finally {
            observerScope.cancel()
        }
    }
}
