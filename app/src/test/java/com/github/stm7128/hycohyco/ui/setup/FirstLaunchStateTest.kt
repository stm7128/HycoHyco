package com.github.stm7128.hycohyco.ui.setup

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.github.stm7128.hycohyco.data.local.ThemePreferencesDataSource
import com.github.stm7128.hycohyco.data.repository.ThemeRepositoryImpl
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.domain.model.HomeMode
import com.github.stm7128.hycohyco.domain.model.HomeTabLayout
import com.github.stm7128.hycohyco.domain.model.ThemeSettings
import com.github.stm7128.hycohyco.domain.repository.ThemeRepository
import com.github.stm7128.hycohyco.ui.FIRST_LAUNCH_CONFIRM_ERROR_MESSAGE
import com.github.stm7128.hycohyco.ui.FIRST_LAUNCH_SAVE_ERROR_MESSAGE
import com.github.stm7128.hycohyco.ui.MainViewModel
import com.github.stm7128.hycohyco.ui.THEME_SETTINGS_LOAD_ERROR_MESSAGE
import com.github.stm7128.hycohyco.ui.ThemeUiState
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FirstLaunchStateTest {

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
    fun `完了済みユーザーは初回画面を通過し通常テーマ設定変更は維持される`() = runTest(testDispatcher) {
        val store = ControllableStore()
        store.edit {
            it[booleanPreferencesKey("is_first_launch_completed")] = true
            it[stringPreferencesKey("app_theme_mode")] = AppThemeMode.MATERIAL_YOU.name
        }
        val repo = ThemeRepositoryImpl(ThemePreferencesDataSource(store))
        val vm = MainViewModel(repo)
        advanceUntilIdle()

        val state = vm.uiState.value as ThemeUiState.Success
        assertTrue(state.settings.isFirstLaunchCompleted)
        assertEquals(AppThemeMode.MATERIAL_YOU, state.settings.themeMode)

        // 初回専用 API は完了済みユーザーに影響しない
        vm.selectFirstLaunchThemeMode(AppThemeMode.HYPER_OS)
        vm.confirmFirstLaunch()
        advanceUntilIdle()
        assertEquals(AppThemeMode.MATERIAL_YOU, (vm.uiState.value as ThemeUiState.Success).settings.themeMode)

        // 通常の設定画面からの即時保存はそのまま動作する
        vm.setThemeMode(AppThemeMode.HYPER_OS)
        advanceUntilIdle()
        assertEquals(AppThemeMode.HYPER_OS, (vm.uiState.value as ThemeUiState.Success).settings.themeMode)
    }

    @Test
    fun `キー欠落とfalseは初回扱いになり初回読込IOExceptionはLoadErrorと再試行で扱う`() = runTest(testDispatcher) {
        val store = ControllableStore()
        val repo = ThemeRepositoryImpl(ThemePreferencesDataSource(store))
        store.nextReadError = IOException("secret/path denied")

        val vm = MainViewModel(repo)
        advanceUntilIdle()

        val error = vm.uiState.value as ThemeUiState.LoadError
        assertEquals(THEME_SETTINGS_LOAD_ERROR_MESSAGE, error.message)
        assertFalse(error.message.contains("secret/path"))
        assertEquals(0, store.writeCount)

        // 再試行成功でキー欠落（未設定）として初回画面へ遷移する
        vm.retryThemeObservation()
        advanceUntilIdle()
        val success = vm.uiState.value as ThemeUiState.Success
        assertFalse(success.settings.isFirstLaunchCompleted)
        assertEquals(AppThemeMode.HYPER_OS, success.settings.themeMode)

        // 正常取得後の読込エラーでは直近の画面状態を維持する
        store.emitError(IOException("later read error"))
        advanceUntilIdle()
        assertTrue(vm.uiState.value is ThemeUiState.Success)
    }

    @Test
    fun `テーマ連続選択直後の開始でも最後の草稿が保存され保存失敗時は選択維持と再試行が可能`() = runTest(testDispatcher) {
        val store = ControllableStore()
        val customLayout = HomeTabLayout.resolve(
            orderedModes = listOf(HomeMode.FOLLOW, HomeMode.SHORTS, HomeMode.RECOMMEND, HomeMode.RANKING),
            hiddenModes = setOf(HomeMode.RANKING),
            defaultHomeMode = HomeMode.FOLLOW,
        )
        val repo = ThemeRepositoryImpl(ThemePreferencesDataSource(store))
        repo.saveHomeTabLayout(customLayout)
        val writesBefore = store.writeCount

        val vm = MainViewModel(repo)
        advanceUntilIdle()

        // 連続切替しても永続ストアには書き込まずローカル草稿だけ更新する
        vm.selectFirstLaunchThemeMode(AppThemeMode.MATERIAL_YOU)
        vm.selectFirstLaunchThemeMode(AppThemeMode.HYPER_OS)
        vm.selectFirstLaunchThemeMode(AppThemeMode.MATERIAL_YOU)
        advanceUntilIdle()
        assertEquals(writesBefore, store.writeCount)
        assertEquals(AppThemeMode.MATERIAL_YOU, vm.firstLaunchState.value.draftThemeMode)

        // 書込失敗時は未完了のまま選択草稿を保持しエラーメッセージを出す
        store.failWrite = IOException("disk full")
        vm.confirmFirstLaunch()
        advanceUntilIdle()
        assertFalse((vm.uiState.value as ThemeUiState.Success).settings.isFirstLaunchCompleted)
        assertEquals(AppThemeMode.MATERIAL_YOU, vm.firstLaunchState.value.draftThemeMode)
        assertEquals(FIRST_LAUNCH_SAVE_ERROR_MESSAGE, vm.firstLaunchState.value.saveError)
        assertFalse(vm.firstLaunchState.value.isSaving)

        // 再試行成功で単一 edit によりテーマと完了フラグを保存し、ホーム配置を保持する
        store.failWrite = null
        vm.confirmFirstLaunch()
        advanceUntilIdle()
        assertEquals(writesBefore + 1, store.writeCount)
        val completed = (vm.uiState.value as ThemeUiState.Success).settings
        assertTrue(completed.isFirstLaunchCompleted)
        assertEquals(AppThemeMode.MATERIAL_YOU, completed.themeMode)
        assertEquals(customLayout, completed.homeTabLayout)
        assertNull(vm.firstLaunchState.value.draftThemeMode)
        assertNull(vm.firstLaunchState.value.saveError)
    }

    @Test
    fun `保存中の連打は抑止され永続値到着までは完了遷移しない`() = runTest(testDispatcher) {
        val gate = CompletableDeferred<Result<Unit>>()
        val fakeRepo = DelayedCompletionRepository(gate)
        val vm = MainViewModel(fakeRepo)
        advanceUntilIdle()

        vm.selectFirstLaunchThemeMode(AppThemeMode.MATERIAL_YOU)
        vm.confirmFirstLaunch()
        vm.confirmFirstLaunch()
        advanceUntilIdle()
        assertEquals(1, fakeRepo.completeCallCount)
        assertTrue(vm.firstLaunchState.value.isSaving)
        assertFalse((vm.uiState.value as ThemeUiState.Success).settings.isFirstLaunchCompleted)

        // completeFirstLaunch が success を返しても監視 Flow に true が流れるまでは遷移しない
        gate.complete(Result.success(Unit))
        advanceUntilIdle()
        assertFalse((vm.uiState.value as ThemeUiState.Success).settings.isFirstLaunchCompleted)
        assertTrue(vm.firstLaunchState.value.isSaving)

        // 永続値が Flow から届いたタイミングで初めて完了遷移する
        fakeRepo.emitCompleted(AppThemeMode.MATERIAL_YOU)
        advanceUntilIdle()
        val state = (vm.uiState.value as ThemeUiState.Success).settings
        assertTrue(state.isFirstLaunchCompleted)
        assertEquals(AppThemeMode.MATERIAL_YOU, state.themeMode)
        assertFalse(vm.firstLaunchState.value.isSaving)
    }

    @Test
    fun `保存成功後に監視の自動復旧も上限到達で失敗した場合は再試行可能な確認エラーを返す`() = runTest(testDispatcher) {
        val store = ControllableStore()
        val repo = ThemeRepositoryImpl(ThemePreferencesDataSource(store))
        val vm = MainViewModel(repo)
        advanceUntilIdle()

        // 正常取得後に再読込もすべて失敗する状態へ切り替え、自動復旧上限に到達させる
        store.alwaysFailRead = IOException("re-read failed")
        store.emitError(IOException("transient io"))
        advanceUntilIdle()
        val success = vm.uiState.value as ThemeUiState.Success
        assertTrue(success.observationError != null)

        // 保存成功後の復旧再読込も失敗した場合は確認エラーを表示し草稿を保持する
        vm.selectFirstLaunchThemeMode(AppThemeMode.MATERIAL_YOU)
        vm.confirmFirstLaunch()
        advanceUntilIdle()
        assertFalse((vm.uiState.value as ThemeUiState.Success).settings.isFirstLaunchCompleted)
        assertFalse(vm.firstLaunchState.value.isSaving)
        assertEquals(FIRST_LAUNCH_CONFIRM_ERROR_MESSAGE, vm.firstLaunchState.value.saveError)
        assertEquals(AppThemeMode.MATERIAL_YOU, vm.firstLaunchState.value.draftThemeMode)
    }

    private class ControllableStore : DataStore<Preferences> {
        private val mutex = Mutex()
        private val current = MutableStateFlow(emptyPreferences())
        private val events = MutableSharedFlow<Result<Preferences>>(extraBufferCapacity = 8)
        var writeCount = 0
        var nextReadError: Throwable? = null
        var alwaysFailRead: Throwable? = null
        var failWrite: Throwable? = null

        override val data: Flow<Preferences> = flow {
            alwaysFailRead?.let { throw it }
            nextReadError?.let {
                nextReadError = null
                throw it
            }
            emit(current.value)
            events.collect { emit(it.getOrThrow()) }
        }

        suspend fun emitError(error: Throwable) {
            events.emit(Result.failure(error))
        }

        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
            return mutex.withLock {
                failWrite?.let { throw it }
                writeCount++
                val updated = transform(current.value)
                current.value = updated
                events.emit(Result.success(updated))
                updated
            }
        }
    }

    private class DelayedCompletionRepository(
        private val gate: CompletableDeferred<Result<Unit>>,
    ) : ThemeRepository {
        private val flow = MutableStateFlow(ThemeSettings(isFirstLaunchCompleted = false))
        var completeCallCount = 0
        override val themeSettings: Flow<ThemeSettings> = flow
        override val themeSettingsStrict: Flow<ThemeSettings> = flow
        override val homeTabLayout: Flow<HomeTabLayout> = flow.map { it.homeTabLayout }
        override suspend fun setThemeMode(mode: AppThemeMode) = Unit
        override suspend fun setDarkThemeConfig(config: com.github.stm7128.hycohyco.domain.model.DarkThemeConfig) = Unit
        override suspend fun setDynamicColor(enabled: Boolean) = Unit
        override suspend fun setAmoledBlack(enabled: Boolean) = Unit
        override suspend fun setBlurEnabled(enabled: Boolean) = Unit
        override suspend fun setDefaultHomeMode(mode: HomeMode) = Unit
        override suspend fun loadHomeTabLayout(): Result<HomeTabLayout> = Result.success(flow.value.homeTabLayout)
        override suspend fun saveHomeTabLayout(layout: HomeTabLayout, expectedBaseLayout: HomeTabLayout?) =
            Result.success(layout)

        override suspend fun completeFirstLaunch(themeMode: AppThemeMode): Result<Unit> {
            completeCallCount++
            return gate.await()
        }

        fun emitCompleted(themeMode: AppThemeMode) {
            flow.value = flow.value.copy(themeMode = themeMode, isFirstLaunchCompleted = true)
        }
    }
}
