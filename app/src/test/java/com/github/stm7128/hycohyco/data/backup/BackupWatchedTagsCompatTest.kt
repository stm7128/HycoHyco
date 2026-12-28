package com.github.stm7128.hycohyco.data.backup

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.github.stm7128.hycohyco.data.local.NgPreferencesDataSource
import com.github.stm7128.hycohyco.data.local.PlayerPreferencesDataSource
import com.github.stm7128.hycohyco.data.local.ThemePreferencesDataSource
import com.github.stm7128.hycohyco.data.local.WatchedTagPreferencesDataSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupWatchedTagsCompatTest {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Test
    fun `旧バックアップJSONにwatchedTagsが無くても既存タグを破壊せず読み込める`() = runBlocking {
        val store = InMemoryPreferencesDataStore()
        val watchedPrefs = WatchedTagPreferencesDataSource(store)
        watchedPrefs.replaceTags(listOf("既存タグ"))

        val legacyJson = """{"version":1,"themeSettings":{"themeMode":"HYPER_OS"}}"""
        val prepared = decodePreparedBackupForImport(json, legacyJson.length.toLong()) {
            legacyJson.byteInputStream()
        }
        assertFalse(prepared.presentSections.watchedTags)
        assertFalse(prepared.hasWatchedTags)
        assertTrue(prepared.root.watchedTags.isEmpty())

        BackupPreferencesCoordinator.applyWithSnapshot(
            themePreferences = ThemePreferencesDataSource(store),
            playerPreferences = PlayerPreferencesDataSource(store),
            ngPreferences = NgPreferencesDataSource(store),
            root = prepared.root,
            compiledRegexes = prepared.compiledNgRegexes,
            sections = prepared.presentSections,
            watchedTagPreferences = watchedPrefs,
        )
        assertEquals(listOf("既存タグ"), watchedPrefs.watchedTags.first())
    }

    @Test
    fun `watchedTagsを含むバックアップJSONは正規化・重複排除して復元される`() = runBlocking {
        val store = InMemoryPreferencesDataStore()
        val watchedPrefs = WatchedTagPreferencesDataSource(store)

        val backupJson = """{"version":1,"themeSettings":{"themeMode":"HYPER_OS"},"watchedTags":["  Vocaloid ","vocaloid","ゲーム",""]}"""
        val prepared = decodePreparedBackupForImport(json, backupJson.length.toLong()) {
            backupJson.byteInputStream()
        }
        assertTrue(prepared.presentSections.watchedTags)
        assertTrue(prepared.hasWatchedTags)
        assertEquals(listOf("Vocaloid", "ゲーム"), prepared.root.watchedTags)

        BackupPreferencesCoordinator.applyWithSnapshot(
            themePreferences = ThemePreferencesDataSource(store),
            playerPreferences = PlayerPreferencesDataSource(store),
            ngPreferences = NgPreferencesDataSource(store),
            root = prepared.root,
            compiledRegexes = prepared.compiledNgRegexes,
            sections = prepared.presentSections,
            watchedTagPreferences = watchedPrefs,
        )
        assertEquals(listOf("Vocaloid", "ゲーム"), watchedPrefs.watchedTags.first())
    }

    @Test
    fun `watchedTags未選択時は他のセクションを復元しても既存ウォッチタグを維持する`() = runBlocking {
        val store = InMemoryPreferencesDataStore()
        val watchedPrefs = WatchedTagPreferencesDataSource(store)
        watchedPrefs.replaceTags(listOf("既存タグ"))

        val backupJson = """{"version":1,"playlists":[{"id":"p1","title":"P","items":[{"videoId":"sm9"}]}],"watchedTags":["上書きタグ"]}"""
        val prepared = decodePreparedBackupForImport(json, backupJson.length.toLong()) {
            backupJson.byteInputStream()
        }
        assertTrue(prepared.presentSections.watchedTags)
        assertTrue(prepared.presentSections.playlists)

        val playlistsOnly = BackupImportSections.NONE.copy(playlists = true)
        val effective = prepared.presentSections.intersect(playlistsOnly)
        assertFalse(effective.watchedTags)
        assertTrue(effective.playlists)

        BackupPreferencesCoordinator.applyWithSnapshot(
            themePreferences = ThemePreferencesDataSource(store),
            playerPreferences = PlayerPreferencesDataSource(store),
            ngPreferences = NgPreferencesDataSource(store),
            root = prepared.root,
            compiledRegexes = prepared.compiledNgRegexes,
            sections = effective,
            watchedTagPreferences = watchedPrefs,
        )
        assertEquals(listOf("既存タグ"), watchedPrefs.watchedTags.first())
    }

    @Test
    fun `watchedTagsのみを含む部分JSONもプレビューと復元ができる`() = runBlocking {
        val store = InMemoryPreferencesDataStore()
        val watchedPrefs = WatchedTagPreferencesDataSource(store)

        val onlyWatchedTagsJson = """{"version":1,"watchedTags":["VOCALOID","解説動画"]}"""
        val prepared = decodePreparedBackupForImport(json, onlyWatchedTagsJson.encodeToByteArray().size.toLong()) {
            onlyWatchedTagsJson.byteInputStream()
        }
        assertTrue(prepared.presentSections.watchedTags)
        assertFalse(prepared.presentSections.themeSettings)
        assertFalse(prepared.presentSections.playlists)
        assertTrue(prepared.presentSections.hasAnySelected)

        val preview = buildBackupImportPreview(prepared)
        assertEquals(2, preview.watchedTagCount)
        val rows = buildBackupImportConfirmRows(preview, preview.presentSections)
        assertEquals(9, rows.size)
        val watchedRow = rows.first { it.kind == BackupImportSectionKind.WATCHED_TAGS }
        assertTrue(watchedRow.present)
        assertTrue(watchedRow.checked)
        assertEquals("2 件", watchedRow.detail)

        BackupPreferencesCoordinator.applyWithSnapshot(
            themePreferences = ThemePreferencesDataSource(store),
            playerPreferences = PlayerPreferencesDataSource(store),
            ngPreferences = NgPreferencesDataSource(store),
            root = prepared.root,
            compiledRegexes = prepared.compiledNgRegexes,
            sections = preview.presentSections,
            watchedTagPreferences = watchedPrefs,
        )
        assertEquals(listOf("VOCALOID", "解説動画"), watchedPrefs.watchedTags.first())
    }

    private class InMemoryPreferencesDataStore : DataStore<Preferences> {
        private val mutex = Mutex()
        private val flow = MutableStateFlow(emptyPreferences())
        override val data: Flow<Preferences> = flow
        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
            mutex.withLock { transform(flow.value).also { flow.value = it } }
    }
}
