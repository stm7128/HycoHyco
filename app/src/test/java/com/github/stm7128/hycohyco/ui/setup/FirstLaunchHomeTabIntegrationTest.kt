package com.github.stm7128.hycohyco.ui.setup

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.github.stm7128.hycohyco.data.local.ThemePreferencesDataSource
import com.github.stm7128.hycohyco.data.repository.ThemeRepositoryImpl
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.domain.model.HomeMode
import com.github.stm7128.hycohyco.domain.model.HomeTabLayout
import com.github.stm7128.hycohyco.ui.MainViewModel
import com.github.stm7128.hycohyco.ui.ThemeUiState
import com.github.stm7128.hycohyco.ui.settings.HomeTabEditorViewModel
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FirstLaunchHomeTabIntegrationTest {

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
    fun `初回完了前のタブ配置保存は維持されテーマ確定で上書きされない`() = runTest(testDispatcher) {
        val store = SimpleStore()
        val repo = ThemeRepositoryImpl(ThemePreferencesDataSource(store))
        val mainVm = MainViewModel(repo)
        val editorVm = HomeTabEditorViewModel(repo)
        advanceUntilIdle()

        // 既存の未完了状態を確認
        assertFalse((mainVm.uiState.value as ThemeUiState.Success).settings.isFirstLaunchCompleted)

        // ホームタブ編集で並べ替え＋非表示にして保存（初回完了は false のまま）
        editorVm.openEditor()
        advanceUntilIdle()
        editorVm.moveUp(HomeMode.FOLLOW)
        editorVm.moveUp(HomeMode.FOLLOW) // FOLLOW が先頭
        editorVm.setModeVisible(HomeMode.RANKING, false)
        editorVm.save()
        advanceUntilIdle()

        assertFalse(editorVm.uiState.value.isVisible)
        val savedBeforeConfirm = repo.loadHomeTabLayout().getOrThrow()
        assertEquals(HomeMode.FOLLOW, savedBeforeConfirm.orderedModes.first())
        assertTrue(HomeMode.RANKING in savedBeforeConfirm.hiddenModes)
        assertFalse((mainVm.uiState.value as ThemeUiState.Success).settings.isFirstLaunchCompleted)

        // テーマを選んで初回完了しても、先に保存したタブ配置は保持される
        mainVm.selectFirstLaunchThemeMode(AppThemeMode.MATERIAL_YOU)
        mainVm.confirmFirstLaunch()
        advanceUntilIdle()

        val completed = (mainVm.uiState.value as ThemeUiState.Success).settings
        assertTrue(completed.isFirstLaunchCompleted)
        assertEquals(AppThemeMode.MATERIAL_YOU, completed.themeMode)
        assertEquals(savedBeforeConfirm, completed.homeTabLayout)
    }

    @Test
    fun `編集キャンセルは下書きを破棄し編集読込失敗時でも初回完了できる`() = runTest(testDispatcher) {
        val store = SimpleStore()
        val repo = ThemeRepositoryImpl(ThemePreferencesDataSource(store))
        val initialLayout = HomeTabLayout.resolve(
            orderedModes = listOf(HomeMode.SHORTS, HomeMode.RECOMMEND, HomeMode.FOLLOW, HomeMode.RANKING),
            hiddenModes = emptySet(),
            defaultHomeMode = HomeMode.SHORTS,
        )
        repo.saveHomeTabLayout(initialLayout)

        val mainVm = MainViewModel(repo)
        val editorVm = HomeTabEditorViewModel(repo)
        advanceUntilIdle()

        // 下書き変更後にキャンセル -> 保存済み配置は不変
        editorVm.openEditor()
        advanceUntilIdle()
        editorVm.moveDown(HomeMode.SHORTS)
        editorVm.requestDismiss()
        assertEquals(initialLayout, repo.loadHomeTabLayout().getOrThrow())

        // 読込失敗しても閉じて初回完了でき、配置も壊さない
        store.failNextRead = IOException("editor read error")
        editorVm.openEditor()
        advanceUntilIdle()
        assertFalse(editorVm.uiState.value.isLayoutReady)
        editorVm.forceResetOnDispose()
        assertFalse(editorVm.uiState.value.isVisible)

        mainVm.confirmFirstLaunch()
        advanceUntilIdle()
        assertTrue((mainVm.uiState.value as ThemeUiState.Success).settings.isFirstLaunchCompleted)
        assertEquals(initialLayout, repo.loadHomeTabLayout().getOrThrow())
    }

    private class SimpleStore : DataStore<Preferences> {
        private val mutex = Mutex()
        private val state = MutableStateFlow(emptyPreferences())
        var failNextRead: Throwable? = null

        override val data: Flow<Preferences> = flow {
            failNextRead?.let {
                failNextRead = null
                throw it
            }
            state.collect { emit(it) }
        }

        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
            return mutex.withLock {
                val updated = transform(state.value)
                state.value = updated
                updated
            }
        }
    }
}
