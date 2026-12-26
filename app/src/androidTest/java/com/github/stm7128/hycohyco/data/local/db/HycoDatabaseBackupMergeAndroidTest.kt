package com.github.stm7128.hycohyco.data.local.db

import android.content.Context
import android.net.Uri
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.stm7128.hycohyco.data.backup.BackupManager
import com.github.stm7128.hycohyco.data.backup.BackupNgDto
import com.github.stm7128.hycohyco.data.backup.BackupPlaylistDto
import com.github.stm7128.hycohyco.data.backup.BackupPlaylistItemDto
import com.github.stm7128.hycohyco.data.backup.BackupRootDto
import com.github.stm7128.hycohyco.data.backup.BackupSearchHistoryDto
import com.github.stm7128.hycohyco.data.backup.BackupThemeDto
import com.github.stm7128.hycohyco.data.local.NgPreferencesDataSource
import com.github.stm7128.hycohyco.data.local.PlayerPreferencesDataSource
import com.github.stm7128.hycohyco.data.local.ThemePreferencesDataSource
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.domain.model.LocalPlaylist
import com.github.stm7128.hycohyco.domain.model.PlaylistVideoItem
import com.github.stm7128.hycohyco.domain.repository.LibraryRepository
import java.io.File
import java.io.IOException
import java.lang.reflect.Proxy
import kotlinx.coroutines.CompletableJob
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HycoDatabaseBackupMergeAndroidTest {

    private lateinit var context: Context
    private lateinit var dbName: String
    private lateinit var dbHelper: HycoDatabaseHelper
    private lateinit var scopeJob: CompletableJob
    private lateinit var scope: CoroutineScope
    private lateinit var preferencesFile: File
    private lateinit var backupFile: File
    private val json = Json { ignoreUnknownKeys = true }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        dbName = "test_hycohyco_merge_${System.nanoTime()}.db"
        dbHelper = HycoDatabaseHelper(context, dbName)
        scopeJob = SupervisorJob()
        scope = CoroutineScope(Dispatchers.IO + scopeJob)
        preferencesFile = File(context.cacheDir, "$dbName.preferences_pb")
        backupFile = File.createTempFile("hyco-merge-", ".json", context.cacheDir)
    }

    @After
    fun tearDown() {
        runBlocking { scopeJob.cancelAndJoin() }
        dbHelper.close()
        context.deleteDatabase(dbName)
        preferencesFile.delete()
        backupFile.delete()
    }

    @Test
    fun `SQLite復元失敗時はDataStore対象キーだけを巻き戻しロールバック失敗時は明示エラーを返す`() = runBlocking {
        val baseStore = PreferenceDataStoreFactory.create(scope = scope) { preferencesFile }
        val unrelatedKey = stringPreferencesKey("update_unrelated")
        baseStore.edit { it[unrelatedKey] = "stay" }
        val themePrefs = ThemePreferencesDataSource(baseStore)
        themePrefs.setThemeMode(AppThemeMode.HYPER_OS)

        dbHelper.writableDatabase.execSQL(
            """
            CREATE TRIGGER reject_search BEFORE INSERT ON ${HycoDatabaseHelper.TABLE_SEARCH_HISTORY}
            BEGIN SELECT RAISE(ABORT, 'DB復元失敗'); END
            """.trimIndent()
        )
        backupFile.writeText(
            json.encodeToString(
                BackupRootDto(
                    themeSettings = BackupThemeDto(themeMode = AppThemeMode.MATERIAL_YOU.name),
                    ngConfig = BackupNgDto(ngWords = listOf("NG")),
                    searchHistory = listOf(BackupSearchHistoryDto(keyword = "fail")),
                )
            )
        )

        val manager = BackupManager(
            dbHelper = dbHelper,
            themePreferences = themePrefs,
            playerPreferences = PlayerPreferencesDataSource(baseStore),
            ngPreferences = NgPreferencesDataSource(baseStore),
        )
        val result = manager.importBackup(context, Uri.fromFile(backupFile))
        assertTrue(result.isFailure)
        assertEquals(AppThemeMode.HYPER_OS, themePrefs.themeSettings.first().themeMode)
        assertEquals("stay", baseStore.data.first()[unrelatedKey])

        var edits = 0
        val failOnRollbackStore = object : DataStore<Preferences> by baseStore {
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
                edits++
                if (edits >= 2) throw IOException("巻き戻し不可")
                return baseStore.updateData(transform)
            }
        }
        val rollbackFailManager = BackupManager(
            dbHelper = dbHelper,
            themePreferences = ThemePreferencesDataSource(failOnRollbackStore),
            playerPreferences = PlayerPreferencesDataSource(failOnRollbackStore),
            ngPreferences = NgPreferencesDataSource(failOnRollbackStore),
        )
        val rollbackFailResult = rollbackFailManager.importBackup(context, Uri.fromFile(backupFile))
        assertTrue(rollbackFailResult.exceptionOrNull()?.message?.contains("ロールバックにも失敗") == true)
    }

    @Test
    fun `マージ復元は2回連続でべき等であり通知失敗時は復元成功のまま通知フラグを返す`() = runBlocking {
        val baseStore = PreferenceDataStoreFactory.create(scope = scope) { preferencesFile }
        dbHelper.insertPlaylist(LocalPlaylist(id = "pl1", title = "既存", createdAt = 10L, updatedAt = 10L))
        dbHelper.insertPlaylistItem(PlaylistVideoItem("pl1", "sm1", "ローカル1", "", 10_000L, orderIndex = 0, addedAt = 1L))
        dbHelper.insertPlaylistItem(PlaylistVideoItem("pl1", "sm2", "ローカル2", "", 10_000L, orderIndex = 1, addedAt = 2L))

        val dto = BackupRootDto(
            playlists = listOf(
                BackupPlaylistDto(
                    id = "pl1",
                    title = "同期済み",
                    createdAt = 10L,
                    updatedAt = 20L,
                    items = listOf(
                        BackupPlaylistItemDto(videoId = "sm2", title = "上書き2", orderIndex = 0),
                        BackupPlaylistItemDto(videoId = "sm3", title = "新規3", orderIndex = 1),
                    ),
                ),
                BackupPlaylistDto(id = "", title = "旧形式", items = listOf(BackupPlaylistItemDto(videoId = "sm9"))),
            )
        )
        backupFile.writeText(json.encodeToString(dto))

        val failingNotifyRepo = Proxy.newProxyInstance(
            LibraryRepository::class.java.classLoader,
            arrayOf(LibraryRepository::class.java),
        ) { _, method, _ ->
            if (method.name == "notifyDataChanged") error("通知失敗") else error("想定外: ${method.name}")
        } as LibraryRepository

        val manager = BackupManager(
            dbHelper = dbHelper,
            themePreferences = ThemePreferencesDataSource(baseStore),
            playerPreferences = PlayerPreferencesDataSource(baseStore),
            ngPreferences = NgPreferencesDataSource(baseStore),
            libraryRepository = failingNotifyRepo,
        )

        val firstSummary = manager.importBackup(context, Uri.fromFile(backupFile)).getOrThrow()
        assertTrue(firstSummary.notifyFailed)
        val secondSummary = manager.importBackup(context, Uri.fromFile(backupFile)).getOrThrow()
        assertEquals(2, secondSummary.playlistCount)
        assertEquals(2, dbHelper.getAllPlaylists().size)

        val items = dbHelper.getPlaylistVideos("pl1")
        assertEquals(listOf("sm2", "sm3", "sm1"), items.map { it.videoId })
        assertEquals(listOf(0, 1, 2), items.map { it.orderIndex })
    }
}
