package com.github.stm7128.hycohyco.data.backup

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.work.ListenableWorker
import com.github.stm7128.hycohyco.data.local.AutoBackupPreferencesDataSource
import com.github.stm7128.hycohyco.domain.model.AutoBackupSettings
import com.github.stm7128.hycohyco.domain.model.AutoBackupStatus
import com.github.stm7128.hycohyco.domain.util.DateTimeFormatters
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [AutoBackupExecutor] の書込失敗・キャンセル時清掃、[AutoBackupWorker] の権限失効解除、
 * 秒精度ファイル名・命名規則検証・DataStore strict 読込の単体テスト。
 */
class AutoBackupExecutorTest {

    @Test
    fun `writeAutoBackupDocumentは書込失敗時に未完成ファイルを削除して例外を再送出する`() = runTest {
        var deleted = false
        val failingStream = object : OutputStream() {
            override fun write(b: Int) = throw IOException("no space")
        }

        val thrown = try {
            writeAutoBackupDocument(
                bytes = byteArrayOf(1, 2, 3),
                openStream = { failingStream },
                deleteIncomplete = { deleted = true },
            )
            null
        } catch (e: IOException) {
            e
        }

        assertTrue(thrown is IOException)
        assertTrue(deleted)
    }

    @Test
    fun `writeAutoBackupDocumentはキャンセル時にも未完成ファイルを削除して再送出する`() = runTest {
        var deleted = false
        val cancellingStream = object : OutputStream() {
            override fun write(b: Int) = throw CancellationException("cancelled")
        }

        val thrown = try {
            writeAutoBackupDocument(
                bytes = byteArrayOf(1, 2, 3),
                openStream = { cancellingStream },
                deleteIncomplete = { deleted = true },
            )
            null
        } catch (e: CancellationException) {
            e
        }

        assertTrue(thrown is CancellationException)
        assertTrue(deleted)
    }

    @Test
    fun `writeAutoBackupDocumentは成功時に未完成ファイル削除を行わず全バイトを書き込む`() = runTest {
        var deleted = false
        val output = ByteArrayOutputStream()
        val payload = """{"version":1}""".encodeToByteArray()

        writeAutoBackupDocument(
            bytes = payload,
            openStream = { output },
            deleteIncomplete = { deleted = true },
        )

        assertFalse(deleted)
        assertArrayEquals(payload, output.toByteArray())
    }

    @Test
    fun `AutoBackupWorkerはPERMISSION_LOST時に周期ジョブを解除してfailureを返す`() = runTest {
        var cancelled = false
        val result = AutoBackupWorker.executeAutoBackupWorker(
            isConfiguredAndEnabled = true,
            runAttemptCount = 0,
            execute = { AutoBackupStatus.PERMISSION_LOST },
            cancelPeriodic = { cancelled = true },
        )
        assertTrue(cancelled)
        assertEquals(ListenableWorker.Result.failure(), result)
    }

    @Test
    fun `AutoBackupWorkerはSUCCESSや無効時には周期ジョブを解除しない`() = runTest {
        var cancelled = false
        val successResult = AutoBackupWorker.executeAutoBackupWorker(
            isConfiguredAndEnabled = true,
            runAttemptCount = 0,
            execute = { AutoBackupStatus.SUCCESS },
            cancelPeriodic = { cancelled = true },
        )
        assertFalse(cancelled)
        assertEquals(ListenableWorker.Result.success(), successResult)

        val disabledResult = AutoBackupWorker.executeAutoBackupWorker(
            isConfiguredAndEnabled = false,
            runAttemptCount = 0,
            execute = { error("無効時は実行されない") },
            cancelPeriodic = { cancelled = true },
        )
        assertFalse(cancelled)
        assertEquals(ListenableWorker.Result.success(), disabledResult)
    }

    @Test
    fun `settingsStrictはIOExceptionを握りつぶさず伝播する`() = runTest {
        val dataSource = AutoBackupPreferencesDataSource(FailingReadDataStore())
        assertEquals(AutoBackupSettings(), dataSource.settings.first())
        val thrown = try {
            dataSource.settingsStrict.first()
            null
        } catch (e: IOException) {
            e
        }
        assertTrue(thrown is IOException)
    }

    @Test
    fun `秒精度バックアップ日時フォーマットと厳格命名規則が整合する`() {
        val millis = 1_766_900_123_000L
        val expected = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss", Locale.ROOT)
            .withZone(ZoneId.systemDefault())
            .format(Instant.ofEpochMilli(millis))
        assertEquals(expected, DateTimeFormatters.formatEpochMillisForBackup(millis))
        assertEquals("backup", DateTimeFormatters.formatEpochMillisForBackup(0L))

        assertTrue(AutoBackupSettings.isAutoBackupFileName("hycohyco_auto_backup_20261228_1815.json"))
        assertTrue(AutoBackupSettings.isAutoBackupFileName("hycohyco_auto_backup_20261228_181530.json"))
        assertFalse(AutoBackupSettings.isAutoBackupFileName("hycohyco_auto_backup_.json"))
        assertFalse(AutoBackupSettings.isAutoBackupFileName("hycohyco_auto_backup_notes.json"))
        assertFalse(AutoBackupSettings.isAutoBackupFileName("hycohyco_auto_backup_20261228_181530_copy.json"))
        assertFalse(AutoBackupSettings.isAutoBackupFileName("hycohyco_auto_backup_20261228_12.json"))
        assertFalse(AutoBackupSettings.isAutoBackupFileName("hycohyco_backup_20261228_181530.json"))
    }

    private class FailingReadDataStore : DataStore<Preferences> {
        override val data: Flow<Preferences> = flow { throw IOException("corrupted") }
        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
            emptyPreferences()
    }
}
