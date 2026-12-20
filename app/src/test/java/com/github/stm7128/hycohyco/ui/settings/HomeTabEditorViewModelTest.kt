package com.github.stm7128.hycohyco.ui.settings

import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.domain.model.DarkThemeConfig
import com.github.stm7128.hycohyco.domain.model.HomeMode
import com.github.stm7128.hycohyco.domain.model.HomeTabLayout
import com.github.stm7128.hycohyco.domain.model.ThemeSettings
import com.github.stm7128.hycohyco.domain.repository.HomeTabLayoutConflictException
import com.github.stm7128.hycohyco.domain.repository.ThemeRepository
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HomeTabEditorViewModelTest {

    @Test
    fun `初期読込前は編集不可で読込失敗時は再読込で復帰できる`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val repo = FakeEditorThemeRepository()
            val pendingLoad = CompletableDeferred<Result<HomeTabLayout>>()
            repo.pendingLoad = pendingLoad
            val vm = HomeTabEditorViewModel(repo)

            vm.openEditor()
            assertTrue(vm.uiState.value.isVisible)
            assertTrue(vm.uiState.value.isLoading)
            assertFalse(vm.uiState.value.canEdit)
            assertFalse(vm.uiState.value.canSave)

            // 読込完了前の編集は無視される
            vm.moveUp(HomeMode.SHORTS)
            assertEquals(HomeTabLayout(), vm.uiState.value.draftLayout)

            // 失敗時はエラーを表示し、依然として編集・保存不可
            pendingLoad.complete(Result.failure(IOException("読込エラー")))
            assertFalse(vm.uiState.value.isLoading)
            assertNotNull(vm.uiState.value.loadError)
            assertFalse(vm.uiState.value.canEdit)
            assertFalse(vm.uiState.value.canSave)

            // 再読込成功で編集可能になる
            repo.pendingLoad = null
            val stored = HomeTabLayout.resolve(
                orderedModes = listOf(HomeMode.SHORTS, HomeMode.RECOMMEND, HomeMode.RANKING, HomeMode.FOLLOW),
                defaultHomeMode = HomeMode.SHORTS,
            )
            repo.storedLayout = stored
            vm.reload()
            assertTrue(vm.uiState.value.canEdit)
            assertEquals(stored, vm.uiState.value.draftLayout)
            assertNull(vm.uiState.value.loadError)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `下書き変更は破棄できリセット時は順序と全表示のみを戻し起動先を維持する`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val initial = HomeTabLayout.resolve(defaultHomeMode = HomeMode.RANKING)
            val repo = FakeEditorThemeRepository(initial)
            val vm = HomeTabEditorViewModel(repo)

            vm.openEditor()
            vm.setModeVisible(HomeMode.RANKING, false)
            assertEquals(HomeMode.RECOMMEND, vm.uiState.value.draftLayout.defaultHomeMode)
            assertNotNull(vm.uiState.value.startupChangeNotice)

            // 保存前に先頭を変更すると予告も更新される
            vm.moveMode(HomeMode.SHORTS, 0)
            assertEquals(HomeMode.SHORTS, vm.uiState.value.draftLayout.defaultHomeMode)
            assertTrue(vm.uiState.value.startupChangeNotice!!.contains(HomeMode.SHORTS.title))

            // 再表示すれば元の起動先が維持される
            vm.setModeVisible(HomeMode.RANKING, true)
            assertEquals(HomeMode.RANKING, vm.uiState.value.draftLayout.defaultHomeMode)
            assertNull(vm.uiState.value.startupChangeNotice)

            // 再度隠してから「初期状態に戻す」で順序と全表示が戻り元の起動先も維持される
            vm.setModeVisible(HomeMode.RANKING, false)
            vm.resetToDefault()
            assertEquals(HomeTabLayout.DEFAULT_ORDER, vm.uiState.value.draftLayout.orderedModes)
            assertTrue(vm.uiState.value.draftLayout.hiddenModes.isEmpty())
            assertEquals(HomeMode.RANKING, vm.uiState.value.draftLayout.defaultHomeMode)

            // キャンセルで未保存分を破棄（保存されない）
            vm.moveUp(HomeMode.SHORTS)
            vm.requestDismiss()
            assertFalse(vm.uiState.value.isVisible)
            assertEquals(initial, repo.storedLayout)
            assertEquals(0, repo.saveCallCount)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `保存中の連打と閉鎖を抑止し成功後は最新値で再編集を始める`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val initial = HomeTabLayout.resolve(defaultHomeMode = HomeMode.RANKING)
            val repo = FakeEditorThemeRepository(initial)
            val vm = HomeTabEditorViewModel(repo)

            vm.openEditor()
            vm.moveMode(HomeMode.FOLLOW, 0)

            val pendingSave = CompletableDeferred<Result<HomeTabLayout>>()
            repo.pendingSave = pendingSave
            vm.save()

            assertTrue(vm.uiState.value.isSaving)
            assertFalse(vm.uiState.value.canEdit)
            // 保存中の連打や閉鎖は抑止される
            vm.save()
            vm.requestDismiss()
            assertTrue(vm.uiState.value.isVisible)
            assertEquals(1, repo.saveCallCount)

            val savedLayout = vm.uiState.value.draftLayout
            repo.storedLayout = savedLayout
            pendingSave.complete(Result.success(savedLayout))

            assertFalse(vm.uiState.value.isVisible)
            assertFalse(vm.uiState.value.isSaving)

            // 別経路で変更された後に再度開くと古いキャッシュではなく最新値を読み込む
            val updatedElsewhere = savedLayout.moveMode(HomeMode.SHORTS, 0)
            repo.pendingSave = null
            repo.storedLayout = updatedElsewhere
            vm.openEditor()
            assertEquals(updatedElsewhere, vm.uiState.value.draftLayout)
            assertEquals(updatedElsewhere, vm.uiState.value.baseLayout)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `保存失敗時は下書きを維持し競合時は再読込を促す`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val initial = HomeTabLayout.resolve(defaultHomeMode = HomeMode.RANKING)
            val repo = FakeEditorThemeRepository(initial)
            val vm = HomeTabEditorViewModel(repo)

            vm.openEditor()
            vm.moveMode(HomeMode.SHORTS, 0)
            val editedDraft = vm.uiState.value.draftLayout

            // 通常の保存失敗：下書き維持して再試行できる
            repo.nextSaveError = IOException("書込失敗")
            vm.save()
            assertTrue(vm.uiState.value.isVisible)
            assertFalse(vm.uiState.value.isSaving)
            assertFalse(vm.uiState.value.isConflictError)
            assertNotNull(vm.uiState.value.saveError)
            assertEquals(editedDraft, vm.uiState.value.draftLayout)

            // 競合失敗：下書き維持しつつ競合フラグが立ち、再読込で最新値になる
            repo.nextSaveError = HomeTabLayoutConflictException()
            val newerRemote = initial.moveMode(HomeMode.FOLLOW, 0)
            repo.storedLayout = newerRemote
            vm.save()
            assertTrue(vm.uiState.value.isConflictError)
            assertEquals(editedDraft, vm.uiState.value.draftLayout)

            vm.reload()
            assertFalse(vm.uiState.value.isConflictError)
            assertNull(vm.uiState.value.saveError)
            assertEquals(newerRemote, vm.uiState.value.draftLayout)
        } finally {
            Dispatchers.resetMain()
        }
    }

    private class FakeEditorThemeRepository(
        var storedLayout: HomeTabLayout = HomeTabLayout(),
    ) : ThemeRepository {
        private val flow = MutableStateFlow(ThemeSettings())
        override val themeSettings: Flow<ThemeSettings> = flow
        override val themeSettingsStrict: Flow<ThemeSettings> = flow
        override val homeTabLayout: Flow<HomeTabLayout> = flow.map { it.homeTabLayout }

        var pendingLoad: CompletableDeferred<Result<HomeTabLayout>>? = null
        var pendingSave: CompletableDeferred<Result<HomeTabLayout>>? = null
        var nextSaveError: Throwable? = null
        var saveCallCount = 0

        override suspend fun setThemeMode(mode: AppThemeMode) = Unit
        override suspend fun setDarkThemeConfig(config: DarkThemeConfig) = Unit
        override suspend fun setDynamicColor(enabled: Boolean) = Unit
        override suspend fun setAmoledBlack(enabled: Boolean) = Unit
        override suspend fun setBlurEnabled(enabled: Boolean) = Unit
        override suspend fun completeFirstLaunch(themeMode: AppThemeMode): Result<Unit> = Result.success(Unit)
        override suspend fun setDefaultHomeMode(mode: HomeMode) = Unit

        override suspend fun loadHomeTabLayout(): Result<HomeTabLayout> {
            return pendingLoad?.await() ?: Result.success(storedLayout)
        }

        override suspend fun saveHomeTabLayout(
            layout: HomeTabLayout,
            expectedBaseLayout: HomeTabLayout?,
        ): Result<HomeTabLayout> {
            saveCallCount++
            pendingSave?.let { return it.await() }
            nextSaveError?.let { error ->
                nextSaveError = null
                return Result.failure(error)
            }
            storedLayout = layout
            return Result.success(layout)
        }
    }
}
