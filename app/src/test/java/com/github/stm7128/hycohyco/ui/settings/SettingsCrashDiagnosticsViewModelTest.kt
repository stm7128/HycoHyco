package com.github.stm7128.hycohyco.ui.settings

import com.github.stm7128.hycohyco.data.diagnostics.CrashDiagnosticRecord
import com.github.stm7128.hycohyco.data.diagnostics.CrashDiagnosticsStore
import com.github.stm7128.hycohyco.data.diagnostics.CrashRecordReadResult
import com.github.stm7128.hycohyco.data.diagnostics.createSyntheticCrashDiagnosticSample
import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.domain.repository.AuthRepository
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.util.concurrent.atomic.AtomicLong

/**
 * [SettingsCrashDiagnosticsViewModel] の状態遷移・削除失敗再試行・
 * 起動時維持とアカウント切替破棄・世代競合の単体テスト。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SettingsCrashDiagnosticsViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() { Dispatchers.setMain(testDispatcher) }

    @After
    fun tearDown() { Dispatchers.resetMain() }

    @Test
    fun `初期オフで記録なしから有効化・サンプル作成・コピー通知・削除まで遷移する`() = runTest {
        val store = FakeCrashStore()
        val vm = SettingsCrashDiagnosticsViewModel(store = store, ioDispatcher = testDispatcher)
        advanceUntilIdle()

        assertFalse(vm.uiState.value.isEnabled)
        assertEquals(CrashDiagnosticsRecordState.Empty, vm.uiState.value.recordState)

        vm.setEnabled(true)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.isEnabled)

        vm.createDebugSample()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.recordState is CrashDiagnosticsRecordState.Available)

        vm.onPreviewCopied()
        assertTrue(vm.uiState.value.statusMessage.orEmpty().contains("保証できません"))

        vm.requestDeleteConfirm()
        assertTrue(vm.uiState.value.isDeleteConfirmVisible)
        vm.deleteRecord()
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isDeleteConfirmVisible)
        assertEquals(CrashDiagnosticsRecordState.Empty, vm.uiState.value.recordState)
    }

    @Test
    fun `無効化時の削除失敗で再試行を表示し再試行成功で解消する`() = runTest {
        val store = FakeCrashStore(
            enabled = true,
            readResult = CrashRecordReadResult.Valid(createSyntheticCrashDiagnosticSample("1.12.0", 34)),
            failNextDelete = true,
        )
        val vm = SettingsCrashDiagnosticsViewModel(store = store, ioDispatcher = testDispatcher)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.recordState is CrashDiagnosticsRecordState.Available)

        vm.setEnabled(false)
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isEnabled)
        assertEquals(CrashDiagnosticsRecordState.Empty, vm.uiState.value.recordState)
        assertTrue(vm.uiState.value.pendingDeleteRetry)
        assertNotNull(vm.uiState.value.errorMessage)

        store.failNextDelete = false
        vm.retryPendingDelete()
        advanceUntilIdle()
        assertFalse(vm.uiState.value.pendingDeleteRetry)
        assertNull(vm.uiState.value.errorMessage)
        assertEquals(CrashRecordReadResult.Empty, store.readRecord())
    }

    @Test
    fun `起動時の初回セッション読込は記録を保持しログアウトやアカウント切替では破棄する`() = runTest(testDispatcher) {
        val sessions = MutableStateFlow(UserSession())
        val authRepo = FakeAuthRepo(sessions)
        val trackerScope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val tracker = AccountSessionTracker(authRepo, trackerScope)
        val sample = createSyntheticCrashDiagnosticSample("1.12.0", 34)
        val store = FakeCrashStore(enabled = true, readResult = CrashRecordReadResult.Valid(sample))
        val vm = SettingsCrashDiagnosticsViewModel(store, tracker, testDispatcher)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.recordState is CrashDiagnosticsRecordState.Available)

        // 起動時ハイドレーション（0/guest -> 1/user42、explicitTransitionCount 変化なし）
        sessions.value = UserSession(userId = 42L, nickname = "A", userSessionCookie = "s1")
        advanceUntilIdle()
        assertEquals(42L, tracker.currentState.session.userId)
        assertEquals(0, store.sessionClearCount)
        assertTrue(vm.uiState.value.recordState is CrashDiagnosticsRecordState.Available)

        // ログアウト（42 -> guest）で記録破棄、設定自体はオン維持
        sessions.value = UserSession()
        tracker.markExplicitSessionTransition()
        advanceUntilIdle()
        assertTrue(store.sessionClearCount >= 1)
        assertTrue(vm.uiState.value.isEnabled)
        assertEquals(CrashDiagnosticsRecordState.Empty, vm.uiState.value.recordState)

        // 別アカウント切替（42 -> 99）と削除失敗時も例外を波及させず再試行表示にする
        store.readResult = CrashRecordReadResult.Valid(sample)
        vm.refresh()
        advanceUntilIdle()
        sessions.value = UserSession(userId = 42L, nickname = "A", userSessionCookie = "s1")
        tracker.markExplicitSessionTransition()
        advanceUntilIdle()

        store.readResult = CrashRecordReadResult.Valid(sample)
        vm.refresh()
        advanceUntilIdle()
        store.failNextDelete = true
        sessions.value = UserSession(userId = 99L, nickname = "B", userSessionCookie = "s2")
        advanceUntilIdle()
        assertEquals(CrashDiagnosticsRecordState.Empty, vm.uiState.value.recordState)
        assertTrue(vm.uiState.value.pendingDeleteRetry)
    }

    @Test
    fun `破損記録は表示せず削除でき取消例外は再送出される`() = runTest {
        val store = FakeCrashStore(enabled = true, readResult = CrashRecordReadResult.CorruptedOrUnsupported)
        val vm = SettingsCrashDiagnosticsViewModel(store = store, ioDispatcher = testDispatcher)
        advanceUntilIdle()
        assertEquals(CrashDiagnosticsRecordState.CorruptedOrUnsupported, vm.uiState.value.recordState)

        vm.deleteRecord()
        advanceUntilIdle()
        assertEquals(CrashDiagnosticsRecordState.Empty, vm.uiState.value.recordState)

        val cancelStore = object : FakeCrashStore() {
            override fun readRecord(): CrashRecordReadResult = throw CancellationException("cancelled")
        }
        val cancelVm = SettingsCrashDiagnosticsViewModel(store = cancelStore, ioDispatcher = testDispatcher)
        // CancellationException が ReadError に握りつぶされないことを確認
        advanceUntilIdle()
        assertFalse(cancelVm.uiState.value.recordState is CrashDiagnosticsRecordState.ReadError)
    }

    @Test
    fun `遅延した古い読込は削除完了後に記録を復活させない`() = runTest(testDispatcher) {
        val sample = createSyntheticCrashDiagnosticSample("1.12.0", 34)
        val readEntered = java.util.concurrent.CountDownLatch(1)
        val releaseRead = java.util.concurrent.CountDownLatch(1)
        val deleteDone = java.util.concurrent.CountDownLatch(1)
        val store = object : FakeCrashStore(enabled = true, readResult = CrashRecordReadResult.Valid(sample)) {
            private val firstRead = java.util.concurrent.atomic.AtomicBoolean(true)
            override fun readRecord(): CrashRecordReadResult {
                if (firstRead.compareAndSet(true, false)) {
                    readEntered.countDown()
                    releaseRead.await(2, java.util.concurrent.TimeUnit.SECONDS)
                    return CrashRecordReadResult.Valid(sample)
                }
                return super.readRecord()
            }
            override fun deleteRecord(): Result<Unit> = super.deleteRecord().also { deleteDone.countDown() }
        }
        val vm = SettingsCrashDiagnosticsViewModel(store = store, ioDispatcher = Dispatchers.IO)
        testScheduler.runCurrent()
        assertTrue(readEntered.await(2, java.util.concurrent.TimeUnit.SECONDS))
        vm.deleteRecord()
        testScheduler.runCurrent()
        assertTrue(deleteDone.await(2, java.util.concurrent.TimeUnit.SECONDS))
        releaseRead.countDown()
        advanceUntilIdle()
        assertEquals(CrashDiagnosticsRecordState.Empty, vm.uiState.value.recordState)
    }

    private open class FakeCrashStore(
        private var enabled: Boolean = false,
        var readResult: CrashRecordReadResult = CrashRecordReadResult.Empty,
        var failNextDelete: Boolean = false,
    ) : CrashDiagnosticsStore {
        private val gen = AtomicLong(0L)
        var sessionClearCount: Int = 0
        override val appVersion: String = "1.12.0"
        override val apiLevel: Int = 34
        override fun currentGeneration(): Long = gen.get()
        override fun isEnabled(): Boolean = enabled
        override fun setEnabled(enabled: Boolean): Result<Unit> {
            this.enabled = enabled
            if (!enabled) {
                gen.incrementAndGet()
                if (failNextDelete) return Result.failure(IOException("削除失敗"))
                readResult = CrashRecordReadResult.Empty
            }
            return Result.success(Unit)
        }
        override fun readRecord(): CrashRecordReadResult = readResult
        override fun writeRecordDuringCrash(record: CrashDiagnosticRecord, expectedGeneration: Long): Boolean = false
        override fun writeRecord(record: CrashDiagnosticRecord): Result<Unit> {
            if (!enabled) return Result.failure(IllegalStateException("off"))
            readResult = CrashRecordReadResult.Valid(record)
            return Result.success(Unit)
        }
        override fun deleteRecord(): Result<Unit> {
            gen.incrementAndGet()
            if (failNextDelete) return Result.failure(IOException("削除失敗"))
            readResult = CrashRecordReadResult.Empty
            return Result.success(Unit)
        }
        override fun clearOnSessionChange(): Result<Unit> {
            sessionClearCount++
            return deleteRecord()
        }
    }

    private class FakeAuthRepo(private val flow: MutableStateFlow<UserSession>) : AuthRepository {
        override val userSession: Flow<UserSession> = flow
        override suspend fun importSessionCookie(cookieValue: String) = Result.failure<UserSession>(UnsupportedOperationException())
        override suspend fun refreshProfile() = Result.failure<UserSession>(UnsupportedOperationException())
        override suspend fun logout() { flow.value = UserSession() }
    }
}
