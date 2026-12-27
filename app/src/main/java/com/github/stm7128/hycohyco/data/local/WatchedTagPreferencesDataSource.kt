package com.github.stm7128.hycohyco.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.github.stm7128.hycohyco.domain.model.TagWatchSortOption
import com.github.stm7128.hycohyco.domain.model.WatchedTagMutationResult
import com.github.stm7128.hycohyco.domain.model.WatchedTagSettings
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * お気に入りタグ（タグウォッチ）登録一覧および並び替え設定を既存 DataStore 上に保持するデータソース。
 */
class WatchedTagPreferencesDataSource(
    private val dataStore: DataStore<Preferences>,
) {
    internal val preferenceStore: DataStore<Preferences>
        get() = dataStore

    internal object PreferencesKeys {
        val KEY_WATCHED_TAGS_JSON = stringPreferencesKey("watched_tags_json")
        val KEY_TAG_WATCH_SORT = stringPreferencesKey("tag_watch_sort")
    }

    private val json = Json { ignoreUnknownKeys = true }

    private val safeData: Flow<Preferences> = dataStore.data.catch { exception ->
        if (exception is IOException) emit(emptyPreferences()) else throw exception
    }

    /** 登録済みタグ一覧（最大 50 件・正規化済み） */
    val watchedTags: Flow<List<String>> = safeData
        .map { prefs -> decodeTags(prefs[PreferencesKeys.KEY_WATCHED_TAGS_JSON]) }
        .distinctUntilChanged()

    /** タグウォッチタブの並び替え設定 */
    val sortOption: Flow<TagWatchSortOption> = safeData
        .map { prefs -> TagWatchSortOption.fromName(prefs[PreferencesKeys.KEY_TAG_WATCH_SORT]) }
        .distinctUntilChanged()

    /** タグを追加し、結果（成功/重複/上限超過/不正）を返す。 */
    suspend fun addTag(rawTag: String): WatchedTagMutationResult {
        var result: WatchedTagMutationResult = WatchedTagMutationResult.Invalid(emptyList(), "タグ名を入力してください")
        dataStore.edit { prefs ->
            val current = decodeTags(prefs[PreferencesKeys.KEY_WATCHED_TAGS_JSON])
            val outcome = WatchedTagSettings.addTag(current, rawTag)
            result = outcome
            if (outcome is WatchedTagMutationResult.Added) {
                prefs[PreferencesKeys.KEY_WATCHED_TAGS_JSON] = encodeTags(outcome.tags)
            }
        }
        return result
    }

    /** タグを削除して更新後の一覧を返す。 */
    suspend fun removeTag(rawTag: String): List<String> {
        var updated: List<String> = emptyList()
        dataStore.edit { prefs ->
            val current = decodeTags(prefs[PreferencesKeys.KEY_WATCHED_TAGS_JSON])
            updated = WatchedTagSettings.removeTag(current, rawTag)
            prefs[PreferencesKeys.KEY_WATCHED_TAGS_JSON] = encodeTags(updated)
        }
        return updated
    }

    /** 登録済みなら解除、未登録なら追加するトグル操作。 */
    suspend fun toggleTag(rawTag: String): WatchedTagMutationResult {
        var result: WatchedTagMutationResult = WatchedTagMutationResult.Invalid(emptyList(), "タグ名を入力してください")
        dataStore.edit { prefs ->
            val current = decodeTags(prefs[PreferencesKeys.KEY_WATCHED_TAGS_JSON])
            val outcome = WatchedTagSettings.toggleTag(current, rawTag)
            result = outcome
            val nextTags = when (outcome) {
                is WatchedTagMutationResult.Added -> outcome.tags
                is WatchedTagMutationResult.Removed -> outcome.tags
                else -> null
            }
            if (nextTags != null) {
                prefs[PreferencesKeys.KEY_WATCHED_TAGS_JSON] = encodeTags(nextTags)
            }
        }
        return result
    }

    /** 指定インデックスのタグを移動して保存する。 */
    suspend fun moveTag(fromIndex: Int, toIndex: Int): List<String> {
        var updated: List<String> = emptyList()
        dataStore.edit { prefs ->
            val current = decodeTags(prefs[PreferencesKeys.KEY_WATCHED_TAGS_JSON])
            updated = WatchedTagSettings.moveTag(current, fromIndex, toIndex)
            prefs[PreferencesKeys.KEY_WATCHED_TAGS_JSON] = encodeTags(updated)
        }
        return updated
    }

    /** 一括置換する（正規化・重複排除・上限 50 件適用）。 */
    suspend fun replaceTags(tags: List<String>) {
        val normalized = WatchedTagSettings.normalizeList(tags)
        dataStore.edit { prefs ->
            prefs[PreferencesKeys.KEY_WATCHED_TAGS_JSON] = encodeTags(normalized)
        }
    }

    /** 並び替え設定を保存する。 */
    suspend fun setSortOption(sort: TagWatchSortOption) {
        dataStore.edit { prefs ->
            prefs[PreferencesKeys.KEY_TAG_WATCH_SORT] = sort.name
        }
    }

    internal fun encodeTags(tags: List<String>): String =
        json.encodeToString(WatchedTagSettings.normalizeList(tags))

    internal fun decodeTags(rawJson: String?): List<String> {
        if (rawJson.isNullOrBlank()) return emptyList()
        val parsed = runCatching { json.decodeFromString<List<String>>(rawJson) }.getOrNull() ?: return emptyList()
        return WatchedTagSettings.normalizeList(parsed)
    }
}
