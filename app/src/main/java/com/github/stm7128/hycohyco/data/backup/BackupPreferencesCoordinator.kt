package com.github.stm7128.hycohyco.data.backup

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.github.stm7128.hycohyco.data.local.NgPreferencesDataSource
import com.github.stm7128.hycohyco.data.local.PlayerPreferencesDataSource
import com.github.stm7128.hycohyco.data.local.ThemePreferencesDataSource
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.domain.model.DanmakuAreaMode
import com.github.stm7128.hycohyco.domain.model.DarkThemeConfig
import com.github.stm7128.hycohyco.domain.model.normalizeMaxVisibleComments
import com.github.stm7128.hycohyco.domain.model.HomeTabLayout
import com.github.stm7128.hycohyco.domain.model.PlayerGestureMode
import com.github.stm7128.hycohyco.domain.model.QualityPreference
import kotlinx.coroutines.flow.first

private object BackupPreferenceKeys {
    val THEME_MODE = stringPreferencesKey("app_theme_mode")
    val DARK_CONFIG = stringPreferencesKey("dark_theme_config")
    val DYNAMIC_COLOR = booleanPreferencesKey("is_dynamic_color")
    val AMOLED_BLACK = booleanPreferencesKey("is_amoled_black")
    val BLUR_ENABLED = booleanPreferencesKey("is_blur_enabled")
    val DEFAULT_HOME_MODE = stringPreferencesKey("default_home_mode")
    val HOME_TAB_ORDER = stringPreferencesKey("home_tab_order")
    val HOME_TAB_HIDDEN = stringSetPreferencesKey("home_tab_hidden")

    val GESTURE_MODE = stringPreferencesKey("player_gesture_mode")
    val AUTOPLAY_ENABLED = booleanPreferencesKey("is_autoplay_enabled")
    val DOUBLE_TAP_SEEK_SECONDS = intPreferencesKey("double_tap_seek_seconds")
    val USE_NICOVIDEO_GAY = booleanPreferencesKey("use_nicovideo_gay")
    val DEFAULT_QUALITY_WIFI = stringPreferencesKey("default_quality_wifi")
    val DEFAULT_QUALITY_CELLULAR = stringPreferencesKey("default_quality_cellular")
    val COEXIST_AUDIO = booleanPreferencesKey("coexist_audio_focus")
    val AUTO_ENTER_PIP = booleanPreferencesKey("auto_enter_pip")
    val SHOW_SHORTS_BOTTOM_TAB = booleanPreferencesKey("show_shorts_bottom_tab")
    val RESUME_PLAYBACK_ENABLED = booleanPreferencesKey("is_resume_playback_enabled")

    val DANMAKU_ENABLED = booleanPreferencesKey("danmaku_enabled")
    val DANMAKU_ALPHA = floatPreferencesKey("danmaku_alpha")
    val DANMAKU_SCALE = floatPreferencesKey("danmaku_scale")
    val DANMAKU_SPEED_SCALE = floatPreferencesKey("danmaku_speed_scale")
    val DANMAKU_AREA_MODE = stringPreferencesKey("danmaku_area_mode")
    val DANMAKU_MAX_VISIBLE_COMMENTS = intPreferencesKey("danmaku_max_visible_comments")
    val DANMAKU_SHOW_FIXED_COMMENTS = booleanPreferencesKey("danmaku_show_fixed_comments")

    val NG_HIDE_184 = booleanPreferencesKey("ng_hide_184")
    val NG_MIN_SCORE = intPreferencesKey("ng_min_score")
    val NG_USER_IDS = stringSetPreferencesKey("ng_user_ids")
    val NG_WORDS = stringSetPreferencesKey("ng_words")
    val NG_REGEX_PATTERNS = stringSetPreferencesKey("ng_regex_patterns")

    val ALL_THEME_KEYS: List<Preferences.Key<*>> = listOf(
        THEME_MODE, DARK_CONFIG, DYNAMIC_COLOR, AMOLED_BLACK, BLUR_ENABLED,
        DEFAULT_HOME_MODE, HOME_TAB_ORDER, HOME_TAB_HIDDEN,
    )
    val ALL_PLAYER_SETTINGS_KEYS: List<Preferences.Key<*>> = listOf(
        GESTURE_MODE, AUTOPLAY_ENABLED, DOUBLE_TAP_SEEK_SECONDS, USE_NICOVIDEO_GAY,
        DEFAULT_QUALITY_WIFI, DEFAULT_QUALITY_CELLULAR, COEXIST_AUDIO, AUTO_ENTER_PIP,
        SHOW_SHORTS_BOTTOM_TAB, RESUME_PLAYBACK_ENABLED,
    )
    val ALL_DANMAKU_KEYS: List<Preferences.Key<*>> = listOf(
        DANMAKU_ENABLED, DANMAKU_ALPHA, DANMAKU_SCALE, DANMAKU_SPEED_SCALE, DANMAKU_AREA_MODE,
        DANMAKU_MAX_VISIBLE_COMMENTS, DANMAKU_SHOW_FIXED_COMMENTS,
    )
    val ALL_NG_KEYS: List<Preferences.Key<*>> = listOf(
        NG_HIDE_184, NG_MIN_SCORE, NG_USER_IDS, NG_WORDS, NG_REGEX_PATTERNS
    )
}

