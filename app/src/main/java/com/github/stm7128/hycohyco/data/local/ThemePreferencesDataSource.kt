package com.github.stm7128.hycohyco.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.domain.model.DarkThemeConfig
import com.github.stm7128.hycohyco.domain.model.HomeMode
import com.github.stm7128.hycohyco.domain.model.HomeTabLayout
import com.github.stm7128.hycohyco.domain.model.ThemeSettings
import com.github.stm7128.hycohyco.domain.repository.HomeTabLayoutConflictException
import com.github.stm7128.hycohyco.domain.util.suspendRunCatching
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

/**
 * DataStore を用いたテーマ設定の永続化データソース
 *
 * @param dataStore Preferences DataStore インスタンス
 */
class ThemePreferencesDataSource(
    private val dataStore: DataStore<Preferences>
) {
    internal val preferenceStore: DataStore<Preferences>
        get() = dataStore
    internal object PreferencesKeys {
        val KEY_THEME_MODE = stringPreferencesKey("app_theme_mode")
        val KEY_DARK_CONFIG = stringPreferencesKey("dark_theme_config")
        val KEY_DYNAMIC_COLOR = booleanPreferencesKey("is_dynamic_color")
        val KEY_AMOLED_BLACK = booleanPreferencesKey("is_amoled_black")
        val KEY_BLUR_ENABLED = booleanPreferencesKey("is_blur_enabled")
        val KEY_FIRST_LAUNCH_COMPLETED = booleanPreferencesKey("is_first_launch_completed")
        val KEY_DEFAULT_HOME_MODE = stringPreferencesKey("default_home_mode")
        val KEY_HOME_TAB_ORDER = stringPreferencesKey("home_tab_order")
        val KEY_HOME_TAB_HIDDEN = stringSetPreferencesKey("home_tab_hidden")
    }

    /**
     * テーマ設定の変更を監視する Flow
     */
    val themeSettings: Flow<ThemeSettings> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map(::readThemeSettings)

    /**
     * テーマ設定の変更を監視する厳格な Flow。
     *
     * 既存の [themeSettings] とは異なり、DataStore 読込時の [IOException] を
     * 既定値で握りつぶさず呼び出し元へ伝播する。初回セットアップ判定で使用する。
     */
    val themeSettingsStrict: Flow<ThemeSettings> = dataStore.data
        .map(::readThemeSettings)
        .distinctUntilChanged()

    /**
     * ホーム上部タブ配置の変更を監視する専用 Flow。
     *
     * 既存の [themeSettings] とは異なり、DataStore 読込時の [IOException] を
     * 既定値で握りつぶさず呼び出し元へ伝播する。
     */
    val homeTabLayout: Flow<HomeTabLayout> = dataStore.data
        .map(::readHomeTabLayout)
        .distinctUntilChanged()

    /**
     * テーマモード（HyperOS / Material You）を保存する
     */
    suspend fun setThemeMode(mode: AppThemeMode) {
        dataStore.edit { preferences ->
            preferences[PreferencesKeys.KEY_THEME_MODE] = mode.name
        }
    }

    /**
     * ダークテーマ設定を保存する
     */
    suspend fun setDarkThemeConfig(config: DarkThemeConfig) {
        dataStore.edit { preferences ->
            preferences[PreferencesKeys.KEY_DARK_CONFIG] = config.name
        }
    }

    /**
     * Material You ダイナミックカラー設定を保存する
     */
    suspend fun setDynamicColor(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[PreferencesKeys.KEY_DYNAMIC_COLOR] = enabled
        }
    }

    /**
     * AMOLED ピュアブラック設定を保存する
     */
    suspend fun setAmoledBlack(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[PreferencesKeys.KEY_AMOLED_BLACK] = enabled
        }
    }

    /**
     * クロームブラー効果（すりガラス表示）の有効/無効を保存する
     */
    suspend fun setBlurEnabled(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[PreferencesKeys.KEY_BLUR_ENABLED] = enabled
        }
    }

    /**
     * 選択されたテーマモードと初回セットアップ完了フラグを単一トランザクションで保存する。
     *
     * すでに完了済みの場合はテーマモードを上書きせず、完了フラグを false へ戻さない。
     * ホームタブ配置などの他設定キーには触れない。
     */
    suspend fun completeFirstLaunch(themeMode: AppThemeMode): Result<Unit> = suspendRunCatching {
        dataStore.edit { preferences ->
            if (preferences[PreferencesKeys.KEY_FIRST_LAUNCH_COMPLETED] == true) {
                return@edit
            }
            preferences[PreferencesKeys.KEY_THEME_MODE] = themeMode.name
            preferences[PreferencesKeys.KEY_FIRST_LAUNCH_COMPLETED] = true
        }
    }

    /**
     * 起動時のデフォルトホーム画面モードを現在の表示配置に合わせて検証し保存する
     */
    suspend fun setDefaultHomeMode(mode: HomeMode) {
        dataStore.edit { preferences ->
            val current = readHomeTabLayout(preferences)
            val resolved = HomeTabLayout.resolve(
                orderedModes = current.orderedModes,
                hiddenModes = current.hiddenModes,
                defaultHomeMode = mode,
            )
            preferences[PreferencesKeys.KEY_DEFAULT_HOME_MODE] = resolved.defaultHomeMode.name
        }
    }

    /**
     * 永続化ストレージから現在のホームタブ配置を直接読み込む。
     *
     * 読込失敗時は暫定値を返さず失敗の [Result] を返す。
     */
    suspend fun loadHomeTabLayout(): Result<HomeTabLayout> = suspendRunCatching {
        readHomeTabLayout(dataStore.data.first())
    }

    /**
     * ホームタブの並び順・非表示設定・起動先を検証のうえ単一トランザクションで保存する。
     */
    suspend fun saveHomeTabLayout(
        layout: HomeTabLayout,
        expectedBaseLayout: HomeTabLayout? = null,
    ): Result<HomeTabLayout> = suspendRunCatching {
        lateinit var savedLayout: HomeTabLayout
        dataStore.edit { preferences ->
            val current = readHomeTabLayout(preferences)
            if (expectedBaseLayout != null && current != expectedBaseLayout) {
                throw HomeTabLayoutConflictException()
            }
            val normalized = HomeTabLayout.resolve(
                orderedModes = layout.orderedModes,
                hiddenModes = layout.hiddenModes,
                defaultHomeMode = layout.defaultHomeMode,
            )
            preferences[PreferencesKeys.KEY_HOME_TAB_ORDER] = normalized.encodeOrder()
            preferences[PreferencesKeys.KEY_HOME_TAB_HIDDEN] = normalized.encodeHiddenModes()
            preferences[PreferencesKeys.KEY_DEFAULT_HOME_MODE] = normalized.defaultHomeMode.name
            savedLayout = normalized
        }
        savedLayout
    }

    private fun readThemeSettings(preferences: Preferences): ThemeSettings {
        val themeModeName = preferences[PreferencesKeys.KEY_THEME_MODE]
        val themeMode = runCatching {
            themeModeName?.let { AppThemeMode.valueOf(it) }
        }.getOrNull() ?: AppThemeMode.HYPER_OS

        val darkConfigName = preferences[PreferencesKeys.KEY_DARK_CONFIG]
        val darkConfig = runCatching {
            darkConfigName?.let { DarkThemeConfig.valueOf(it) }
        }.getOrNull() ?: DarkThemeConfig.FOLLOW_SYSTEM

        val isDynamicColor = preferences[PreferencesKeys.KEY_DYNAMIC_COLOR] ?: true
        val isAmoledBlack = preferences[PreferencesKeys.KEY_AMOLED_BLACK] ?: false
        val isBlurEnabled = preferences[PreferencesKeys.KEY_BLUR_ENABLED] ?: true
        val isFirstLaunchCompleted = preferences[PreferencesKeys.KEY_FIRST_LAUNCH_COMPLETED] ?: false
        val layout = readHomeTabLayout(preferences)

        return ThemeSettings(
            themeMode = themeMode,
            darkThemeConfig = darkConfig,
            isDynamicColor = isDynamicColor,
            isAmoledBlack = isAmoledBlack,
            isBlurEnabled = isBlurEnabled,
            isFirstLaunchCompleted = isFirstLaunchCompleted,
            defaultHomeMode = layout.defaultHomeMode,
            homeTabOrder = layout.orderedModes,
            hiddenHomeTabs = layout.hiddenModes,
        )
    }

    private fun readHomeTabLayout(preferences: Preferences): HomeTabLayout {
        return HomeTabLayout.resolveFromStorage(
            orderedModeNames = preferences[PreferencesKeys.KEY_HOME_TAB_ORDER],
            hiddenModeNames = preferences[PreferencesKeys.KEY_HOME_TAB_HIDDEN],
            defaultHomeModeName = preferences[PreferencesKeys.KEY_DEFAULT_HOME_MODE],
        )
    }
}
