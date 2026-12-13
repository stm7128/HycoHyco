package com.github.stm7128.hycohyco.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.github.stm7128.hycohyco.domain.model.AppInstallMethod
import com.github.stm7128.hycohyco.domain.model.AppUpdateCheckInterval
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.IOException

/**
 * アプリ内アップデート確認に関する永続状態
 */
data class AppUpdatePreferencesState(
    val autoCheckEnabled: Boolean = true,
    val checkInterval: AppUpdateCheckInterval = AppUpdateCheckInterval.TWENTY_FOUR_HOURS,
    val lastCheckEpochMs: Long = 0L,
    val ignoredTag: String = "",
    val installMethod: AppInstallMethod = AppInstallMethod.NATIVE,
)

/**
 * 既存 `hycohyco_preferences` DataStore 上でアップデート確認設定とクールダウン状態を保持するデータソース
 */
class AppUpdatePreferencesDataSource(
    private val dataStore: DataStore<Preferences>
) {
    private object PreferencesKeys {
        val KEY_AUTO_CHECK_UPDATES = booleanPreferencesKey("auto_check_updates_enabled")
        val KEY_UPDATE_CHECK_INTERVAL = stringPreferencesKey("update_check_interval")
        val KEY_LAST_UPDATE_CHECK_MS = longPreferencesKey("last_update_check_epoch_ms")
        val KEY_IGNORED_UPDATE_TAG = stringPreferencesKey("ignored_update_tag")
        val KEY_UPDATE_INSTALL_METHOD = stringPreferencesKey("update_install_method")
    }

    val state: Flow<AppUpdatePreferencesState> = dataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { prefs ->
            AppUpdatePreferencesState(
                autoCheckEnabled = prefs[PreferencesKeys.KEY_AUTO_CHECK_UPDATES] ?: true,
                checkInterval = AppUpdateCheckInterval.fromStorageName(prefs[PreferencesKeys.KEY_UPDATE_CHECK_INTERVAL]),
                lastCheckEpochMs = prefs[PreferencesKeys.KEY_LAST_UPDATE_CHECK_MS] ?: 0L,
                ignoredTag = prefs[PreferencesKeys.KEY_IGNORED_UPDATE_TAG].orEmpty(),
                installMethod = AppInstallMethod.fromName(prefs[PreferencesKeys.KEY_UPDATE_INSTALL_METHOD]),
            )
        }
        .distinctUntilChanged()

    /** 起動時自動アップデートチェックの有効/無効を保存する */
    suspend fun setAutoCheckEnabled(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.KEY_AUTO_CHECK_UPDATES] = enabled }
    }

    /** 起動時自動アップデート確認の間隔を保存する */
    suspend fun setCheckInterval(interval: AppUpdateCheckInterval) {
        dataStore.edit { it[PreferencesKeys.KEY_UPDATE_CHECK_INTERVAL] = interval.storageName }
    }

    /** 最終確認時刻（Epoch ms）を保存する */
    suspend fun recordCheckTimestamp(epochMs: Long) {
        dataStore.edit { it[PreferencesKeys.KEY_LAST_UPDATE_CHECK_MS] = epochMs }
    }

    /** 起動時自動通知を抑止するバージョンのタグ名を保存する */
    suspend fun setIgnoredTag(tagName: String) {
        dataStore.edit { it[PreferencesKeys.KEY_IGNORED_UPDATE_TAG] = tagName.trim() }
    }

    /** アップデート時に使う APK インストール方式を保存する */
    suspend fun setInstallMethod(method: AppInstallMethod) {
        dataStore.edit { it[PreferencesKeys.KEY_UPDATE_INSTALL_METHOD] = method.storageName }
    }
}
