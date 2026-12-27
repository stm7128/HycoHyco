package com.github.stm7128.hycohyco.data.backup

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.github.stm7128.hycohyco.data.local.NgPreferencesDataSource
import com.github.stm7128.hycohyco.data.local.PlayerPreferencesDataSource
import com.github.stm7128.hycohyco.data.local.ThemePreferencesDataSource
import com.github.stm7128.hycohyco.domain.model.HomeMode
import com.github.stm7128.hycohyco.domain.model.HomeTabLayout
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BackupHomeTabLayoutTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Test
    fun `旧形式バックアップ復元時は端末のタブ配置を維持し起動先を補正する`() = runBlocking<Unit> {
        val store = InMemoryPreferencesDataStore()
        val themePrefs = ThemePreferencesDataSource(store)
        val playerPrefs = PlayerPreferencesDataSource(store)
        val ngPrefs = NgPreferencesDataSource(store)

        val localLayout = HomeTabLayout.resolve(
            orderedModes = listOf(HomeMode.SHORTS, HomeMode.RECOMMEND, HomeMode.FOLLOW, HomeMode.RANKING),
            hiddenModes = setOf(HomeMode.FOLLOW),
            defaultHomeMode = HomeMode.SHORTS,
        )
        assertTrue(themePrefs.saveHomeTabLayout(localLayout).isSuccess)

        // 旧バックアップは homeTabOrder / hiddenHomeTabs を持たず未知フィールドを含む場合がある
        val legacyJson = """
            {
              "version": 1,
              "themeSettings": {
                "themeMode": "MATERIAL_YOU",
                "defaultHomeMode": "FOLLOW",
                "legacyExtraField": "ignored"
              }
            }
        """.trimIndent()
        val prepared = decodePreparedBackupForImport(json, legacyJson.length.toLong()) {
            legacyJson.byteInputStream()
        }
        assertNull(prepared.root.themeSettings.homeTabOrder)
        assertNull(prepared.root.themeSettings.hiddenHomeTabs)

        BackupPreferencesCoordinator.applyWithSnapshot(
            themePreferences = themePrefs,
            playerPreferences = playerPrefs,
            ngPreferences = ngPrefs,
            root = prepared.root,
            compiledRegexes = prepared.compiledNgRegexes,
            sections = prepared.presentSections,
        )

        val restored = themePrefs.themeSettings.first().homeTabLayout
        // 端末配置を維持し、非表示の FOLLOW は表示先頭 SHORTS へ補正される
        assertEquals(localLayout.orderedModes, restored.orderedModes)
        assertEquals(localLayout.hiddenModes, restored.hiddenModes)
        assertEquals(HomeMode.SHORTS, restored.defaultHomeMode)
    }

    @Test
    fun `片方だけのタブ配置は適用を見送り両項目ありの新形式は往復とロールバックできる`() = runBlocking<Unit> {
        val store = InMemoryPreferencesDataStore()
        val themePrefs = ThemePreferencesDataSource(store)
        val playerPrefs = PlayerPreferencesDataSource(store)
        val ngPrefs = NgPreferencesDataSource(store)

        // 初期状態に端末配置を設定
        val initialLayout = HomeTabLayout.resolve(
            orderedModes = listOf(HomeMode.RECOMMEND, HomeMode.SHORTS, HomeMode.RANKING, HomeMode.FOLLOW),
            hiddenModes = setOf(HomeMode.RANKING),
            defaultHomeMode = HomeMode.RECOMMEND,
        )
        assertTrue(themePrefs.saveHomeTabLayout(initialLayout).isSuccess)

        // 片方（homeTabOrder のみ）しかないバックアップでは配置を変更しない
        val partialJson = """
            {
              "version": 1,
              "themeSettings": {
                "homeTabOrder": ["FOLLOW", "RANKING"],
                "defaultHomeMode": "RANKING"
              }
            }
        """.trimIndent()
        val partialPrepared = decodePreparedBackupForImport(json, partialJson.length.toLong()) {
            partialJson.byteInputStream()
        }
        BackupPreferencesCoordinator.applyWithSnapshot(
            themePreferences = themePrefs,
            playerPreferences = playerPrefs,
            ngPreferences = ngPrefs,
            root = partialPrepared.root,
            compiledRegexes = partialPrepared.compiledNgRegexes,
            sections = partialPrepared.presentSections,
        )
        assertEquals(initialLayout, themePrefs.themeSettings.first().homeTabLayout)

        // 両項目ある新形式は不明 ID・重複を正規化して復元し、ロールバックで元の配置へ戻る
        val fullLayout = HomeTabLayout.resolve(
            orderedModes = listOf(HomeMode.FOLLOW, HomeMode.SHORTS, HomeMode.RECOMMEND, HomeMode.RANKING),
            hiddenModes = emptySet(),
            defaultHomeMode = HomeMode.FOLLOW,
        )
        val exportRoot = BackupRootDto(
            themeSettings = BackupThemeDto(
                defaultHomeMode = fullLayout.defaultHomeMode.name,
                homeTabOrder = fullLayout.orderedModes.map { it.name },
                hiddenHomeTabs = fullLayout.hiddenModes.map { it.name },
            )
        )
        val (bytes, _) = encodeBackupForExportWithReport(json, exportRoot, emptyList())
        val rawJson = bytes.decodeToString()
        assertTrue(rawJson.contains("homeTabOrder"))
        assertTrue(rawJson.contains("hiddenHomeTabs"))

        val reimported = decodePreparedBackupForImport(json, bytes.size.toLong()) { bytes.inputStream() }
        val snapshot = BackupPreferencesCoordinator.applyWithSnapshot(
            themePreferences = themePrefs,
            playerPreferences = playerPrefs,
            ngPreferences = ngPrefs,
            root = reimported.root,
            compiledRegexes = reimported.compiledNgRegexes,
            sections = reimported.presentSections,
        )
        assertEquals(fullLayout, themePrefs.themeSettings.first().homeTabLayout)

        snapshot.rollback()
        assertEquals(initialLayout, themePrefs.themeSettings.first().homeTabLayout)
    }

    @Test
    fun `未設定状態からの復元ロールバックで新規キーを削除し一時ファイル再読込と過剰配列拒否が動く`() = runBlocking<Unit> {
        val store = InMemoryPreferencesDataStore()
        val themePrefs = ThemePreferencesDataSource(store)
        val playerPrefs = PlayerPreferencesDataSource(store)
        val ngPrefs = NgPreferencesDataSource(store)

        val incomingJson = """
            {
              "version": 1,
              "themeSettings": {
                "homeTabOrder": ["UNKNOWN", "SHORTS", "FOLLOW", "SHORTS"],
                "hiddenHomeTabs": ["UNKNOWN", "FOLLOW"],
                "defaultHomeMode": "FOLLOW"
              }
            }
        """.trimIndent()
        val prepared = decodePreparedBackupForImport(json, incomingJson.length.toLong()) {
            incomingJson.byteInputStream()
        }
        val snapshot = BackupPreferencesCoordinator.applyWithSnapshot(
            themePreferences = themePrefs,
            playerPreferences = playerPrefs,
            ngPreferences = ngPrefs,
            root = prepared.root,
            compiledRegexes = prepared.compiledNgRegexes,
            sections = prepared.presentSections,
        )
        val applied = themePrefs.themeSettings.first().homeTabLayout
        assertEquals(
            listOf(HomeMode.SHORTS, HomeMode.FOLLOW, HomeMode.RECOMMEND, HomeMode.RANKING, HomeMode.TAG_WATCH),
            applied.orderedModes,
        )
        assertEquals(setOf(HomeMode.FOLLOW), applied.hiddenModes)
        assertEquals(HomeMode.SHORTS, applied.defaultHomeMode)

        snapshot.rollback()
        val rawPrefs = store.data.first()
        assertFalse(rawPrefs.contains(stringPreferencesKey("home_tab_order")))
        assertFalse(rawPrefs.contains(stringSetPreferencesKey("home_tab_hidden")))
        assertFalse(rawPrefs.contains(stringPreferencesKey("default_home_mode")))

        // 一時ファイル DataStore への復元後に再起動相当で読み直せること
        val file = File(tempFolder.root, "backup_persist.preferences_pb")
        val job1 = SupervisorJob()
        val scope1 = CoroutineScope(Dispatchers.IO + job1)
        try {
            val fileStore = PreferenceDataStoreFactory.create(scope = scope1) { file }
            BackupPreferencesCoordinator.applyWithSnapshot(
                themePreferences = ThemePreferencesDataSource(fileStore),
                playerPreferences = PlayerPreferencesDataSource(fileStore),
                ngPreferences = NgPreferencesDataSource(fileStore),
                root = prepared.root,
                compiledRegexes = prepared.compiledNgRegexes,
                sections = prepared.presentSections,
            )
        } finally {
            job1.cancelAndJoin()
        }
        val job2 = SupervisorJob()
        val scope2 = CoroutineScope(Dispatchers.IO + job2)
        try {
            val reopenedStore = PreferenceDataStoreFactory.create(scope = scope2) { file }
            assertEquals(applied, ThemePreferencesDataSource(reopenedStore).themeSettings.first().homeTabLayout)
        } finally {
            job2.cancelAndJoin()
        }

        val oversizedOrder = List(MAX_BACKUP_HOME_TAB_ITEMS + 1) { "\"RECOMMEND\"" }.joinToString(",")
        val oversizedJson = """{"version":1,"themeSettings":{"homeTabOrder":[$oversizedOrder],"hiddenHomeTabs":[]}}"""
        assertThrows(IllegalArgumentException::class.java) {
            decodePreparedBackupForImport(json, oversizedJson.length.toLong()) { oversizedJson.byteInputStream() }
        }
    }

    private class InMemoryPreferencesDataStore : DataStore<Preferences> {
        private val mutex = Mutex()
        private val flow = MutableStateFlow(emptyPreferences())
        override val data: Flow<Preferences> = flow

        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
            return mutex.withLock {
                val updated = transform(flow.value)
                flow.value = updated
                updated
            }
        }
    }
}
