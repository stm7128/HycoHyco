package com.github.stm7128.hycohyco.ui.home

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.github.stm7128.hycohyco.data.local.ThemePreferencesDataSource
import com.github.stm7128.hycohyco.data.repository.ThemeRepositoryImpl
import com.github.stm7128.hycohyco.domain.model.HomeMode
import com.github.stm7128.hycohyco.domain.model.HomeTabLayout
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 実際の [ThemePreferencesDataSource] と [ThemeRepositoryImpl] を経由した
 * M72-F1 ホームタブ設定監視の失敗・維持・再試行・競合防止回帰テスト。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeTabLayoutObservationTest {

    @Test
    fun `初回DataStore読込IOExceptionから再試行成功後にカスタム配置復元と追加変更反映ができる`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val customLayout = HomeTabLayout.resolve(
            orderedModes = listOf(HomeMode.SHORTS, HomeMode.RECOMMEND, HomeMode.FOLLOW, HomeMode.RANKING),
            hiddenModes = setOf(HomeMode.RANKING),
            defaultHomeMode = HomeMode.SHORTS,
        )
        val store = ControllablePreferencesDataStore()
        val repo = ThemeRepositoryImpl(ThemePreferencesDataSource(store))
        assertTrue(repo.saveHomeTabLayout(customLayout).isSuccess)
        val writesBeforeObserve = store.writeCount

        // 初回購読時に IOException を注入
        store.nextEmissionError = IOException("secret/path/disk.pb denied")
        val authRepo = FakeHomeAuthRepository()
        val videoRepo = FakeHomeVideoRepository()
        val vm = HomeViewModel(
            videoRepository = videoRepo,
            authRepository = authRepo,
            cloudLibraryRepository = FakeHomeCloudLibraryRepository(),
            themeRepository = repo,
            accountSessionTracker = AccountSessionTracker(authRepo, scope),
            requestScope = scope,
        )

        // 既定配置で利用可能・固定エラー文言（生例外メッセージ非露出）・書込ゼロ
        assertTrue(vm.tabsUiState.value.isLayoutReady)
        assertEquals(HomeTabLayout.DEFAULT_ORDER, vm.tabsUiState.value.visibleModes)
        assertEquals(HomeMode.RANKING, vm.tabsUiState.value.selectedMode)
        assertEquals(HOME_TAB_LAYOUT_LOAD_ERROR_MESSAGE, vm.tabsUiState.value.layoutError)
        assertFalse(vm.tabsUiState.value.layoutError!!.contains("secret/path"))
        assertEquals(writesBeforeObserve, store.writeCount)

        // 再試行成功：手動選択していないため保存済み起動先 SHORTS が復元される
        vm.retryTabLayoutObservation()
        assertNull(vm.tabsUiState.value.layoutError)
        assertFalse(vm.tabsUiState.value.isLayoutRetrying)
        assertEquals(customLayout.visibleModes, vm.tabsUiState.value.visibleModes)
        assertEquals(HomeMode.SHORTS, vm.tabsUiState.value.selectedMode)
        assertEquals(1, videoRepo.shortsCalls)

        // 再試行成功後も継続監視が生きていること（追加設定変更が反映される）
        val updatedLayout = HomeTabLayout.resolve(
            orderedModes = listOf(HomeMode.RECOMMEND, HomeMode.FOLLOW, HomeMode.SHORTS, HomeMode.RANKING),
            hiddenModes = setOf(HomeMode.SHORTS, HomeMode.RANKING),
            defaultHomeMode = HomeMode.RECOMMEND,
        )
        assertTrue(repo.saveHomeTabLayout(updatedLayout, expectedBaseLayout = customLayout).isSuccess)
        assertEquals(updatedLayout.visibleModes, vm.tabsUiState.value.visibleModes)
        assertEquals(HomeMode.RECOMMEND, vm.tabsUiState.value.selectedMode)
        assertEquals(1, videoRepo.recommendCalls)
    }

    @Test
    fun `正常取得後のIOExceptionでは最後に成功した配置と選択タブを維持し再試行後も変化を追従する`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val savedLayout = HomeTabLayout.resolve(
            orderedModes = listOf(HomeMode.FOLLOW, HomeMode.SHORTS, HomeMode.RECOMMEND, HomeMode.RANKING),
            hiddenModes = setOf(HomeMode.RANKING),
            defaultHomeMode = HomeMode.SHORTS,
        )
        val store = ControllablePreferencesDataStore()
        val repo = ThemeRepositoryImpl(ThemePreferencesDataSource(store))
        assertTrue(repo.saveHomeTabLayout(savedLayout).isSuccess)
        val writesBeforeObserve = store.writeCount

        val authRepo = FakeHomeAuthRepository()
        val videoRepo = FakeHomeVideoRepository()
        val vm = HomeViewModel(
            videoRepository = videoRepo,
            authRepository = authRepo,
            cloudLibraryRepository = FakeHomeCloudLibraryRepository(),
            themeRepository = repo,
            accountSessionTracker = AccountSessionTracker(authRepo, scope),
            requestScope = scope,
        )

        assertEquals(savedLayout.visibleModes, vm.tabsUiState.value.visibleModes)
        assertEquals(HomeMode.SHORTS, vm.tabsUiState.value.selectedMode)
        assertNull(vm.tabsUiState.value.layoutError)

        // 正常取得後に IOException を注入
        store.emitError(IOException("storage unmounted"))
        assertEquals(HOME_TAB_LAYOUT_LOAD_ERROR_MESSAGE, vm.tabsUiState.value.layoutError)
        // 既定配置へ戻らず最後に成功した配置と選択タブを維持し、書込もしない
        assertEquals(savedLayout.visibleModes, vm.tabsUiState.value.visibleModes)
        assertEquals(HomeMode.SHORTS, vm.tabsUiState.value.selectedMode)
        assertEquals(1, videoRepo.shortsCalls)
        assertEquals(writesBeforeObserve, store.writeCount)

        // 再試行成功後も選択タブ維持・再取得なし
        vm.retryTabLayoutObservation()
        assertNull(vm.tabsUiState.value.layoutError)
        assertEquals(savedLayout.visibleModes, vm.tabsUiState.value.visibleModes)
        assertEquals(HomeMode.SHORTS, vm.tabsUiState.value.selectedMode)
        assertEquals(1, videoRepo.shortsCalls)
    }

    @Test
    fun `初回失敗フォールバック中に手動選択したタブは再試行成功後に表示中なら維持し非表示なら起動先へ移る`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))

        // ケース1: 手動選択 RECOMMEND が保存済み配置に表示されている → 維持する
        val store1 = ControllablePreferencesDataStore()
        val repo1 = ThemeRepositoryImpl(ThemePreferencesDataSource(store1))
        val layoutWithRec = HomeTabLayout.resolve(
            orderedModes = listOf(HomeMode.SHORTS, HomeMode.RECOMMEND, HomeMode.FOLLOW, HomeMode.RANKING),
            hiddenModes = setOf(HomeMode.RANKING),
            defaultHomeMode = HomeMode.SHORTS,
        )
        repo1.saveHomeTabLayout(layoutWithRec)
        store1.nextEmissionError = IOException("io1")
        val auth1 = FakeHomeAuthRepository()
        val vm1 = HomeViewModel(
            videoRepository = FakeHomeVideoRepository(),
            authRepository = auth1,
            cloudLibraryRepository = FakeHomeCloudLibraryRepository(),
            themeRepository = repo1,
            accountSessionTracker = AccountSessionTracker(auth1, scope),
            requestScope = scope,
        )
        vm1.selectHomeMode(HomeMode.RECOMMEND)
        assertEquals(HomeMode.RECOMMEND, vm1.tabsUiState.value.selectedMode)
        vm1.retryTabLayoutObservation()
        assertEquals(HomeMode.RECOMMEND, vm1.tabsUiState.value.selectedMode)
        assertNull(vm1.tabsUiState.value.layoutError)

        // ケース2: 手動選択 RECOMMEND が保存済み配置では非表示 → 有効な起動先 SHORTS へ移る
        val store2 = ControllablePreferencesDataStore()
        val repo2 = ThemeRepositoryImpl(ThemePreferencesDataSource(store2))
        val layoutWithoutRec = HomeTabLayout.resolve(
            orderedModes = listOf(HomeMode.SHORTS, HomeMode.FOLLOW, HomeMode.RECOMMEND, HomeMode.RANKING),
            hiddenModes = setOf(HomeMode.RECOMMEND, HomeMode.RANKING),
            defaultHomeMode = HomeMode.SHORTS,
        )
        repo2.saveHomeTabLayout(layoutWithoutRec)
        store2.nextEmissionError = IOException("io2")
        val auth2 = FakeHomeAuthRepository()
        val vm2 = HomeViewModel(
            videoRepository = FakeHomeVideoRepository(),
            authRepository = auth2,
            cloudLibraryRepository = FakeHomeCloudLibraryRepository(),
            themeRepository = repo2,
            accountSessionTracker = AccountSessionTracker(auth2, scope),
            requestScope = scope,
        )
        vm2.selectHomeMode(HomeMode.RECOMMEND)
        vm2.retryTabLayoutObservation()
        assertEquals(HomeMode.SHORTS, vm2.tabsUiState.value.selectedMode)
        assertNull(vm2.tabsUiState.value.layoutError)
    }

    @Test
    fun `再試行連打時は多重購読を防ぎCancellationExceptionは握りつぶさない`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val store = ControllablePreferencesDataStore()
        val repo = ThemeRepositoryImpl(ThemePreferencesDataSource(store))
        val gate = CompletableDeferred<Unit>()
        store.nextEmissionError = IOException("first failure")
        val authRepo = FakeHomeAuthRepository()
        val vm = HomeViewModel(
            videoRepository = FakeHomeVideoRepository(),
            authRepository = authRepo,
            cloudLibraryRepository = FakeHomeCloudLibraryRepository(),
            themeRepository = repo,
            accountSessionTracker = AccountSessionTracker(authRepo, scope),
            requestScope = scope,
        )
        assertEquals(1, store.subscriptionCount)

        // 再試行を待機状態にして連打しても購読回数は1回だけ増える
        store.pendingFirstRead = gate
        vm.retryTabLayoutObservation()
        assertTrue(vm.tabsUiState.value.isLayoutRetrying)
        vm.retryTabLayoutObservation()
        vm.retryTabLayoutObservation()
        assertEquals(2, store.subscriptionCount)

        gate.complete(Unit)
        assertFalse(vm.tabsUiState.value.isLayoutRetrying)
        assertNull(vm.tabsUiState.value.layoutError)
        // エラー無しの正常監視中の再試行呼出は無視される
        vm.retryTabLayoutObservation()
        assertEquals(2, store.subscriptionCount)

        // CancellationException が送出された場合も再送出されること
        val cancelStore = ControllablePreferencesDataStore()
        cancelStore.nextEmissionError = CancellationException("cancelled")
        val cancelRepo = ThemeRepositoryImpl(ThemePreferencesDataSource(cancelStore))
        val cancelVm = HomeViewModel(
            videoRepository = FakeHomeVideoRepository(),
            authRepository = FakeHomeAuthRepository(),
            cloudLibraryRepository = FakeHomeCloudLibraryRepository(),
            themeRepository = cancelRepo,
            accountSessionTracker = AccountSessionTracker(FakeHomeAuthRepository(), scope),
            requestScope = scope,
        )
        assertFalse(cancelVm.tabsUiState.value.isLayoutReady)
        assertNull(cancelVm.tabsUiState.value.layoutError)
    }

    private class ControllablePreferencesDataStore : DataStore<Preferences> {
        private val mutex = Mutex()
        private val current = MutableStateFlow(emptyPreferences())
        private val events = MutableSharedFlow<Result<Preferences>>(extraBufferCapacity = 8)
        var writeCount = 0
        var subscriptionCount = 0
        var nextEmissionError: Throwable? = null
        var pendingFirstRead: CompletableDeferred<Unit>? = null

        override val data: Flow<Preferences> = flow {
            subscriptionCount++
            pendingFirstRead?.await()
            val firstError = nextEmissionError
            if (firstError != null) {
                nextEmissionError = null
                throw firstError
            }
            emit(current.value)
            events.collect { result ->
                emit(result.getOrThrow())
            }
        }

        suspend fun emitError(error: Throwable) {
            events.emit(Result.failure(error))
        }

        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
            return mutex.withLock {
                writeCount++
                val updated = transform(current.value)
                current.value = updated
                events.emit(Result.success(updated))
                updated
            }
        }
    }
}
