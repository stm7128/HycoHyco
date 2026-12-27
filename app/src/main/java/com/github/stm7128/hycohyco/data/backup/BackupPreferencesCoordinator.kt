package com.github.stm7128.hycohyco.data.backup

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.github.stm7128.hycohyco.data.local.NgPreferencesDataSource
import com.github.stm7128.hycohyco.data.local.PlayerPreferencesDataSource
import com.github.stm7128.hycohyco.data.local.ThemePreferencesDataSource
import com.github.stm7128.hycohyco.data.local.WatchedTagPreferencesDataSource
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.domain.model.DanmakuAreaMode
import com.github.stm7128.hycohyco.domain.model.DarkThemeConfig
import com.github.stm7128.hycohyco.domain.model.HomeTabLayout
import com.github.stm7128.hycohyco.domain.model.PlayerGestureMode
import com.github.stm7128.hycohyco.domain.model.QualityPreference
import com.github.stm7128.hycohyco.domain.model.normalizeDanmakuAlpha
import com.github.stm7128.hycohyco.domain.model.normalizeDanmakuScale
import com.github.stm7128.hycohyco.domain.model.normalizeDanmakuSpeedScale
import com.github.stm7128.hycohyco.domain.model.normalizeMaxVisibleComments
import kotlinx.coroutines.flow.first

private typealias ThemeKeys = ThemePreferencesDataSource.PreferencesKeys
private typealias PlayerKeys = PlayerPreferencesDataSource.PreferencesKeys
private typealias NgKeys = NgPreferencesDataSource.PreferencesKeys

