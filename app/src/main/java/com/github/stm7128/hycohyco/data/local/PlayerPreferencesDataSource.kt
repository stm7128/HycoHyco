package com.github.stm7128.hycohyco.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.github.stm7128.hycohyco.domain.model.PlayerGestureMode
import com.github.stm7128.hycohyco.domain.model.QualityPreference
import com.github.stm7128.hycohyco.domain.model.DanmakuAreaMode
import com.github.stm7128.hycohyco.domain.model.DanmakuDisplaySettings
import com.github.stm7128.hycohyco.domain.model.normalizeDanmakuAlpha
import com.github.stm7128.hycohyco.domain.model.normalizeDanmakuScale
import com.github.stm7128.hycohyco.domain.model.normalizeDanmakuSpeedScale
import com.github.stm7128.hycohyco.domain.model.normalizeMaxVisibleComments
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.IOException

/**
 * プレイヤーおよび弾幕関連の環境設定（ジェスチャー・自動再生・弾幕描画等）を保持する DataStore データソース
 */
class PlayerPreferencesDataSource(
    private val dataStore: DataStore<Preferences>
) {
    internal val preferenceStore: DataStore<Preferences>
        get() = dataStore
    internal object PreferencesKeys {
        val KEY_GESTURE_MODE = stringPreferencesKey("player_gesture_mode")
        val KEY_AUTOPLAY_ENABLED = booleanPreferencesKey("is_autoplay_enabled")
        val KEY_DOUBLE_TAP_SEEK_SECONDS = intPreferencesKey("double_tap_seek_seconds")
        val KEY_USE_NICOVIDEO_GAY = booleanPreferencesKey("use_nicovideo_gay")
        val KEY_DEFAULT_QUALITY_WIFI = stringPreferencesKey("default_quality_wifi")
        val KEY_DEFAULT_QUALITY_CELLULAR = stringPreferencesKey("default_quality_cellular")
        val KEY_COEXIST_AUDIO = booleanPreferencesKey("coexist_audio_focus")
        val KEY_AUTO_ENTER_PIP = booleanPreferencesKey("auto_enter_pip")
        val KEY_SHOW_SHORTS_BOTTOM_TAB = booleanPreferencesKey("show_shorts_bottom_tab")
        val KEY_RESUME_PLAYBACK_ENABLED = booleanPreferencesKey("is_resume_playback_enabled")
        val KEY_SLEEP_TIMER_CUSTOM_MINUTES = intPreferencesKey("sleep_timer_custom_minutes")

        // 弾幕表示設定キー
        val KEY_DANMAKU_ENABLED = booleanPreferencesKey("danmaku_enabled")
        val KEY_DANMAKU_ALPHA = floatPreferencesKey("danmaku_alpha")
        val KEY_DANMAKU_SCALE = floatPreferencesKey("danmaku_scale")
        val KEY_DANMAKU_SPEED_SCALE = floatPreferencesKey("danmaku_speed_scale")
        val KEY_DANMAKU_AREA_MODE = stringPreferencesKey("danmaku_area_mode")
        val KEY_DANMAKU_MAX_VISIBLE_COMMENTS = intPreferencesKey("danmaku_max_visible_comments")
        val KEY_DANMAKU_SHOW_FIXED_COMMENTS = booleanPreferencesKey("danmaku_show_fixed_comments")
    }

    private val safeData: Flow<Preferences> = dataStore.data.catch { exception ->
        if (exception is IOException) emit(emptyPreferences()) else throw exception
    }

    /** スライドジェスチャーの有効モード Flow */
    val gestureMode: Flow<PlayerGestureMode> = safeData
        .map { PlayerGestureMode.fromName(it[PreferencesKeys.KEY_GESTURE_MODE]) }
        .distinctUntilChanged()

    /** 次の動画の自動再生が有効かどうか Flow (デフォルト: true) */
    val autoplayEnabled: Flow<Boolean> = safeData
        .map { it[PreferencesKeys.KEY_AUTOPLAY_ENABLED] ?: true }
        .distinctUntilChanged()

    /** 左右ダブルタップのシーク秒数 Flow (デフォルト: 10秒、5〜60秒に制限) */
    val doubleTapSeekSeconds: Flow<Int> = safeData
        .map {
            (it[PreferencesKeys.KEY_DOUBLE_TAP_SEEK_SECONDS] ?: DEFAULT_DOUBLE_TAP_SEEK_SECONDS)
                .coerceIn(MIN_DOUBLE_TAP_SEEK_SECONDS, MAX_DOUBLE_TAP_SEEK_SECONDS)
        }
        .distinctUntilChanged()

    /** 共有時に nicovideo.gay を使用するかどうか Flow (デフォルト: false) */
    val useNicovideoGay: Flow<Boolean> = safeData
        .map { it[PreferencesKeys.KEY_USE_NICOVIDEO_GAY] ?: false }
        .distinctUntilChanged()

    /** Wi-Fi 接続時のデフォルト画質 Flow (デフォルト: AUTO) */
    val defaultQualityWifi: Flow<QualityPreference> = safeData
        .map { QualityPreference.fromName(it[PreferencesKeys.KEY_DEFAULT_QUALITY_WIFI]) }
        .distinctUntilChanged()

    /** モバイルデータ通信時のデフォルト画質 Flow (デフォルト: P360) */
    val defaultQualityCellular: Flow<QualityPreference> = safeData
        .map { prefs ->
            val name = prefs[PreferencesKeys.KEY_DEFAULT_QUALITY_CELLULAR]
            if (name != null) QualityPreference.fromName(name) else QualityPreference.P360
        }
        .distinctUntilChanged()

    /** 他アプリと音声を共存（同時再生）させるかどうか Flow (デフォルト: false) */
    val coexistAudio: Flow<Boolean> = safeData
        .map { it[PreferencesKeys.KEY_COEXIST_AUDIO] ?: false }
        .distinctUntilChanged()

    /** ホーム画面移動時に自動で PiP 小窓へ移行するかどうか Flow (デフォルト: true) */
    val autoEnterPip: Flow<Boolean> = safeData
        .map { it[PreferencesKeys.KEY_AUTO_ENTER_PIP] ?: true }
        .distinctUntilChanged()

    /** ボトムバーに「ショート」タブを表示するかどうか Flow (デフォルト: true) */
    val showShortsBottomTab: Flow<Boolean> = safeData
        .map { it[PreferencesKeys.KEY_SHOW_SHORTS_BOTTOM_TAB] ?: true }
        .distinctUntilChanged()

    /** 前回の続きから自動レジューム再生するかどうか Flow (デフォルト: true) */
    val isResumePlaybackEnabled: Flow<Boolean> = safeData
        .map { it[PreferencesKeys.KEY_RESUME_PLAYBACK_ENABLED] ?: true }
        .distinctUntilChanged()

    /** 前回設定したスリープタイマーのカスタム分数 Flow (デフォルト: 20分、1〜180分に制限) */
    val sleepTimerCustomMinutes: Flow<Int> = safeData
        .map {
            (it[PreferencesKeys.KEY_SLEEP_TIMER_CUSTOM_MINUTES] ?: DEFAULT_SLEEP_TIMER_CUSTOM_MINUTES)
                .coerceIn(MIN_SLEEP_TIMER_CUSTOM_MINUTES, MAX_SLEEP_TIMER_CUSTOM_MINUTES)
        }
        .distinctUntilChanged()

    /** 弾幕表示・描画設定 Flow (デフォルト: 表示ON, 透明度90%, 等倍, 全画面) */
    val danmakuSettings: Flow<DanmakuDisplaySettings> = safeData
        .map { prefs ->
            DanmakuDisplaySettings(
                isEnabled = prefs[PreferencesKeys.KEY_DANMAKU_ENABLED] ?: true,
                alpha = normalizeDanmakuAlpha(prefs[PreferencesKeys.KEY_DANMAKU_ALPHA] ?: 0.90f),
                scale = normalizeDanmakuScale(prefs[PreferencesKeys.KEY_DANMAKU_SCALE] ?: 1.0f),
                speedScale = normalizeDanmakuSpeedScale(prefs[PreferencesKeys.KEY_DANMAKU_SPEED_SCALE] ?: 1.0f),
                areaMode = DanmakuAreaMode.fromName(prefs[PreferencesKeys.KEY_DANMAKU_AREA_MODE]),
                maxVisibleComments = normalizeMaxVisibleComments(
                    prefs[PreferencesKeys.KEY_DANMAKU_MAX_VISIBLE_COMMENTS] ?: 0
                ),
                showFixedComments = prefs[PreferencesKeys.KEY_DANMAKU_SHOW_FIXED_COMMENTS] ?: true
            )
        }
        .distinctUntilChanged()

    suspend fun setGestureMode(mode: PlayerGestureMode) {
        dataStore.edit { it[PreferencesKeys.KEY_GESTURE_MODE] = mode.name }
    }

    suspend fun setAutoplayEnabled(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.KEY_AUTOPLAY_ENABLED] = enabled }
    }

    suspend fun setDoubleTapSeekSeconds(seconds: Int) {
        dataStore.edit {
            it[PreferencesKeys.KEY_DOUBLE_TAP_SEEK_SECONDS] =
                seconds.coerceIn(MIN_DOUBLE_TAP_SEEK_SECONDS, MAX_DOUBLE_TAP_SEEK_SECONDS)
        }
    }

    suspend fun setUseNicovideoGay(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.KEY_USE_NICOVIDEO_GAY] = enabled }
    }

    suspend fun setDefaultQualityWifi(quality: QualityPreference) {
        dataStore.edit { it[PreferencesKeys.KEY_DEFAULT_QUALITY_WIFI] = quality.name }
    }

    suspend fun setDefaultQualityCellular(quality: QualityPreference) {
        dataStore.edit { it[PreferencesKeys.KEY_DEFAULT_QUALITY_CELLULAR] = quality.name }
    }

    suspend fun setCoexistAudio(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.KEY_COEXIST_AUDIO] = enabled }
    }

    suspend fun setAutoEnterPip(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.KEY_AUTO_ENTER_PIP] = enabled }
    }

    suspend fun setShowShortsBottomTab(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.KEY_SHOW_SHORTS_BOTTOM_TAB] = enabled }
    }

    suspend fun setResumePlaybackEnabled(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.KEY_RESUME_PLAYBACK_ENABLED] = enabled }
    }

    suspend fun setSleepTimerCustomMinutes(minutes: Int) {
        dataStore.edit {
            it[PreferencesKeys.KEY_SLEEP_TIMER_CUSTOM_MINUTES] =
                minutes.coerceIn(MIN_SLEEP_TIMER_CUSTOM_MINUTES, MAX_SLEEP_TIMER_CUSTOM_MINUTES)
        }
    }

    /** 弾幕表示・描画設定を一括保存する */
    suspend fun setDanmakuSettings(settings: DanmakuDisplaySettings) {
        dataStore.edit { prefs ->
            prefs[PreferencesKeys.KEY_DANMAKU_ENABLED] = settings.isEnabled
            prefs[PreferencesKeys.KEY_DANMAKU_ALPHA] = normalizeDanmakuAlpha(settings.alpha)
            prefs[PreferencesKeys.KEY_DANMAKU_SCALE] = normalizeDanmakuScale(settings.scale)
            prefs[PreferencesKeys.KEY_DANMAKU_SPEED_SCALE] = normalizeDanmakuSpeedScale(settings.speedScale)
            prefs[PreferencesKeys.KEY_DANMAKU_AREA_MODE] = settings.areaMode.name
            prefs[PreferencesKeys.KEY_DANMAKU_MAX_VISIBLE_COMMENTS] =
                normalizeMaxVisibleComments(settings.maxVisibleComments)
            prefs[PreferencesKeys.KEY_DANMAKU_SHOW_FIXED_COMMENTS] = settings.showFixedComments
        }
    }
}

// バックアップ復元側の範囲と一致させる
internal const val MIN_DOUBLE_TAP_SEEK_SECONDS = 5
internal const val MAX_DOUBLE_TAP_SEEK_SECONDS = 60
private const val DEFAULT_DOUBLE_TAP_SEEK_SECONDS = 10
internal const val MIN_SLEEP_TIMER_CUSTOM_MINUTES = 1
internal const val MAX_SLEEP_TIMER_CUSTOM_MINUTES = 180
internal const val DEFAULT_SLEEP_TIMER_CUSTOM_MINUTES = 20
