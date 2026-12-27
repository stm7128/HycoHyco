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
            hasWatchedTags = prepared.hasWatchedTags,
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
            hasWatchedTags = prepared.hasWatchedTags,
        )
        assertEquals(listOf("Vocaloid", "ゲーム"), watchedPrefs.watchedTags.first())
    }

    private class InMemoryPreferencesDataStore : DataStore<Preferences> {
        private val mutex = Mutex()
        private val flow = MutableStateFlow(emptyPreferences())
        override val data: Flow<Preferences> = flow
        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
            mutex.withLock { transform(flow.value).also { flow.value = it } }
    }
}
