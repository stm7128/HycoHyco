package com.github.stm7128.hycohyco.ui.settings

import com.github.stm7128.hycohyco.data.diagnostics.CrashDiagnosticRecord
import com.github.stm7128.hycohyco.data.diagnostics.CrashDiagnosticsController
import com.github.stm7128.hycohyco.data.diagnostics.CrashDiagnosticsPendingFailure
import com.github.stm7128.hycohyco.data.diagnostics.CrashDiagnosticsSnapshot
import com.github.stm7128.hycohyco.data.diagnostics.CrashDiagnosticsStore
import com.github.stm7128.hycohyco.data.diagnostics.CrashRecordDeleteReason
import com.github.stm7128.hycohyco.data.diagnostics.CrashRecordReadResult
import com.github.stm7128.hycohyco.data.diagnostics.createSyntheticCrashDiagnosticSample
import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.domain.repository.AuthRepository
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * [SettingsCrashDiagnosticsViewModel] の状態購読・削除失敗再試行・シート再表示・
 * 無効化フラグ失敗との区別・コピー保護・アカウント切替破棄の単体テスト。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SettingsCrashDiagnosticsViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() { Dispatchers.setMain(testDispatcher) }

    @After
    fun tearDown() { Dispatchers.resetMain() }

    @Test
    fun `初期オフで記録なしから有効化・サンプル作成・コピー通知・削除まで遷移する`() = runTest(testDispatcher) {
        val store = FakeCrashStore()
        val controller = CrashDiagnosticsController(store, backgroundScope, testDispatcher)
        val vm = SettingsCrashDiagnosticsViewModel(controller)
        flush()

        assertFalse(vm.uiState.value.isEnabled)
        assertEquals(CrashDiagnosticsRecordState.Empty, vm.uiState.value.recordState)

        vm.setEnabled(true)
        flush()
        assertTrue("vm=${vm.uiState.value}, ctrl=${controller.state.value}", vm.uiState.value.isEnabled)

        vm.createDebugSample()
        flush()
        assertTrue("vm=${vm.uiState.value}, ctrl=${controller.state.value}", vm.uiState.value.recordState is CrashDiagnosticsRecordState.Available)

        vm.onPreviewCopied()
        assertTrue(vm.uiState.value.statusMessage.orEmpty().contains("保証できません"))

        vm.requestDeleteConfirm()
        assertTrue(vm.uiState.value.isDeleteConfirmVisible)
        vm.deleteRecord()
        flush()
        assertFalse(vm.uiState.value.isDeleteConfirmVisible)
        assertEquals(CrashDiagnosticsRecordState.Empty, vm.uiState.value.recordState)
    }

    @Test
    fun `削除失敗後にシートを閉じて再表示しても再試行導線が残り再試行成功で解消する`() = runTest(testDispatcher) {
        val sample = createSyntheticCrashDiagnosticSample("1.12.0", 34)
        val store = FakeCrashStore(
            enabled = true,
            readResult = CrashRecordReadResult.Valid(sample),
            failNextDelete = true,
        )
        val controller = CrashDiagnosticsController(store, backgroundScope, testDispatcher)
        val vm = SettingsCrashDiagnosticsViewModel(controller)
        flush()
        assertTrue("vm=${vm.uiState.value}, ctrl=${controller.state.value}", vm.uiState.value.recordState is CrashDiagnosticsRecordState.Available)

        vm.deleteRecord()
        flush()
        assertEquals(CrashDiagnosticsRecordState.PendingDeletion, vm.uiState.value.recordState)
        assertEquals(CrashDiagnosticsPendingFailure.RECORD_DELETE, vm.uiState.value.pendingFailure)
        assertNotNull(vm.uiState.value.pendingFailureMessage)
        assertEquals("削除を再試行", vm.uiState.value.pendingRetryLabel)

        // コピー通知も保護される
        vm.onPreviewCopied()
        assertNull(vm.uiState.value.statusMessage)

        // シートを閉じて再表示（内部で refresh() が走る）しても再試行導線が消えない
        vm.dismissSheet()
        vm.openSheet()
        flush()
        assertTrue(vm.uiState.value.pendingDeleteRetry)
        assertEquals(CrashDiagnosticsRecordState.PendingDeletion, vm.uiState.value.recordState)
        assertNotNull(vm.uiState.value.pendingFailureMessage)

        store.failNextDelete = false
        vm.retryPendingDelete()
        flush()
        assertFalse(vm.uiState.value.pendingDeleteRetry)
        assertNull(vm.uiState.value.pendingFailureMessage)
        assertEquals(CrashDiagnosticsRecordState.Empty, vm.uiState.value.recordState)
    }

    @Test
    fun `無効化時のフラグ保存失敗と記録削除失敗が文言とボタンで区別される`() = runTest(testDispatcher) {
        val store = FakeCrashStore(enabled = true, failNextFlagDisable = true)
        val controller = CrashDiagnosticsController(store, backgroundScope, testDispatcher)
        val vm = SettingsCrashDiagnosticsViewModel(controller)
        flush()

        vm.setEnabled(false)
        flush()
        assertFalse(vm.uiState.value.isEnabled)
        assertEquals("vm=${vm.uiState.value}, ctrl=${controller.state.value}", CrashDiagnosticsPendingFailure.DISABLE_FLAG_SAVE, vm.uiState.value.pendingFailure)
        assertEquals("無効化を再試行", vm.uiState.value.pendingRetryLabel)
        assertTrue(vm.uiState.value.preferenceSummary.contains("無効化状態"))

        store.failNextFlagDisable = false
        vm.retryPendingDelete()
        flush()
        assertNull(vm.uiState.value.pendingFailure)
        assertFalse(vm.uiState.value.isEnabled)
    }

    @Test
    fun `無効化処理中にシートを再表示しても書込を中断せず完了後にisBusyが解除される`() = runTest(testDispatcher) {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val store = object : FakeCrashStore(
            enabled = true,
            readResult = CrashRecordReadResult.Valid(createSyntheticCrashDiagnosticSample("1.12.0", 34)),
        ) {
            override fun setEnabled(enabled: Boolean): Result<Unit> {
                if (!enabled) {
                    entered.countDown()
                    release.await(2, TimeUnit.SECONDS)
                }
                return super.setEnabled(enabled)
            }
        }
        val controller = CrashDiagnosticsController(store, backgroundScope, Dispatchers.IO)
        val vm = SettingsCrashDiagnosticsViewModel(controller)
        flush()

        vm.setEnabled(false)
        assertTrue("ctrl.isMutating=${controller.state.value}", controller.state.value.isMutating)
        testScheduler.runCurrent()
        assertTrue(entered.await(2, TimeUnit.SECONDS))
        assertTrue("vm.isBusy=${vm.uiState.value}", vm.uiState.value.isBusy)

        vm.dismissSheet()
        vm.openSheet()
        assertTrue(vm.uiState.value.isBusy)

        release.countDown()
        withContext(Dispatchers.Default) { withTimeout(5_000L) { controller.state.first { !it.isMutating } } }
        flush()
        assertFalse(vm.uiState.value.isBusy)
        assertFalse(vm.uiState.value.isEnabled)
        assertEquals(CrashDiagnosticsRecordState.Empty, vm.uiState.value.recordState)
    }

    @Test
    fun `起動時の初回セッション読込は記録を保持しログアウトやアカウント切替で共有コントローラが1度だけ破棄する`() = runTest(testDispatcher) {
        val sessions = MutableStateFlow(UserSession())
        val trackerScope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val tracker = AccountSessionTracker(FakeAuthRepo(sessions), trackerScope)
        val sample = createSyntheticCrashDiagnosticSample("1.12.0", 34)
        val store = FakeCrashStore(enabled = true, readResult = CrashRecordReadResult.Valid(sample))
        val controller = CrashDiagnosticsController(store, backgroundScope, testDispatcher)
        controller.startSessionObserver(tracker)
        val vm = SettingsCrashDiagnosticsViewModel(controller)
        flush()
        assertTrue("vm=${vm.uiState.value}, ctrl=${controller.state.value}", vm.uiState.value.recordState is CrashDiagnosticsRecordState.Available)

        // 初回セッション読込では維持
        sessions.value = UserSession(userId = 42L, nickname = "A", userSessionCookie = "s1")
        flush()
        assertEquals(0, store.sessionClearCount)
        assertTrue("vm=${vm.uiState.value}, ctrl=${controller.state.value}", vm.uiState.value.recordState is CrashDiagnosticsRecordState.Available)

        // ログアウトで共有コントローラから 1 回だけ破棄される
        sessions.value = UserSession()
        flush()
        assertEquals(1, store.sessionClearCount)
        assertTrue("vm=${vm.uiState.value}, ctrl=${controller.state.value}", vm.uiState.value.isEnabled)
        assertEquals(CrashDiagnosticsRecordState.Empty, vm.uiState.value.recordState)
    }

    private fun TestScope.flush() {
        testScheduler.runCurrent()
        testScheduler.advanceUntilIdle()
    }

    private open class FakeCrashStore(
        private var enabled: Boolean = false,
        var readResult: CrashRecordReadResult = CrashRecordReadResult.Empty,
        var failNextDelete: Boolean = false,
        var failNextFlagDisable: Boolean = false,
    ) : CrashDiagnosticsStore {
        private val gen = AtomicLong(0L)
        private var pending: CrashDiagnosticsPendingFailure? = null
        var sessionClearCount: Int = 0
        override val appVersion: String = "1.12.0"
        override val apiLevel: Int = 34
        override fun currentGeneration(): Long = gen.get()
        override fun isEnabled(): Boolean = enabled
        override fun pendingFailure(): CrashDiagnosticsPendingFailure? = pending
        override fun setEnabled(enabled: Boolean): Result<Unit> {
            this.enabled = enabled
            if (!enabled) {
                gen.incrementAndGet()
                if (failNextFlagDisable && failNextDelete) {
                    pending = CrashDiagnosticsPendingFailure.DISABLE_FLAG_AND_RECORD
                    return Result.failure(IOException("無効化と削除失敗"))
                }
                if (failNextFlagDisable) {
                    pending = CrashDiagnosticsPendingFailure.DISABLE_FLAG_SAVE
                    readResult = CrashRecordReadResult.Empty
                    return Result.failure(IOException("無効化フラグ保存失敗"))
                }
                if (failNextDelete) {
                    pending = CrashDiagnosticsPendingFailure.DISABLE_RECORD_DELETE
                    return Result.failure(IOException("削除失敗"))
                }
                readResult = CrashRecordReadResult.Empty
                pending = null
            }
            return Result.success(Unit)
        }
        override fun readRecord(): CrashRecordReadResult =
            if (pending != null && pending != CrashDiagnosticsPendingFailure.DISABLE_FLAG_SAVE) {
                CrashRecordReadResult.PendingDeletion
            } else {
                readResult
            }
        override fun readSnapshot(): CrashDiagnosticsSnapshot = CrashDiagnosticsSnapshot(
            isEnabled = enabled,
            recordResult = readRecord(),
            pendingFailure = pending,
            storeGeneration = gen.get(),
        )
        override fun writeRecordDuringCrash(record: CrashDiagnosticRecord, expectedGeneration: Long): Boolean = false
        override fun writeRecord(record: CrashDiagnosticRecord): Result<Unit> {
            if (!enabled) return Result.failure(IllegalStateException("off"))
            readResult = CrashRecordReadResult.Valid(record)
            pending = null
            return Result.success(Unit)
        }
        override fun deleteRecord(): Result<Unit> = deleteRecord(CrashRecordDeleteReason.USER)
        override fun deleteRecord(reason: CrashRecordDeleteReason): Result<Unit> {
            gen.incrementAndGet()
            if (failNextDelete) {
                pending = if (reason == CrashRecordDeleteReason.SESSION) {
                    CrashDiagnosticsPendingFailure.SESSION_DELETE
                } else {
                    CrashDiagnosticsPendingFailure.RECORD_DELETE
                }
                return Result.failure(IOException("削除失敗"))
            }
            readResult = CrashRecordReadResult.Empty
            pending = null
            return Result.success(Unit)
        }
        override fun clearOnSessionChange(): Result<Unit> {
            sessionClearCount++
            return deleteRecord(CrashRecordDeleteReason.SESSION)
        }
    }

    private class FakeAuthRepo(private val flow: MutableStateFlow<UserSession>) : AuthRepository {
        override val userSession: Flow<UserSession> = flow
        override suspend fun importSessionCookie(cookieValue: String) = Result.failure<UserSession>(UnsupportedOperationException())
        override suspend fun refreshProfile() = Result.failure<UserSession>(UnsupportedOperationException())
        override suspend fun logout() { flow.value = UserSession() }
    }
}