/** バックアップ復元対象キーのみの事前スナップショット */
internal class BackupPreferencesSnapshot(
    private val storeSnapshots: List<Pair<DataStore<Preferences>, Map<Preferences.Key<*>, Any?>>>,
) {
    /** SQLite 復元失敗時またはキャンセル時に、対象キーのみ元の状態へ巻き戻す */
    suspend fun rollback() {
        for ((store, captured) in storeSnapshots) {
            store.edit { mutable ->
                for ((key, value) in captured) {
                    restorePreferenceKey(mutable, key, value)
                }
            }
        }
    }
}

/**
 * 同一の [DataStore] を共有する 3 設定ソースに対して単一トランザクションで設定を適用し、
 * 対象キーのみを対象としたスナップショットとロールバックを提供する。
 */
internal object BackupPreferencesCoordinator {

    suspend fun applyWithSnapshot(
        themePreferences: ThemePreferencesDataSource,
        playerPreferences: PlayerPreferencesDataSource,
        ngPreferences: NgPreferencesDataSource,
        root: BackupRootDto,
        compiledRegexes: List<Regex>,
        sections: BackupImportSections = BackupImportSections(),
    ): BackupPreferencesSnapshot {
        val writersByStore = linkedMapOf<DataStore<Preferences>, MutableList<Pair<List<Preferences.Key<*>>, (MutablePreferences) -> Unit>>>()

        fun register(store: DataStore<Preferences>, keys: List<Preferences.Key<*>>, writer: (MutablePreferences) -> Unit) {
            writersByStore.getOrPut(store) { mutableListOf() }.add(keys to writer)
        }

        if (sections.themeSettings) {
            register(themePreferences.preferenceStore, BackupPreferenceKeys.ALL_THEME_KEYS) { prefs ->
                val themeMode = runCatching { AppThemeMode.valueOf(root.themeSettings.themeMode) }.getOrDefault(AppThemeMode.HYPER_OS)
                val darkConfig = runCatching { DarkThemeConfig.valueOf(root.themeSettings.darkThemeConfig) }.getOrDefault(DarkThemeConfig.FOLLOW_SYSTEM)
                prefs[BackupPreferenceKeys.THEME_MODE] = themeMode.name
                prefs[BackupPreferenceKeys.DARK_CONFIG] = darkConfig.name
                prefs[BackupPreferenceKeys.DYNAMIC_COLOR] = root.themeSettings.isDynamicColor
                prefs[BackupPreferenceKeys.AMOLED_BLACK] = root.themeSettings.isAmoledBlack
                prefs[BackupPreferenceKeys.BLUR_ENABLED] = root.themeSettings.isBlurEnabled
                val incomingOrder = root.themeSettings.homeTabOrder
                val incomingHidden = root.themeSettings.hiddenHomeTabs
                val incomingDefault = root.themeSettings.defaultHomeMode
                if (incomingOrder != null && incomingHidden != null) {
                    val baseDefault = incomingDefault ?: prefs[BackupPreferenceKeys.DEFAULT_HOME_MODE]
                    val resolved = HomeTabLayout.resolveFromIds(
                        orderedModeNames = incomingOrder,
                        hiddenModeNames = incomingHidden.toSet(),
                        defaultHomeModeName = baseDefault,
                    )
                    prefs[BackupPreferenceKeys.HOME_TAB_ORDER] = resolved.encodeOrder()
                    prefs[BackupPreferenceKeys.HOME_TAB_HIDDEN] = resolved.encodeHiddenModes()
                    if (incomingDefault != null || prefs[BackupPreferenceKeys.DEFAULT_HOME_MODE] != resolved.defaultHomeMode.name) {
                        prefs[BackupPreferenceKeys.DEFAULT_HOME_MODE] = resolved.defaultHomeMode.name
                    }
                } else if (incomingDefault != null) {
                    val resolved = HomeTabLayout.resolveFromStorage(
                        orderedModeNames = prefs[BackupPreferenceKeys.HOME_TAB_ORDER],
                        hiddenModeNames = prefs[BackupPreferenceKeys.HOME_TAB_HIDDEN],
                        defaultHomeModeName = incomingDefault,
                    )
                    prefs[BackupPreferenceKeys.DEFAULT_HOME_MODE] = resolved.defaultHomeMode.name
                }
            }
        }
        if (sections.playerSettings) {
            register(playerPreferences.preferenceStore, BackupPreferenceKeys.ALL_PLAYER_SETTINGS_KEYS) { prefs ->
                prefs[BackupPreferenceKeys.GESTURE_MODE] = PlayerGestureMode.fromName(root.playerSettings.gestureMode).name
                prefs[BackupPreferenceKeys.AUTOPLAY_ENABLED] = root.playerSettings.isAutoplayEnabled
                prefs[BackupPreferenceKeys.DOUBLE_TAP_SEEK_SECONDS] = root.playerSettings.doubleTapSeekSeconds
                prefs[BackupPreferenceKeys.USE_NICOVIDEO_GAY] = root.playerSettings.useNicovideoGay
                prefs[BackupPreferenceKeys.DEFAULT_QUALITY_WIFI] = QualityPreference.fromName(root.playerSettings.defaultQualityWifi).name
                prefs[BackupPreferenceKeys.DEFAULT_QUALITY_CELLULAR] = QualityPreference.fromName(root.playerSettings.defaultQualityCellular).name
                prefs[BackupPreferenceKeys.COEXIST_AUDIO] = root.playerSettings.coexistAudio
                prefs[BackupPreferenceKeys.AUTO_ENTER_PIP] = root.playerSettings.autoEnterPip
                prefs[BackupPreferenceKeys.SHOW_SHORTS_BOTTOM_TAB] = root.playerSettings.showShortsBottomTab
                prefs[BackupPreferenceKeys.RESUME_PLAYBACK_ENABLED] = root.playerSettings.isResumePlaybackEnabled
            }
        }
        if (sections.danmakuSettings) {
            register(playerPreferences.preferenceStore, BackupPreferenceKeys.ALL_DANMAKU_KEYS) { prefs ->
                prefs[BackupPreferenceKeys.DANMAKU_ENABLED] = root.danmakuSettings.isEnabled
                prefs[BackupPreferenceKeys.DANMAKU_ALPHA] = root.danmakuSettings.alpha.coerceIn(0.1f, 1.0f)
                prefs[BackupPreferenceKeys.DANMAKU_SCALE] = root.danmakuSettings.scale.coerceIn(0.5f, 2.0f)
                prefs[BackupPreferenceKeys.DANMAKU_SPEED_SCALE] = root.danmakuSettings.speedScale.coerceIn(0.5f, 2.0f)
                prefs[BackupPreferenceKeys.DANMAKU_AREA_MODE] = DanmakuAreaMode.fromName(root.danmakuSettings.areaMode).name
                prefs[BackupPreferenceKeys.DANMAKU_MAX_VISIBLE_COMMENTS] =
                    normalizeMaxVisibleComments(root.danmakuSettings.maxVisibleComments)
                prefs[BackupPreferenceKeys.DANMAKU_SHOW_FIXED_COMMENTS] = root.danmakuSettings.showFixedComments
            }
        }
        if (sections.ngConfig) {
            register(ngPreferences.preferenceStore, BackupPreferenceKeys.ALL_NG_KEYS) { prefs ->
                prefs[BackupPreferenceKeys.NG_HIDE_184] = root.ngConfig.hide184Comments
                prefs[BackupPreferenceKeys.NG_MIN_SCORE] = root.ngConfig.minScoreThreshold
                prefs[BackupPreferenceKeys.NG_USER_IDS] = root.ngConfig.ngUserIds.toSet()
                prefs[BackupPreferenceKeys.NG_WORDS] = root.ngConfig.ngWords.toSet()
                prefs[BackupPreferenceKeys.NG_REGEX_PATTERNS] = compiledRegexes.map { it.pattern }.toSet()
            }
        }

        if (writersByStore.isEmpty()) return BackupPreferencesSnapshot(emptyList())

        val capturedSnapshots = mutableListOf<Pair<DataStore<Preferences>, Map<Preferences.Key<*>, Any?>>>()
        val appliedStores = mutableListOf<Pair<DataStore<Preferences>, Map<Preferences.Key<*>, Any?>>>()
        for ((store, operations) in writersByStore) {
            val current = store.data.first()
            val keys = operations.flatMap { it.first }.distinct()
            val saved = LinkedHashMap<Preferences.Key<*>, Any?>(keys.size)
            for (key in keys) {
                saved[key] = current[key]
            }
            capturedSnapshots.add(store to saved)
        }
        try {
            for ((index, entry) in writersByStore.entries.withIndex()) {
                val (store, operations) = entry
                store.edit { mutable -> operations.forEach { (_, writer) -> writer(mutable) } }
                appliedStores.add(capturedSnapshots[index])
            }
        } catch (error: Throwable) {
            if (appliedStores.isNotEmpty()) {
                try {
                    BackupPreferencesSnapshot(appliedStores).rollback()
                } catch (_: Throwable) {
                }
            }
            throw error
        }
        return BackupPreferencesSnapshot(capturedSnapshots)
    }
}

@Suppress("UNCHECKED_CAST")
private fun restorePreferenceKey(mutable: MutablePreferences, key: Preferences.Key<*>, value: Any?) {
    if (value == null) {
        mutable.remove(key)
    } else {
        mutable[key as Preferences.Key<Any>] = value
    }
}
