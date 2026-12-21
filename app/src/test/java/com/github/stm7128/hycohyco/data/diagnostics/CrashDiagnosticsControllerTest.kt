package com.github.stm7128.hycohyco.data.diagnostics

import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * [CrashDiagnosticsController] と [CrashDiagnosticsRuntime] の
 * セッション監視一元化・削除失敗隔離・再読込と書込の非干渉・初期化失敗保護の決定的単体テスト。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CrashDiagnosticsControllerTest {

    @After
    fun tearDown() {
        CrashDiagnosticsRuntime.resetForTesting()
    }

    @Test
    fun `ViewModel未生成時のアカウント切替でも記録を破棄し削除失敗時は非表示隔離して再試行できる`() = runTest(StandardTestDispatcher()) {
        val sessions = MutableStateFlow(UserSession())
        val trackerScope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val tracker = AccountSessionTracker(DiagnosticsFakeAuthRepository(sessions), trackerScope)
        val sample = createSyntheticCrashDiagnosticSample("1.12.0", 34)
        val store = TestCrashStore(enabled = true, record = CrashRecordReadResult.Valid(sample))
        val controller = CrashDiagnosticsController(store, backgroundScope, StandardTestDispatcher(testScheduler))

        controller.startSessionObserver(tracker)
        // 重複呼び出しは無視され多重購読にならない
        controller.startSessionObserver(tracker)
        // 初回ゲスト状態の購読を完了させる
        flush()

        // 初回セッション読込（起動時ハイドレーション）では記録を維持する
        sessions.value = UserSession(userId = 10L, nickname = "A", userSessionCookie = "s1")
        flush()
        assertEquals(0, store.sessionClearCount)
        assertTrue(store.readRecord() is CrashRecordReadResult.Valid)

        // 削除失敗するアカウント切替（ViewModel は未生成のまま）
        store.failNextDelete = true
        sessions.value = UserSession(userId = 20L, nickname = "B", userSessionCookie = "s2")
        flush()
        assertEquals(1, store.sessionClearCount)
        assertEquals(CrashDiagnosticsPendingFailure.SESSION_DELETE, controller.state.value.pendingFailure)
        assertEquals(CrashRecordReadResult.PendingDeletion, controller.state.value.recordResult)

        // その後 refresh() しても旧記録は復活せず削除待ちと失敗種別が保持される
        controller.refresh()
        flush()
        assertEquals(CrashDiagnosticsPendingFailure.SESSION_DELETE, controller.state.value.pendingFailure)
        assertEquals(CrashRecordReadResult.PendingDeletion, controller.state.value.recordResult)

        // 再試行成功で解消される
        store.failNextDelete = false
        controller.retryPendingFailure()
        flush()
        assertNull(controller.state.value.pendingFailure)
        assertEquals(CrashRecordReadResult.Empty, controller.state.value.recordResult)
    }

    @Test
    fun `監視開始直後の明示的セッション遷移で旧記録を削除する`() = runTest(StandardTestDispatcher()) {
        val tracker = AccountSessionTracker(DiagnosticsFakeAuthRepository(MutableStateFlow(UserSession())), backgroundScope)
        val sample = createSyntheticCrashDiagnosticSample("1.12.0", 34)
        val store = TestCrashStore(enabled = true, record = CrashRecordReadResult.Valid(sample))
        val controller = CrashDiagnosticsController(store, backgroundScope, StandardTestDispatcher(testScheduler))

        controller.startSessionObserver(tracker)
        tracker.markExplicitSessionTransition()
        flush()

        assertEquals(1, store.sessionClearCount)
        assertEquals(CrashRecordReadResult.Empty, store.readRecord())
    }

    @Test
    fun `進行中の書込中にrefreshが呼ばれても中断されずisMutatingが残留しない`() = runTest(StandardTestDispatcher()) {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val writeCompleted = AtomicBoolean(false)
        val store = object : TestCrashStore(enabled = false) {
            override fun setEnabled(enabled: Boolean): Result<Unit> {
                entered.countDown()
                release.await(2, TimeUnit.SECONDS)
                writeCompleted.set(true)
                return super.setEnabled(enabled)
            }
        }
        val controller = CrashDiagnosticsController(store, backgroundScope, Dispatchers.IO)
        val writeJob = controller.setEnabled(true)
        assertTrue(controller.state.value.isMutating)
        testScheduler.runCurrent()
        assertTrue(entered.await(2, TimeUnit.SECONDS))

        // シート再表示相当の refresh() は書込をキャンセルせず無視する
        assertNull(controller.refresh())
        assertTrue(writeJob.isActive)
        assertTrue(controller.state.value.isMutating)

        release.countDown()
        writeJob.join()
        flush()
        assertTrue(writeCompleted.get())
        assertFalse(controller.state.value.isMutating)
        assertFalse(controller.state.value.isLoading)
        assertTrue(controller.state.value.isEnabled)
    }

    @Test
    fun `進行中のサンプル作成とセッション切替が競合しても旧記録は復活しない`() = runTest(StandardTestDispatcher()) {
        val writeEntered = CountDownLatch(1)
        val releaseWrite = CountDownLatch(1)
        val store = object : TestCrashStore(enabled = true) {
            override fun writeRecord(record: CrashDiagnosticRecord): Result<Unit> {
                writeEntered.countDown()
                releaseWrite.await(2, TimeUnit.SECONDS)
                return super.writeRecord(record)
            }
        }
        val controller = CrashDiagnosticsController(store, backgroundScope, Dispatchers.IO)
        var sampleOutcome: CrashDiagnosticsActionResult? = null
        val sampleJob = controller.createDebugSample { sampleOutcome = it }
        testScheduler.runCurrent()
        assertTrue(writeEntered.await(2, TimeUnit.SECONDS))

        val clearJob = controller.clearOnSessionChange()
        releaseWrite.countDown()
        sampleJob.join()
        clearJob.join()
        flush()

        assertEquals(CrashDiagnosticsActionResult.Superseded, sampleOutcome)
        assertEquals(CrashRecordReadResult.Empty, controller.state.value.recordResult)
        assertEquals(CrashRecordReadResult.Empty, store.readRecord())
        assertFalse(controller.state.value.isMutating)
    }

    @Test
    fun `進行中の読込中にセッション切替が起きても古い読込結果は反映されない`() = runTest(StandardTestDispatcher()) {
        val sample = createSyntheticCrashDiagnosticSample("1.12.0", 34)
        val readEntered = CountDownLatch(1)
        val releaseRead = CountDownLatch(1)
        val store = object : TestCrashStore(enabled = true, record = CrashRecordReadResult.Valid(sample)) {
            private val firstRead = AtomicBoolean(true)
            override fun readSnapshot(): CrashDiagnosticsSnapshot {
                if (firstRead.compareAndSet(true, false)) {
                    readEntered.countDown()
                    releaseRead.await(2, TimeUnit.SECONDS)
                    return CrashDiagnosticsSnapshot(
                        isEnabled = true,
                        recordResult = CrashRecordReadResult.Valid(sample),
                        pendingFailure = null,
                        storeGeneration = currentGeneration(),
                    )
                }
                return super.readSnapshot()
            }
        }
        val controller = CrashDiagnosticsController(store, backgroundScope, Dispatchers.IO)
        controller.refresh()
        testScheduler.runCurrent()
        assertTrue(readEntered.await(2, TimeUnit.SECONDS))

        val clearJob = controller.clearOnSessionChange()
        releaseRead.countDown()
        clearJob.join()
        flush()

        assertEquals(CrashRecordReadResult.Empty, controller.state.value.recordResult)
        assertFalse(controller.state.value.isMutating)
        assertFalse(controller.state.value.isLoading)
    }

    @Test
    fun `診断ストア初期化失敗時はUnavailableストアを固定返却し監視開始も安全にスキップする`() = runTest(StandardTestDispatcher()) {
        CrashDiagnosticsRuntime.resetForTesting()
        val first = CrashDiagnosticsRuntime.getOrCreateStoreSafe { error("noBackupFilesDir unavailable") }
        val second = CrashDiagnosticsRuntime.getOrCreateStoreSafe { error("should not be called again") }
        assertSame(first, second)
        assertFalse(first.isAvailable)
        assertFalse(first.isEnabled())
        assertEquals(CrashRecordReadResult.ReadError, first.readRecord())

        val tracker = AccountSessionTracker(DiagnosticsFakeAuthRepository(MutableStateFlow(UserSession())), backgroundScope)
        val controller = CrashDiagnosticsController(first, backgroundScope, StandardTestDispatcher(testScheduler))
        CrashDiagnosticsRuntime.startSessionObserverSafely(controller, tracker, first)
        assertFalse(controller.state.value.isAvailable)
    }

    @Test
    fun `CancellationExceptionは握り潰さず再送出される`() = runTest(StandardTestDispatcher()) {
        var snapshotCalled = false
        val cancelStore = object : TestCrashStore() {
            override fun readSnapshot(): CrashDiagnosticsSnapshot {
                snapshotCalled = true
                throw CancellationException("cancelled")
            }
        }
        val controller = CrashDiagnosticsController(cancelStore, backgroundScope, StandardTestDispatcher(testScheduler))
        val job = controller.refresh()
        flush()
        assertFalse(
            "called=$snapshotCalled, job=$job(${job?.isActive}/${job?.isCompleted}/${job?.isCancelled}), state=${controller.state.value}",
            controller.state.value.isLoading,
        )
        assertFalse("recordResult=${controller.state.value}", controller.state.value.recordResult is CrashRecordReadResult.ReadError)
    }

    private fun TestScope.flush() {
        testScheduler.runCurrent()
        testScheduler.advanceUntilIdle()
    }

    private open class TestCrashStore(
        private var enabled: Boolean = false,
        private var record: CrashRecordReadResult = CrashRecordReadResult.Empty,
        var failNextDelete: Boolean = false,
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
                if (failNextDelete) {
                    pending = CrashDiagnosticsPendingFailure.DISABLE_RECORD_DELETE
                    return Result.failure(IOException("削除失敗"))
                }
                record = CrashRecordReadResult.Empty
                pending = null
            }
            return Result.success(Unit)
        }
        override fun readRecord(): CrashRecordReadResult =
            if (pending != null && pending != CrashDiagnosticsPendingFailure.DISABLE_FLAG_SAVE) {
                CrashRecordReadResult.PendingDeletion
            } else {
                record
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
            this.record = CrashRecordReadResult.Valid(record)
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
            record = CrashRecordReadResult.Empty
            pending = null
            return Result.success(Unit)
        }
        override fun clearOnSessionChange(): Result<Unit> {
            sessionClearCount++
            return deleteRecord(CrashRecordDeleteReason.SESSION)
        }
    }
}
