package com.github.stm7128.hycohyco.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import com.github.stm7128.hycohyco.domain.model.TagWatchSortOption
import com.github.stm7128.hycohyco.domain.model.WatchedTagMutationResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchedTagPreferencesDataSourceTest {

    @Test
    fun `タグの追加・並び替え・削除・破損JSON回復・ソート永続化が正しく動作する`() = runBlocking {
        val store = InMemoryPreferencesDataStore()
        val dataSource = WatchedTagPreferencesDataSource(store)

        assertTrue(dataSource.watchedTags.first().isEmpty())
        assertEquals(TagWatchSortOption.NEWEST, dataSource.sortOption.first())

        assertTrue(dataSource.addTag("VOCALOID") is WatchedTagMutationResult.Added)
        assertTrue(dataSource.addTag("ゲーム") is WatchedTagMutationResult.Added)
        assertTrue(dataSource.addTag("vocaloid") is WatchedTagMutationResult.AlreadyExists)
        assertEquals(listOf("VOCALOID", "ゲーム"), dataSource.watchedTags.first())

        dataSource.moveTag(1, 0)
        assertEquals(listOf("ゲーム", "VOCALOID"), dataSource.watchedTags.first())

        dataSource.toggleTag("ゲーム")
        assertEquals(listOf("VOCALOID"), dataSource.watchedTags.first())

        dataSource.setSortOption(TagWatchSortOption.MOST_LIKED)
        assertEquals(TagWatchSortOption.MOST_LIKED, dataSource.sortOption.first())

        // 破損JSONが混入してもクラッシュせず空リストへ回復する
        store.edit { it[WatchedTagPreferencesDataSource.PreferencesKeys.KEY_WATCHED_TAGS_JSON] = "{broken" }
        assertTrue(dataSource.watchedTags.first().isEmpty())
    }

    private class InMemoryPreferencesDataStore : DataStore<Preferences> {
        private val mutex = Mutex()
        private val flow = MutableStateFlow(emptyPreferences())
        override val data: Flow<Preferences> = flow
        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
            mutex.withLock { transform(flow.value).also { flow.value = it } }
    }
}
