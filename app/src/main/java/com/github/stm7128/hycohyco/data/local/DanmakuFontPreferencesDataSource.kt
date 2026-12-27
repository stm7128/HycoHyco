package com.github.stm7128.hycohyco.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.github.stm7128.hycohyco.domain.model.DanmakuFontConfig
import com.github.stm7128.hycohyco.domain.model.DanmakuFontMode
import com.github.stm7128.hycohyco.domain.model.DanmakuFontSlot
import com.github.stm7128.hycohyco.domain.model.DanmakuFontSpecs
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * 既存 `hycohyco_preferences` DataStore 上で弾幕互換フォント設定（モード・カスタム表示名）を永続化するデータソース。
 *
 * フォントバイナリは端末内 `filesDir/danmaku_fonts/` に保存するため、バックアップ JSON には含めない。
 */
class DanmakuFontPreferencesDataSource(
    private val dataStore: DataStore<Preferences>,
) {
    internal object PreferencesKeys {
        val KEY_FONT_MODE = stringPreferencesKey("danmaku_font_mode")
        val KEY_CUSTOM_DEFONT_NAME = stringPreferencesKey("danmaku_font_custom_defont_name")
        val KEY_CUSTOM_GOTHIC_NAME = stringPreferencesKey("danmaku_font_custom_gothic_name")
        val KEY_CUSTOM_MINCHO_NAME = stringPreferencesKey("danmaku_font_custom_mincho_name")
    }

    val config: Flow<DanmakuFontConfig> = dataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { prefs ->
            val mode = DanmakuFontMode.fromName(prefs[PreferencesKeys.KEY_FONT_MODE])
            val names = buildMap {
                DanmakuFontSlot.entries.forEach { slot ->
                    val raw = prefs[keyForSlot(slot)]?.trim()
                    if (!raw.isNullOrEmpty()) {
                        put(slot, raw)
                    }
                }
            }
            DanmakuFontConfig(mode = mode, customFileNames = names)
        }
        .distinctUntilChanged()

    /** 使用する互換フォントモードを保存する。 */
    suspend fun setMode(mode: DanmakuFontMode) {
        dataStore.edit { prefs ->
            prefs[PreferencesKeys.KEY_FONT_MODE] = mode.name
        }
    }

    /** 指定スロットのカスタムフォント表示用ファイル名を保存（null・空白で削除）する。 */
    suspend fun setCustomFileName(slot: DanmakuFontSlot, fileName: String?) {
        val key = keyForSlot(slot)
        val sanitized = fileName?.trim()?.takeIf { it.isNotEmpty() }?.let {
            DanmakuFontSpecs.sanitizeDisplayFileName(it, fallback = slot.storageFileName)
        }
        dataStore.edit { prefs ->
            if (sanitized == null) {
                prefs.remove(key)
            } else {
                prefs[key] = sanitized
            }
        }
    }

    /** 指定スロットのカスタムフォント表示用ファイル名を削除する。 */
    suspend fun clearCustomFileName(slot: DanmakuFontSlot) {
        setCustomFileName(slot, null)
    }

    private fun keyForSlot(slot: DanmakuFontSlot): Preferences.Key<String> = when (slot) {
        DanmakuFontSlot.DEFONT -> PreferencesKeys.KEY_CUSTOM_DEFONT_NAME
        DanmakuFontSlot.GOTHIC -> PreferencesKeys.KEY_CUSTOM_GOTHIC_NAME
        DanmakuFontSlot.MINCHO -> PreferencesKeys.KEY_CUSTOM_MINCHO_NAME
    }
}
