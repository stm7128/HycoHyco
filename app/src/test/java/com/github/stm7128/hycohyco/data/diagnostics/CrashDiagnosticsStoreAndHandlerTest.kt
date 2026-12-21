package com.github.stm7128.hycohyco.data.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * [FileCrashDiagnosticsStore] と [CrashDiagnosticsUncaughtHandler] の
 * 初期オフ・原子保存・削除保留隔離・再起動保護・破損処理・委譲回数・世代競合の単体テスト。
 */
class CrashDiagnosticsStoreAndHandlerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `初期状態はオフで破損フラグもオフ扱いとなり記録されない`() {
        val dir = File(tempFolder.root, "diag_init")
        val store = FileCrashDiagnosticsStore(dir, "1.12.0", 34)
        assertFalse(store.isEnabled())
        assertNull(store.pendingFailure())
        assertEquals(CrashRecordReadResult.Empty, store.readRecord())

        dir.mkdirs()
        File(dir, FileCrashDiagnosticsStore.ENABLED_FLAG_FILE_NAME).writeText("corrupted")
        val reloaded = FileCrashDiagnosticsStore(dir, "1.12.0", 34)
        assertFalse(reloaded.isEnabled())

        val delegates = AtomicInteger(0)
        val handler = CrashDiagnosticsUncaughtHandler(reloaded) { _, _ -> delegates.incrementAndGet() }
        handler.uncaughtException(Thread.currentThread(), IllegalStateException("secret"))
        assertEquals(1, delegates.get())
        assertEquals(CrashRecordReadResult.Empty, reloaded.readRecord())
    }

    @Test
    fun `有効時は直近1件を原子的に上書き保存し再起動後も読込でき無効化で削除される`() {
        val dir = File(tempFolder.root, "diag_persist")
        val store = FileCrashDiagnosticsStore(dir, "1.12.0", 34)
        assertTrue(store.setEnabled(true).isSuccess)
        assertTrue(store.isEnabled())

        val delegates = AtomicInteger(0)
        val handler = CrashDiagnosticsUncaughtHandler(store) { _, _ -> delegates.incrementAndGet() }
        handler.uncaughtException(Thread.currentThread(), IllegalArgumentException("secret-1"))
        handler.uncaughtException(Thread.currentThread(), IllegalStateException("secret-2"))
        assertEquals(2, delegates.get())

        val restarted = FileCrashDiagnosticsStore(dir, "1.12.0", 34)
        assertTrue(restarted.isEnabled())
        val valid = restarted.readRecord() as CrashRecordReadResult.Valid
        assertEquals("java.lang.IllegalStateException", valid.record.exceptionType)

        assertTrue(restarted.setEnabled(false).isSuccess)
        assertFalse(restarted.isEnabled())
        assertNull(restarted.pendingFailure())
        assertEquals(CrashRecordReadResult.Empty, restarted.readRecord())
        assertFalse(File(dir, FileCrashDiagnosticsStore.ENABLED_FLAG_FILE_NAME).exists())
        assertFalse(File(dir, FileCrashDiagnosticsStore.DELETE_PENDING_FLAG_FILE_NAME).exists())
    }

    @Test
    fun `破損ファイルは表示せず削除できセッション切替は有効フラグを保持して記録だけ消去する`() {
        val dir = File(tempFolder.root, "diag_corrupt")
        val store = FileCrashDiagnosticsStore(dir, "1.12.0", 34)
        assertTrue(store.setEnabled(true).isSuccess)

        val recordFile = File(dir, FileCrashDiagnosticsStore.RECORD_FILE_NAME)
        recordFile.writeText("""{"broken":true}""")
        assertEquals(CrashRecordReadResult.CorruptedOrUnsupported, store.readRecord())
        assertTrue(store.deleteRecord().isSuccess)
        assertEquals(CrashRecordReadResult.Empty, store.readRecord())

        assertTrue(store.writeRecord(createSyntheticCrashDiagnosticSample("1.12.0", 34)).isSuccess)
        assertTrue(store.readRecord() is CrashRecordReadResult.Valid)
        assertTrue(store.clearOnSessionChange().isSuccess)
        assertTrue(store.isEnabled())
        assertEquals(CrashRecordReadResult.Empty, store.readRecord())
    }

    @Test
    fun `削除保留マーカーがある旧記録はストア再生成後も非表示のまま再試行で解消できる`() {
        val dir = File(tempFolder.root, "diag_pending_restart")
        val store = FileCrashDiagnosticsStore(dir, "1.12.0", 34)
        assertTrue(store.setEnabled(true).isSuccess)
        assertTrue(store.writeRecord(createSyntheticCrashDiagnosticSample("1.12.0", 34)).isSuccess)

        // 削除失敗時の永続状態を模擬（実ファイルが残存しつつ delete_pending.flag が session を示す）
        File(dir, FileCrashDiagnosticsStore.DELETE_PENDING_FLAG_FILE_NAME).writeText("session")
        val restarted = FileCrashDiagnosticsStore(dir, "1.12.0", 34)
        assertEquals(CrashRecordReadResult.PendingDeletion, restarted.readRecord())
        assertEquals(CrashDiagnosticsPendingFailure.SESSION_DELETE, restarted.pendingFailure())
        assertTrue(restarted.isEnabled())

        assertTrue(restarted.deleteRecord(CrashRecordDeleteReason.SESSION).isSuccess)
        assertNull(restarted.pendingFailure())
        assertEquals(CrashRecordReadResult.Empty, restarted.readRecord())
        assertFalse(File(dir, FileCrashDiagnosticsStore.DELETE_PENDING_FLAG_FILE_NAME).exists())
    }

    @Test
    fun `無効化フラグ保存失敗マーカーは再起動後も無効状態を維持し記録削除失敗と区別される`() {
        val dir = File(tempFolder.root, "diag_disable_flag")
        val store = FileCrashDiagnosticsStore(dir, "1.12.0", 34)
        assertTrue(store.setEnabled(true).isSuccess)

        // enabled.flag が残存していても disable_flag マーカーがあれば再起動後もオフ扱いになる
        File(dir, FileCrashDiagnosticsStore.DELETE_PENDING_FLAG_FILE_NAME).writeText("disable_flag")
        val restarted = FileCrashDiagnosticsStore(dir, "1.12.0", 34)
        assertFalse(restarted.isEnabled())
        assertEquals(CrashDiagnosticsPendingFailure.DISABLE_FLAG_SAVE, restarted.pendingFailure())
        assertEquals(CrashRecordReadResult.Empty, restarted.readRecord())

        // 破損マーカーは安全側（無効かつ削除待ち）へフェイルクローズされる
        File(dir, FileCrashDiagnosticsStore.DELETE_PENDING_FLAG_FILE_NAME).writeText("unknown_garbage")
        val corrupted = FileCrashDiagnosticsStore(dir, "1.12.0", 34)
        assertFalse(corrupted.isEnabled())
        assertEquals(CrashDiagnosticsPendingFailure.DISABLE_FLAG_AND_RECORD, corrupted.pendingFailure())
        assertEquals(CrashRecordReadResult.PendingDeletion, corrupted.readRecord())

        assertTrue(corrupted.setEnabled(false).isSuccess)
        assertNull(corrupted.pendingFailure())
        assertEquals(CrashRecordReadResult.Empty, corrupted.readRecord())
    }

    @Test
    fun `削除待ち旧記録を新しい正常記録で原子的置換すると新記録として表示できる`() {
        val dir = File(tempFolder.root, "diag_new_record_replaces_pending")
        val store = FileCrashDiagnosticsStore(dir, "1.12.0", 34)
        assertTrue(store.setEnabled(true).isSuccess)
        assertTrue(store.writeRecord(createSyntheticCrashDiagnosticSample("1.12.0", 34)).isSuccess)
        File(dir, FileCrashDiagnosticsStore.DELETE_PENDING_FLAG_FILE_NAME).writeText("session")

        val quarantined = FileCrashDiagnosticsStore(dir, "1.12.0", 34)
        assertEquals(CrashRecordReadResult.PendingDeletion, quarantined.readRecord())

        val newRecord = CrashDiagnosticRecord(
            appVersion = "1.12.0",
            apiLevel = 34,
            exceptionType = "java.lang.IllegalArgumentException",
            frames = listOf(CrashDiagnosticFrame("a.b.NewClass", "run", 7)),
        )
        assertTrue(quarantined.writeRecord(newRecord).isSuccess)
        assertNull(quarantined.pendingFailure())
        val afterRestart = FileCrashDiagnosticsStore(dir, "1.12.0", 34)
        val loaded = afterRestart.readRecord() as CrashRecordReadResult.Valid
        assertEquals("java.lang.IllegalArgumentException", loaded.record.exceptionType)
    }

    @Test
    fun `書込失敗やOOM時でも例外を送出せず既存ハンドラへ必ず委譲する`() {
        val delegates = AtomicInteger(0)
        val failingStore = object : StubCrashStore(enabled = true) {
            override fun writeRecordDuringCrash(record: CrashDiagnosticRecord, expectedGeneration: Long): Boolean {
                throw OutOfMemoryError("simulated oom")
            }
        }
        val handler = CrashDiagnosticsUncaughtHandler(failingStore) { _, _ -> delegates.incrementAndGet() }
        handler.uncaughtException(Thread.currentThread(), RuntimeException("boom"))
        assertEquals(1, delegates.get())

        val ioFailStore = object : StubCrashStore(enabled = true) {
            override fun writeRecordDuringCrash(record: CrashDiagnosticRecord, expectedGeneration: Long): Boolean {
                throw RuntimeException(IOException("disk full"))
            }
        }
        val ioHandler = CrashDiagnosticsUncaughtHandler(ioFailStore) { _, _ -> delegates.incrementAndGet() }
        ioHandler.uncaughtException(Thread.currentThread(), RuntimeException("boom2"))
        assertEquals(2, delegates.get())
    }

    @Test
    fun `二重発火と並行クラッシュ時に書込を1回に抑止し全件を既存ハンドラへ委譲する`() {
        val delegates = AtomicInteger(0)
        val writeCount = AtomicInteger(0)
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        lateinit var handler: CrashDiagnosticsUncaughtHandler

        val racingStore = object : StubCrashStore(enabled = true) {
            override fun writeRecordDuringCrash(record: CrashDiagnosticRecord, expectedGeneration: Long): Boolean {
                writeCount.incrementAndGet()
                entered.countDown()
                handler.uncaughtException(Thread.currentThread(), IllegalArgumentException("reentrant"))
                release.await(2, TimeUnit.SECONDS)
                return true
            }
        }
        handler = CrashDiagnosticsUncaughtHandler(racingStore) { _, _ -> delegates.incrementAndGet() }

        val first = Thread { handler.uncaughtException(Thread.currentThread(), IllegalStateException("t1")) }
        first.start()
        assertTrue(entered.await(2, TimeUnit.SECONDS))

        val second = Thread { handler.uncaughtException(Thread.currentThread(), IllegalStateException("t2")) }
        second.start()
        second.join(2_000)

        release.countDown()
        first.join(2_000)

        assertEquals(1, writeCount.get())
        assertEquals(3, delegates.get())
    }

    @Test
    fun `削除や無効化後の古い世代によるクラッシュ書込は復活しない`() {
        val dir = File(tempFolder.root, "diag_gen")
        val store = FileCrashDiagnosticsStore(dir, "1.12.0", 34)
        assertTrue(store.setEnabled(true).isSuccess)

        val oldGen = store.currentGeneration()
        assertTrue(store.deleteRecord().isSuccess)
        assertFalse(store.writeRecordDuringCrash(createSyntheticCrashDiagnosticSample("1.12.0", 34), oldGen))
        assertEquals(CrashRecordReadResult.Empty, store.readRecord())

        val genBeforeDisable = store.currentGeneration()
        assertTrue(store.setEnabled(false).isSuccess)
        assertFalse(store.writeRecordDuringCrash(createSyntheticCrashDiagnosticSample("1.12.0", 34), genBeforeDisable))
        assertEquals(CrashRecordReadResult.Empty, store.readRecord())
    }

    @Test
    fun `同一storeへのinstallは二重ラップしない`() {
        val original = Thread.getDefaultUncaughtExceptionHandler()
        try {
            val base = Thread.UncaughtExceptionHandler { _, _ -> }
            Thread.setDefaultUncaughtExceptionHandler(base)
            val store = StubCrashStore(enabled = false)
            val h1 = CrashDiagnosticsUncaughtHandler.install(store)
            val h2 = CrashDiagnosticsUncaughtHandler.install(store)
            assertTrue(h1 === h2)
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(original)
        }
    }

    private open class StubCrashStore(private var enabled: Boolean) : CrashDiagnosticsStore {
        override val appVersion: String = "1.12.0"
        override val apiLevel: Int = 34
        override fun currentGeneration(): Long = 0L
        override fun isEnabled(): Boolean = enabled
        override fun pendingFailure(): CrashDiagnosticsPendingFailure? = null
        override fun setEnabled(enabled: Boolean): Result<Unit> {
            this.enabled = enabled
            return Result.success(Unit)
        }
        override fun readRecord(): CrashRecordReadResult = CrashRecordReadResult.Empty
        override fun writeRecordDuringCrash(record: CrashDiagnosticRecord, expectedGeneration: Long): Boolean = true
        override fun writeRecord(record: CrashDiagnosticRecord): Result<Unit> = Result.success(Unit)
        override fun deleteRecord(): Result<Unit> = Result.success(Unit)
        override fun clearOnSessionChange(): Result<Unit> = Result.success(Unit)
    }
}
