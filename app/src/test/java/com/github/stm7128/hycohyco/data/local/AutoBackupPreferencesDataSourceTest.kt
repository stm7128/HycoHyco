package com.github.stm7128.hycohyco.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.github.stm7128.hycohyco.domain.model.AutoBackupInterval
import com.github.stm7128.hycohyco.domain.model.AutoBackupSettings
import com.github.stm7128.hycohyco.domain.model.AutoBackupStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [AutoBackupPreferencesDataSource] の永続化・権限失効回復・既定値テスト
 */
class AutoBackupPreferencesDataSourceTest {

    @Test
    fun `フォルダ・間隔・世代数・最終結果の永続化と権限失効リセットが正しく動作する`() = runBlocking {
        val dataSource = AutoBackupPreferencesDataSource(InMemoryPreferencesDataStore())

        val initial = dataSource.settings.first()
        assertFalse(initial.enabled)
        assertEquals(AutoBackupInterval.OFF, initial.interval)
        assertEquals(AutoBackupSettings.DEFAULT_MAX_GENERATIONS, initial.maxGenerations)
        assertEquals(AutoBackupStatus.IDLE, initial.lastStatus)

        dataSource.setFolder("content://tree/backup", "HycoBackups")
        dataSource.setInterval(AutoBackupInterval.EVERY_3_DAYS)
        dataSource.setMaxGenerations(10)
        val configured = dataSource.settings.first()
        assertTrue(configured.isConfiguredAndEnabled)
        assertEquals("HycoBackups", configured.folderDisplayName)
        assertEquals(10, configured.maxGenerations)

        dataSource.recordRunResult(1_700_000_000_000L, AutoBackupStatus.PERMISSION_LOST, "権限失効")
        assertEquals(AutoBackupStatus.PERMISSION_LOST, dataSource.settings.first().lastStatus)

        // フォルダ再選択で権限失効状態が解消される
        dataSource.setFolder("content://tree/backup2", "HycoBackups2")
        assertEquals(AutoBackupStatus.IDLE, dataSource.settings.first().lastStatus)
        assertEquals("", dataSource.settings.first().lastMessage)

        // 選択肢外の世代数は既定値へ正規化される
        dataSource.setMaxGenerations(99)
        assertEquals(AutoBackupSettings.DEFAULT_MAX_GENERATIONS, dataSource.settings.first().maxGenerations)

        // OFF 指定で enabled も false になる
        dataSource.setInterval(AutoBackupInterval.OFF)
        assertFalse(dataSource.settings.first().enabled)

        // クリアで全設定リセット
        dataSource.clearFolder()
        val cleared = dataSource.settings.first()
        assertEquals("", cleared.treeUri)
        assertEquals("", cleared.folderDisplayName)
        assertFalse(cleared.isConfiguredAndEnabled)
    }

    private class InMemoryPreferencesDataStore : DataStore<Preferences> {
        private val mutex = Mutex()
        private val flow = MutableStateFlow(emptyPreferences())
        override val data: Flow<Preferences> = flow
        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
            mutex.withLock { transform(flow.value).also { flow.value = it } }
    }
}