private val ALL_THEME_KEYS: List<Preferences.Key<*>> = listOf(
    ThemeKeys.KEY_THEME_MODE, ThemeKeys.KEY_DARK_CONFIG, ThemeKeys.KEY_DYNAMIC_COLOR,
    ThemeKeys.KEY_AMOLED_BLACK, ThemeKeys.KEY_BLUR_ENABLED,
    ThemeKeys.KEY_DEFAULT_HOME_MODE, ThemeKeys.KEY_HOME_TAB_ORDER, ThemeKeys.KEY_HOME_TAB_HIDDEN,
)
private val ALL_PLAYER_SETTINGS_KEYS: List<Preferences.Key<*>> = listOf(
    PlayerKeys.KEY_GESTURE_MODE, PlayerKeys.KEY_AUTOPLAY_ENABLED,
    PlayerKeys.KEY_DOUBLE_TAP_SEEK_SECONDS, PlayerKeys.KEY_USE_NICOVIDEO_GAY,
    PlayerKeys.KEY_DEFAULT_QUALITY_WIFI, PlayerKeys.KEY_DEFAULT_QUALITY_CELLULAR,
    PlayerKeys.KEY_COEXIST_AUDIO, PlayerKeys.KEY_AUTO_ENTER_PIP,
    PlayerKeys.KEY_SHOW_SHORTS_BOTTOM_TAB, PlayerKeys.KEY_RESUME_PLAYBACK_ENABLED,
)
private val ALL_DANMAKU_KEYS: List<Preferences.Key<*>> = listOf(
    PlayerKeys.KEY_DANMAKU_ENABLED, PlayerKeys.KEY_DANMAKU_ALPHA,
    PlayerKeys.KEY_DANMAKU_SCALE, PlayerKeys.KEY_DANMAKU_SPEED_SCALE,
    PlayerKeys.KEY_DANMAKU_AREA_MODE, PlayerKeys.KEY_DANMAKU_MAX_VISIBLE_COMMENTS,
    PlayerKeys.KEY_DANMAKU_SHOW_FIXED_COMMENTS,
)
private val ALL_NG_KEYS: List<Preferences.Key<*>> = listOf(
    NgKeys.KEY_HIDE_184, NgKeys.KEY_MIN_SCORE, NgKeys.KEY_NG_USER_IDS,
    NgKeys.KEY_NG_WORDS, NgKeys.KEY_NG_REGEX_PATTERNS,
)
private val ALL_WATCHED_TAG_KEYS: List<Preferences.Key<*>> = listOf(
    WatchedTagPreferencesDataSource.PreferencesKeys.KEY_WATCHED_TAGS_JSON,
)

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
        watchedTagPreferences: WatchedTagPreferencesDataSource? = null,
        hasWatchedTags: Boolean = false,
    ): BackupPreferencesSnapshot {
        val writersByStore = linkedMapOf<DataStore<Preferences>, MutableList<Pair<List<Preferences.Key<*>>, (MutablePreferences) -> Unit>>>()

        fun register(store: DataStore<Preferences>, keys: List<Preferences.Key<*>>, writer: (MutablePreferences) -> Unit) {
            writersByStore.getOrPut(store) { mutableListOf() }.add(keys to writer)
        }

        if (sections.themeSettings) {
            register(themePreferences.preferenceStore, ALL_THEME_KEYS) { prefs ->
                val themeMode = runCatching { AppThemeMode.valueOf(root.themeSettings.themeMode) }.getOrDefault(AppThemeMode.HYPER_OS)
                val darkConfig = runCatching { DarkThemeConfig.valueOf(root.themeSettings.darkThemeConfig) }.getOrDefault(DarkThemeConfig.FOLLOW_SYSTEM)
                prefs[ThemeKeys.KEY_THEME_MODE] = themeMode.name
                prefs[ThemeKeys.KEY_DARK_CONFIG] = darkConfig.name
                prefs[ThemeKeys.KEY_DYNAMIC_COLOR] = root.themeSettings.isDynamicColor
                prefs[ThemeKeys.KEY_AMOLED_BLACK] = root.themeSettings.isAmoledBlack
                prefs[ThemeKeys.KEY_BLUR_ENABLED] = root.themeSettings.isBlurEnabled
                val incomingOrder = root.themeSettings.homeTabOrder
                val incomingHidden = root.themeSettings.hiddenHomeTabs
                val incomingDefault = root.themeSettings.defaultHomeMode
                if (incomingOrder != null && incomingHidden != null) {
                    val baseDefault = incomingDefault ?: prefs[ThemeKeys.KEY_DEFAULT_HOME_MODE]
                    val resolved = HomeTabLayout.resolveFromIds(
                        orderedModeNames = incomingOrder,
                        hiddenModeNames = incomingHidden.toSet(),
                        defaultHomeModeName = baseDefault,
                    )
                    prefs[ThemeKeys.KEY_HOME_TAB_ORDER] = resolved.encodeOrder()
                    prefs[ThemeKeys.KEY_HOME_TAB_HIDDEN] = resolved.encodeHiddenModes()
                    if (incomingDefault != null || prefs[ThemeKeys.KEY_DEFAULT_HOME_MODE] != resolved.defaultHomeMode.name) {
                        prefs[ThemeKeys.KEY_DEFAULT_HOME_MODE] = resolved.defaultHomeMode.name
                    }
                } else if (incomingDefault != null) {
                    val resolved = HomeTabLayout.resolveFromStorage(
                        orderedModeNames = prefs[ThemeKeys.KEY_HOME_TAB_ORDER],
                        hiddenModeNames = prefs[ThemeKeys.KEY_HOME_TAB_HIDDEN],
                        defaultHomeModeName = incomingDefault,
                    )
                    prefs[ThemeKeys.KEY_DEFAULT_HOME_MODE] = resolved.defaultHomeMode.name
                }
            }
        }
        if (sections.playerSettings) {
            register(playerPreferences.preferenceStore, ALL_PLAYER_SETTINGS_KEYS) { prefs ->
                prefs[PlayerKeys.KEY_GESTURE_MODE] = PlayerGestureMode.fromName(root.playerSettings.gestureMode).name
                prefs[PlayerKeys.KEY_AUTOPLAY_ENABLED] = root.playerSettings.isAutoplayEnabled
                prefs[PlayerKeys.KEY_DOUBLE_TAP_SEEK_SECONDS] = root.playerSettings.doubleTapSeekSeconds
                prefs[PlayerKeys.KEY_USE_NICOVIDEO_GAY] = root.playerSettings.useNicovideoGay
                prefs[PlayerKeys.KEY_DEFAULT_QUALITY_WIFI] = QualityPreference.fromName(root.playerSettings.defaultQualityWifi).name
                prefs[PlayerKeys.KEY_DEFAULT_QUALITY_CELLULAR] = QualityPreference.fromName(root.playerSettings.defaultQualityCellular).name
                prefs[PlayerKeys.KEY_COEXIST_AUDIO] = root.playerSettings.coexistAudio
                prefs[PlayerKeys.KEY_AUTO_ENTER_PIP] = root.playerSettings.autoEnterPip
                prefs[PlayerKeys.KEY_SHOW_SHORTS_BOTTOM_TAB] = root.playerSettings.showShortsBottomTab
                prefs[PlayerKeys.KEY_RESUME_PLAYBACK_ENABLED] = root.playerSettings.isResumePlaybackEnabled
            }
        }
        if (sections.danmakuSettings) {
            register(playerPreferences.preferenceStore, ALL_DANMAKU_KEYS) { prefs ->
                prefs[PlayerKeys.KEY_DANMAKU_ENABLED] = root.danmakuSettings.isEnabled
                prefs[PlayerKeys.KEY_DANMAKU_ALPHA] = normalizeDanmakuAlpha(root.danmakuSettings.alpha)
                prefs[PlayerKeys.KEY_DANMAKU_SCALE] = normalizeDanmakuScale(root.danmakuSettings.scale)
                prefs[PlayerKeys.KEY_DANMAKU_SPEED_SCALE] = normalizeDanmakuSpeedScale(root.danmakuSettings.speedScale)
                prefs[PlayerKeys.KEY_DANMAKU_AREA_MODE] = DanmakuAreaMode.fromName(root.danmakuSettings.areaMode).name
                prefs[PlayerKeys.KEY_DANMAKU_MAX_VISIBLE_COMMENTS] =
                    normalizeMaxVisibleComments(root.danmakuSettings.maxVisibleComments)
                prefs[PlayerKeys.KEY_DANMAKU_SHOW_FIXED_COMMENTS] = root.danmakuSettings.showFixedComments
            }
        }
        if (sections.ngConfig) {
            register(ngPreferences.preferenceStore, ALL_NG_KEYS) { prefs ->
                prefs[NgKeys.KEY_HIDE_184] = root.ngConfig.hide184Comments
                prefs[NgKeys.KEY_MIN_SCORE] = root.ngConfig.minScoreThreshold
                prefs[NgKeys.KEY_NG_USER_IDS] = root.ngConfig.ngUserIds.toSet()
                prefs[NgKeys.KEY_NG_WORDS] = root.ngConfig.ngWords.toSet()
                prefs[NgKeys.KEY_NG_REGEX_PATTERNS] = compiledRegexes.map { it.pattern }.toSet()
            }
        }
        if (hasWatchedTags && watchedTagPreferences != null) {
            register(watchedTagPreferences.preferenceStore, ALL_WATCHED_TAG_KEYS) { prefs ->
                prefs[WatchedTagPreferencesDataSource.PreferencesKeys.KEY_WATCHED_TAGS_JSON] =
                    watchedTagPreferences.encodeTags(root.watchedTags)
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
