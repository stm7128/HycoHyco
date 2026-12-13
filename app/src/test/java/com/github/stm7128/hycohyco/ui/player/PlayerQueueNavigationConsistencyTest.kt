package com.github.stm7128.hycohyco.ui.player

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.github.stm7128.hycohyco.data.local.PlayerPreferencesDataSource
import com.github.stm7128.hycohyco.domain.model.QualityPreference
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * M68-2a のキュー現在動画 ID 一貫性（P02）と非 Activity 画質解決（P14）の検証。
 */
class PlayerQueueNavigationConsistencyTest {

    private class InMemoryPreferencesDataStore : DataStore<Preferences> {
        private val state = MutableStateFlow(emptyPreferences())
        override val data: Flow<Preferences> = state
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            val updated = transform(state.value)
            state.value = updated
            return updated
        }
    }

    @Test
    fun `P02_activeVideoId設定中かつ詳細未読込でもキュー前後と削除保護が一致する`() {
        val state = PlayerUiState(
            activeVideoId = "sm2",
            videoDetail = null,
            playbackQueue = listOf("sm1", "sm2", "sm3"),
        )

        assertEquals("sm2", state.resolvedCurrentVideoId)

        val nav = resolveQueueNavigation(state.playbackQueue, state.resolvedCurrentVideoId)
        assertEquals(1, nav.currentIndex)
        assertEquals("sm1", nav.previousVideoId)
        assertEquals("sm3", nav.nextVideoId)

        val afterRemoveCurrent = removePlaybackQueueItem(
            queue = state.playbackQueue,
            index = 1,
            currentVideoId = state.resolvedCurrentVideoId,
        )
        assertEquals(listOf("sm1", "sm2", "sm3"), afterRemoveCurrent)

        val closed = state.copy(activeVideoId = null, videoDetail = null, playbackQueue = emptyList())
        assertNull(closed.resolvedCurrentVideoId)
    }

    @Test
    fun `P14_contextがnullでも注入された回線判定でWiFiとモバイル画質を解決する`() = runBlocking {
        val prefs = PlayerPreferencesDataSource(InMemoryPreferencesDataStore())
        prefs.setDefaultQualityWifi(QualityPreference.P1080)
        prefs.setDefaultQualityCellular(QualityPreference.P360)

        val wifiQuality = PlayerQualityResolver.resolveQualityPreference(
            context = null,
            preferencesDataSource = prefs,
            isWifiConnected = { true },
        )
        val cellularQuality = PlayerQualityResolver.resolveQualityPreference(
            context = null,
            preferencesDataSource = prefs,
            isWifiConnected = { false },
        )

        assertEquals(QualityPreference.P1080, wifiQuality)
        assertEquals(QualityPreference.P360, cellularQuality)
    }
}
