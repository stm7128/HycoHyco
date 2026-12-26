package com.github.stm7128.hycohyco.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.github.stm7128.hycohyco.data.repository.ThemeRepositoryImpl
import com.github.stm7128.hycohyco.domain.model.HomeMode
import com.github.stm7128.hycohyco.domain.model.HomeTabLayout
import com.github.stm7128.hycohyco.domain.repository.HomeTabLayoutConflictException
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ThemePreferencesDataSourceTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `一時ファイルDataStoreで旧設定維持と保存後の再読み込みが正しく動く`() = runBlocking<Unit> {
        val file = File(tempFolder.root, "legacy_reopen.preferences_pb")
        val job1 = SupervisorJob()
        val scope1 = CoroutineScope(Dispatchers.IO + job1)
        try {
            val store1 = PreferenceDataStoreFactory.create(scope = scope1) { file }
            val repo1 = ThemeRepositoryImpl(ThemePreferencesDataSource(store1))
            val initial = repo1.themeSettings.first().homeTabLayout
            assertEquals(HomeTabLayout.DEFAULT_ORDER, initial.orderedModes)
            assertTrue(initial.hiddenModes.isEmpty())
            assertEquals(HomeMode.RANKING, initial.defaultHomeMode)

            // 旧バージョン相当で default_home_mode だけを書き込む
            store1.edit { it[stringPreferencesKey("default_home_mode")] = HomeMode.FOLLOW.name }
        } finally {
            job1.cancelAndJoin()
        }

        // 別スコープで開き直しても既定順・全表示・FOLLOW が維持される
        val job2 = SupervisorJob()
        val scope2 = CoroutineScope(Dispatchers.IO + job2)
        try {
            val store2 = PreferenceDataStoreFactory.create(scope = scope2) { file }
            val repo2 = ThemeRepositoryImpl(ThemePreferencesDataSource(store2))
            val reopened = repo2.themeSettings.first().homeTabLayout
            assertEquals(HomeTabLayout.DEFAULT_ORDER, reopened.orderedModes)
            assertTrue(reopened.hiddenModes.isEmpty())
            assertEquals(HomeMode.FOLLOW, reopened.defaultHomeMode)
        } finally {
            job2.cancelAndJoin()
        }
    }

    @Test
    fun `一括保存と競合検出と起動タブ再検証が単一editで正しく動作する`() = runBlocking<Unit> {
        val repository = ThemeRepositoryImpl(ThemePreferencesDataSource(InMemoryPreferencesDataStore()))

        val base = repository.loadHomeTabLayout().getOrThrow()
        val updated = HomeTabLayout.resolve(
            orderedModes = listOf(HomeMode.SHORTS, HomeMode.FOLLOW, HomeMode.RECOMMEND, HomeMode.RANKING),
            hiddenModes = setOf(HomeMode.RANKING),
            defaultHomeMode = HomeMode.RANKING, // 非表示のため表示先頭 SHORTS に補正される
        )
        val saved = repository.saveHomeTabLayout(updated, expectedBaseLayout = base).getOrThrow()
        assertEquals(HomeMode.SHORTS, saved.defaultHomeMode)
        assertEquals(saved, repository.themeSettings.first().homeTabLayout)

        // 同じ古い base で保存しようとすると競合として拒否され既存値を保持する
        val staleEdit = saved.moveUp(HomeMode.RECOMMEND)
        val conflictResult = repository.saveHomeTabLayout(staleEdit, expectedBaseLayout = base)
        assertTrue(conflictResult.exceptionOrNull() is HomeTabLayoutConflictException)
        assertEquals(saved, repository.loadHomeTabLayout().getOrThrow())

        // setDefaultHomeMode でも非表示タブは現在の配置に合わせて表示先頭へ補正される
        repository.setDefaultHomeMode(HomeMode.RANKING)
        assertEquals(HomeMode.SHORTS, repository.loadHomeTabLayout().getOrThrow().defaultHomeMode)
        repository.setDefaultHomeMode(HomeMode.FOLLOW)
        assertEquals(HomeMode.FOLLOW, repository.loadHomeTabLayout().getOrThrow().defaultHomeMode)
    }

    @Test
    fun `読込失敗時は暫定値保存を防ぎ書込失敗はResultで返し取消は再送出する`() = runBlocking<Unit> {
        val realStore = InMemoryPreferencesDataStore()
        val existingLayout = HomeTabLayout.resolve(
            orderedModes = listOf(HomeMode.FOLLOW, HomeMode.SHORTS, HomeMode.RECOMMEND, HomeMode.RANKING),
            hiddenModes = setOf(HomeMode.RANKING),
            defaultHomeMode = HomeMode.FOLLOW,
        )
        val realRepository = ThemeRepositoryImpl(ThemePreferencesDataSource(realStore))
        assertTrue(realRepository.saveHomeTabLayout(existingLayout).isSuccess)

        val faultStore = FaultInjectingDataStore(realStore)
        val faultRepository = ThemeRepositoryImpl(ThemePreferencesDataSource(faultStore))

        // 読込 IOException 時：themeSettings は既存契約どおり既定値へフォールバックし、
        // homeTabLayout と loadHomeTabLayout は IOException をそのまま通知する
        faultStore.failRead = IOException("disk read error")
        val transientDefault = faultRepository.themeSettings.first().homeTabLayout
        assertEquals(HomeTabLayout(), transientDefault)
        val layoutFlowError = runCatching { faultRepository.homeTabLayout.first() }.exceptionOrNull()
        assertTrue(layoutFlowError is IOException)
        assertTrue(faultRepository.loadHomeTabLayout().isFailure)

        faultStore.failRead = null
        val saveFromStaleTransient = faultRepository.saveHomeTabLayout(
            layout = HomeTabLayout(defaultHomeMode = HomeMode.RECOMMEND),
            expectedBaseLayout = transientDefault,
        )
        assertTrue(saveFromStaleTransient.exceptionOrNull() is HomeTabLayoutConflictException)
        assertEquals(existingLayout, realRepository.loadHomeTabLayout().getOrThrow())

        // 書込 IOException 時：Result.failure を返し元の値を保つ
        faultStore.failWrite = IOException("disk write error")
        val writeFailure = faultRepository.saveHomeTabLayout(
            layout = existingLayout.moveDown(HomeMode.FOLLOW),
            expectedBaseLayout = existingLayout,
        )
        assertTrue(writeFailure.exceptionOrNull() is IOException)
        assertEquals(existingLayout, realRepository.loadHomeTabLayout().getOrThrow())

        // CancellationException は握り潰さず再送出する
        faultStore.failWrite = CancellationException("cancelled")
        var cancelled = false
        try {
            faultRepository.saveHomeTabLayout(
                layout = existingLayout.moveDown(HomeMode.FOLLOW),
                expectedBaseLayout = existingLayout,
            )
        } catch (_: CancellationException) {
            cancelled = true
        }
        assertTrue(cancelled)
    }

    @Test
    fun `homeTabLayoutはIOExceptionを伝播しつつthemeSettingsの既存フォールバック契約を維持する`() = runBlocking<Unit> {
        val realStore = InMemoryPreferencesDataStore()
        val customLayout = HomeTabLayout.resolve(
            orderedModes = listOf(HomeMode.SHORTS, HomeMode.FOLLOW, HomeMode.RECOMMEND, HomeMode.RANKING),
            hiddenModes = setOf(HomeMode.RANKING),
            defaultHomeMode = HomeMode.SHORTS,
        )
        val dataSource = ThemePreferencesDataSource(realStore)
        val repository = ThemeRepositoryImpl(dataSource)
        repository.setThemeMode(com.github.stm7128.hycohyco.domain.model.AppThemeMode.MATERIAL_YOU)
        repository.setDarkThemeConfig(com.github.stm7128.hycohyco.domain.model.DarkThemeConfig.DARK)
        assertTrue(repository.saveHomeTabLayout(customLayout).isSuccess)

        val faultStore = FaultInjectingDataStore(realStore)
        val faultRepo = ThemeRepositoryImpl(ThemePreferencesDataSource(faultStore))
        faultStore.failRead = IOException("simulated read failure")

        // 既存 themeSettings のフォールバック契約は維持される
        val fallbackTheme = faultRepo.themeSettings.first()
        assertEquals(com.github.stm7128.hycohyco.domain.model.AppThemeMode.HYPER_OS, fallbackTheme.themeMode)
        assertEquals(com.github.stm7128.hycohyco.domain.model.DarkThemeConfig.FOLLOW_SYSTEM, fallbackTheme.darkThemeConfig)
        assertEquals(HomeTabLayout(), fallbackTheme.homeTabLayout)

        // 専用 homeTabLayout は IOException をそのまま伝播する
        val error = runCatching { faultRepo.homeTabLayout.first() }.exceptionOrNull()
        assertTrue(error is IOException)

        // 復旧後はカスタム配置が再び流れる
        faultStore.failRead = null
        assertEquals(customLayout, faultRepo.homeTabLayout.first())
    }

    @Test
    fun `themeSettingsStrictはIOExceptionを伝播しcompleteFirstLaunchは単一editで他設定を維持する`() = runBlocking<Unit> {
        val realStore = InMemoryPreferencesDataStore()
        val customLayout = HomeTabLayout.resolve(
            orderedModes = listOf(HomeMode.SHORTS, HomeMode.FOLLOW, HomeMode.RECOMMEND, HomeMode.RANKING),
            hiddenModes = setOf(HomeMode.RANKING),
            defaultHomeMode = HomeMode.SHORTS,
        )
        val repo = ThemeRepositoryImpl(ThemePreferencesDataSource(realStore))
        assertTrue(repo.saveHomeTabLayout(customLayout).isSuccess)

        val faultStore = FaultInjectingDataStore(realStore)
        val faultRepo = ThemeRepositoryImpl(ThemePreferencesDataSource(faultStore))

        // 初回読込失敗時は themeSettingsStrict が IOException をそのまま通知し、空設定を書き戻さない
        val writesBeforeReadError = realStore.writeCount
        faultStore.failRead = IOException("strict read failed")
        val strictError = runCatching { faultRepo.themeSettingsStrict.first() }.exceptionOrNull()
        assertTrue(strictError is IOException)
        assertEquals(writesBeforeReadError, realStore.writeCount)

        // 書込失敗時は Result.failure を返し、未完了状態のまま保持する
        faultStore.failRead = null
        faultStore.failWrite = IOException("strict write failed")
        val writeFailure = faultRepo.completeFirstLaunch(com.github.stm7128.hycohyco.domain.model.AppThemeMode.MATERIAL_YOU)
        assertTrue(writeFailure.exceptionOrNull() is IOException)
        assertEquals(false, repo.themeSettingsStrict.first().isFirstLaunchCompleted)

        // CancellationException は再送出する
        faultStore.failWrite = CancellationException("cancelled")
        var cancelled = false
        try {
            faultRepo.completeFirstLaunch(com.github.stm7128.hycohyco.domain.model.AppThemeMode.MATERIAL_YOU)
        } catch (_: CancellationException) {
            cancelled = true
        }
        assertTrue(cancelled)

        // 正常保存時はテーマと完了フラグを単一 edit で保存し、ホーム配置を保持する
        faultStore.failWrite = null
        realStore.writeCount = 0
        assertTrue(repo.completeFirstLaunch(com.github.stm7128.hycohyco.domain.model.AppThemeMode.MATERIAL_YOU).isSuccess)
        assertEquals(1, realStore.writeCount)
        val completed = repo.themeSettingsStrict.first()
        assertEquals(true, completed.isFirstLaunchCompleted)
        assertEquals(com.github.stm7128.hycohyco.domain.model.AppThemeMode.MATERIAL_YOU, completed.themeMode)
        assertEquals(customLayout, completed.homeTabLayout)

        // 既に完了済みの場合はテーマを上書きせず、完了フラグも false へ戻さない
        assertTrue(repo.completeFirstLaunch(com.github.stm7128.hycohyco.domain.model.AppThemeMode.HYPER_OS).isSuccess)
        val unchanged = repo.themeSettingsStrict.first()
        assertEquals(true, unchanged.isFirstLaunchCompleted)
        assertEquals(com.github.stm7128.hycohyco.domain.model.AppThemeMode.MATERIAL_YOU, unchanged.themeMode)
    }

    private class InMemoryPreferencesDataStore : DataStore<Preferences> {
        private val mutex = Mutex()
        private val flow = MutableStateFlow(emptyPreferences())
        var writeCount = 0
        override val data: Flow<Preferences> = flow

        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
            return mutex.withLock {
                writeCount++
                val updated = transform(flow.value)
                flow.value = updated
                updated
            }
        }
    }

    private class FaultInjectingDataStore(
        private val delegate: DataStore<Preferences>,
    ) : DataStore<Preferences> {
        var failRead: Throwable? = null
        var failWrite: Throwable? = null

        override val data: Flow<Preferences> = flow {
            failRead?.let { throw it }
            emit(delegate.data.first())
        }

        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
            failWrite?.let { throw it }
            return delegate.updateData(transform)
        }
    }
}
