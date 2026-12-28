package com.github.stm7128.hycohyco.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.github.stm7128.hycohyco.domain.model.AutoBackupInterval
import com.github.stm7128.hycohyco.domain.model.AutoBackupSettings
import com.github.stm7128.hycohyco.domain.model.AutoBackupStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.IOException

/**
 * 既存 `hycohyco_preferences` DataStore 上で自動バックアップ設定と最終実行結果を永続化するデータソース。
 * 手動 JSON バックアップの対象には含めない（端末固有の SAF 権限を含むため）。
 */
class AutoBackupPreferencesDataSource(
    private val dataStore: DataStore<Preferences>,
) {
    private object PreferencesKeys {
        val KEY_ENABLED = booleanPreferencesKey("auto_backup_enabled")
        val KEY_INTERVAL = stringPreferencesKey("auto_backup_interval")
        val KEY_TREE_URI = stringPreferencesKey("auto_backup_tree_uri")
        val KEY_FOLDER_NAME = stringPreferencesKey("auto_backup_folder_name")
        val KEY_MAX_GENERATIONS = intPreferencesKey("auto_backup_max_generations")
        val KEY_LAST_RUN_MS = longPreferencesKey("auto_backup_last_run_ms")
        val KEY_LAST_STATUS = stringPreferencesKey("auto_backup_last_status")
        val KEY_LAST_MESSAGE = stringPreferencesKey("auto_backup_last_message")
    }

    /** IO 例外を握りつぶさず伝播する設定 Flow（起動時スケジューラ整合で誤解除を防ぐ用途） */
    val settingsStrict: Flow<AutoBackupSettings> = dataStore.data
        .map { prefs -> mapPreferences(prefs) }
        .distinctUntilChanged()

    val settings: Flow<AutoBackupSettings> = dataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { prefs -> mapPreferences(prefs) }
        .distinctUntilChanged()

    private fun mapPreferences(prefs: Preferences): AutoBackupSettings {
        val interval = AutoBackupInterval.fromStorageName(prefs[PreferencesKeys.KEY_INTERVAL])
        val enabled = prefs[PreferencesKeys.KEY_ENABLED] ?: false
        return AutoBackupSettings(
            enabled = enabled && interval != AutoBackupInterval.OFF,
            interval = interval,
            treeUri = prefs[PreferencesKeys.KEY_TREE_URI].orEmpty(),
            folderDisplayName = prefs[PreferencesKeys.KEY_FOLDER_NAME].orEmpty(),
            maxGenerations = AutoBackupSettings.normalizeMaxGenerations(
                prefs[PreferencesKeys.KEY_MAX_GENERATIONS] ?: AutoBackupSettings.DEFAULT_MAX_GENERATIONS
            ),
            lastRunAtMillis = prefs[PreferencesKeys.KEY_LAST_RUN_MS] ?: 0L,
            lastStatus = AutoBackupStatus.fromStorageName(prefs[PreferencesKeys.KEY_LAST_STATUS]),
            lastMessage = prefs[PreferencesKeys.KEY_LAST_MESSAGE].orEmpty(),
        )
    }

    /** 保存先 SAF フォルダ URI と表示名を保存する */
    suspend fun setFolder(treeUri: String, folderDisplayName: String) {
        dataStore.edit { prefs ->
            prefs[PreferencesKeys.KEY_TREE_URI] = treeUri.trim()
            prefs[PreferencesKeys.KEY_FOLDER_NAME] = folderDisplayName.trim()
            if (AutoBackupStatus.fromStorageName(prefs[PreferencesKeys.KEY_LAST_STATUS]) == AutoBackupStatus.PERMISSION_LOST) {
                prefs[PreferencesKeys.KEY_LAST_STATUS] = AutoBackupStatus.IDLE.storageName
                prefs[PreferencesKeys.KEY_LAST_MESSAGE] = ""
            }
        }
    }

    /** 保存先フォルダ設定を解除し、自動バックアップをオフにする */
    suspend fun clearFolder() {
        dataStore.edit { prefs ->
            prefs[PreferencesKeys.KEY_ENABLED] = false
            prefs[PreferencesKeys.KEY_INTERVAL] = AutoBackupInterval.OFF.storageName
            prefs[PreferencesKeys.KEY_TREE_URI] = ""
            prefs[PreferencesKeys.KEY_FOLDER_NAME] = ""
        }
    }

    /** 実行間隔を保存し、`OFF` 以外なら有効化する */
    suspend fun setInterval(interval: AutoBackupInterval) {
        dataStore.edit { prefs ->
            prefs[PreferencesKeys.KEY_INTERVAL] = interval.storageName
            prefs[PreferencesKeys.KEY_ENABLED] = interval != AutoBackupInterval.OFF
        }
    }

    /** 保持世代数を保存する */
    suspend fun setMaxGenerations(count: Int) {
        dataStore.edit { prefs ->
            prefs[PreferencesKeys.KEY_MAX_GENERATIONS] = AutoBackupSettings.normalizeMaxGenerations(count)
        }
    }

    /** 最終実行日時・結果ステータス・詳細メッセージを記録する */
    suspend fun recordRunResult(
        timestampMillis: Long,
        status: AutoBackupStatus,
        message: String,
    ) {
        dataStore.edit { prefs ->
            prefs[PreferencesKeys.KEY_LAST_RUN_MS] = timestampMillis
            prefs[PreferencesKeys.KEY_LAST_STATUS] = status.storageName
            prefs[PreferencesKeys.KEY_LAST_MESSAGE] = message.trim()
        }
    }
}
