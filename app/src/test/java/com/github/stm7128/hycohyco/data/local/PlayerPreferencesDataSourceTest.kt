package com.github.stm7128.hycohyco.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerPreferencesDataSourceTest {

    @Test
    fun `スリープタイマーのカスタム分数が既定20分で永続化と1から180分クランプされる`() = runBlocking {
        val store = InMemoryPreferencesDataStore()
        val dataSource = PlayerPreferencesDataSource(store)

        assertEquals(DEFAULT_SLEEP_TIMER_CUSTOM_MINUTES, dataSource.sleepTimerCustomMinutes.first())

        dataSource.setSleepTimerCustomMinutes(35)
        assertEquals(35, dataSource.sleepTimerCustomMinutes.first())

        dataSource.setSleepTimerCustomMinutes(0)
        assertEquals(MIN_SLEEP_TIMER_CUSTOM_MINUTES, dataSource.sleepTimerCustomMinutes.first())

        dataSource.setSleepTimerCustomMinutes(999)
        assertEquals(MAX_SLEEP_TIMER_CUSTOM_MINUTES, dataSource.sleepTimerCustomMinutes.first())

        // 外部から範囲外の値が書き込まれていても読み出し時にクランプされる
        store.edit { it[PlayerPreferencesDataSource.PreferencesKeys.KEY_SLEEP_TIMER_CUSTOM_MINUTES] = -10 }
        assertEquals(MIN_SLEEP_TIMER_CUSTOM_MINUTES, dataSource.sleepTimerCustomMinutes.first())
    }

    private class InMemoryPreferencesDataStore : DataStore<Preferences> {
        private val mutex = Mutex()
        private val flow = MutableStateFlow(emptyPreferences())
        override val data: Flow<Preferences> = flow

        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
            mutex.withLock {
                val updated = transform(flow.value)
                flow.value = updated
                updated
            }
    }
}
