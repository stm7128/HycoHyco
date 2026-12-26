package com.github.stm7128.hycohyco.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.domain.model.CommentNgConfig
import com.github.stm7128.hycohyco.domain.model.DarkThemeConfig
import com.github.stm7128.hycohyco.domain.model.HomeMode
import com.github.stm7128.hycohyco.domain.model.PlayerGestureMode
import com.github.stm7128.hycohyco.domain.model.QualityPreference
import com.github.stm7128.hycohyco.domain.model.ThemeSettings
import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.player.danmaku.DanmakuDisplaySettings
import com.github.stm7128.hycohyco.ui.common.AppUpdateController
import com.github.stm7128.hycohyco.ui.settings.search.SettingId
import com.github.stm7128.hycohyco.ui.settings.search.SettingsAnchorRegistry
import com.github.stm7128.hycohyco.ui.settings.search.SettingsSearchTarget
import com.github.stm7128.hycohyco.ui.settings.search.settingsSearchAnchor
import com.github.stm7128.hycohyco.ui.settings.search.settingsSearchContainer

/**
 * 設定画面の14カテゴリを縦一列に並べる非スクロール基準コンテナ。
 * 検索時の相対座標計測と全セクションのライフサイクル維持を担う。
 */
@Composable
internal fun SettingsSectionsColumn(
    anchorRegistry: SettingsAnchorRegistry,
    userSession: UserSession,
    themeSettings: ThemeSettings,
    onThemeModeChanged: (AppThemeMode) -> Unit,
    onDarkThemeConfigChanged: (DarkThemeConfig) -> Unit,
    onDynamicColorChanged: (Boolean) -> Unit,
    onAmoledBlackChanged: (Boolean) -> Unit,
    onBlurEnabledChanged: (Boolean) -> Unit,
    onDefaultHomeModeChanged: (HomeMode) -> Unit,
    showShortsBottomTab: Boolean,
    onShowShortsBottomTabChanged: (Boolean) -> Unit,
    gestureMode: PlayerGestureMode,
    onGestureModeChanged: (PlayerGestureMode) -> Unit,
    doubleTapSeekSeconds: Int,
    onDoubleTapSeekSecondsChanged: (Int) -> Unit,
    isAutoplayEnabled: Boolean,
    onAutoplayEnabledChanged: (Boolean) -> Unit,
    isResumePlaybackEnabled: Boolean,
    onResumePlaybackEnabledChanged: (Boolean) -> Unit,
    isAutoEnterPip: Boolean,
    onAutoEnterPipChanged: (Boolean) -> Unit,
    isCoexistAudio: Boolean,
    onCoexistAudioChanged: (Boolean) -> Unit,
    defaultQualityWifi: QualityPreference,
    defaultQualityCellular: QualityPreference,
    onOpenQualitySheet: (QualitySheetTarget) -> Unit,
    danmakuSettings: DanmakuDisplaySettings,
    onUpdateDanmakuSettings: (DanmakuDisplaySettings) -> Unit,
    ngConfig: CommentNgConfig,
    onUpdateNgConfig: (CommentNgConfig) -> Unit,
    useNicovideoGay: Boolean,
    onUseNicovideoGayChanged: (Boolean) -> Unit,
    syncViewModel: SettingsWatchHistorySyncViewModel? = null,
    syncUiState: SettingsWatchHistorySyncUiState? = null,
    appUpdateController: AppUpdateController? = null,
    onLoginClick: () -> Unit,
    onLogoutClick: () -> Unit,
    onProfileClick: (Long) -> Unit,
    onOpenHomeTabEditor: (() -> Unit)? = null,
    onOpenOperationGuide: () -> Unit = {},
    onOpenPlaybackStats: () -> Unit = {},
    homeTabEditorViewModel: HomeTabEditorViewModel? = null,
    canOpenHomeTabEditor: () -> Boolean = { true },
    leadingContent: @Composable () -> Unit = {},
    playbackStatsSlot: (@Composable () -> Unit)? = null,
    watchHistorySyncSlot: (@Composable () -> Unit)? = null,
    backupSlot: (@Composable () -> Unit)? = null,
    storageSlot: (@Composable () -> Unit)? = null,
    appInfoSlot: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .settingsSearchContainer(anchorRegistry),
    ) {
        leadingContent()

        // 1. ニコニコアカウント
        SettingsAccountSection(
            userSession = userSession,
            onLoginClick = onLoginClick,
            onLogoutClick = onLogoutClick,
            onProfileClick = onProfileClick,
        )

        Spacer(modifier = Modifier.height(12.dp))

        if (playbackStatsSlot != null) {
            playbackStatsSlot()
        } else {
            SettingsPlaybackStatsEntry(
                onOpenStats = onOpenPlaybackStats,
                modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.PLAYBACK_STATS)),
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 2. 外観・テーマ設定
        SettingsThemeSection(
            themeSettings = themeSettings,
            onThemeModeChanged = onThemeModeChanged,
            onDarkThemeConfigChanged = onDarkThemeConfigChanged,
            onDynamicColorChanged = onDynamicColorChanged,
            onAmoledBlackChanged = onAmoledBlackChanged,
            onBlurEnabledChanged = onBlurEnabledChanged,
        )

        Spacer(modifier = Modifier.height(16.dp))

        // 3. ホーム画面設定
        SettingsHomeSection(
            homeTabLayout = themeSettings.homeTabLayout,
            onOpenHomeTabEditor = {
                if (onOpenHomeTabEditor != null) {
                    onOpenHomeTabEditor()
                } else if (canOpenHomeTabEditor()) {
                    homeTabEditorViewModel?.openEditor()
                }
            },
            onDefaultHomeModeChanged = onDefaultHomeModeChanged,
            showShortsBottomTab = showShortsBottomTab,
            onShowShortsBottomTabChanged = onShowShortsBottomTabChanged,
        )

        Spacer(modifier = Modifier.height(16.dp))

        // 4. プレイヤー操作・再生設定
        SettingsPlayerSection(
            gestureMode = gestureMode,
            onGestureModeChanged = onGestureModeChanged,
            doubleTapSeekSeconds = doubleTapSeekSeconds,
            onDoubleTapSeekSecondsChanged = onDoubleTapSeekSecondsChanged,
            isAutoplayEnabled = isAutoplayEnabled,
            onAutoplayEnabledChanged = onAutoplayEnabledChanged,
            isResumePlaybackEnabled = isResumePlaybackEnabled,
            onResumePlaybackEnabledChanged = onResumePlaybackEnabledChanged,
            isAutoEnterPip = isAutoEnterPip,
            onAutoEnterPipChanged = onAutoEnterPipChanged,
            isCoexistAudio = isCoexistAudio,
            onCoexistAudioChanged = onCoexistAudioChanged,
        )

        Spacer(modifier = Modifier.height(16.dp))

        // 5. デフォルト画質設定
        SettingsQualitySection(
            defaultQualityWifi = defaultQualityWifi,
            defaultQualityCellular = defaultQualityCellular,
            onOpenQualitySheet = onOpenQualitySheet,
        )

        Spacer(modifier = Modifier.height(16.dp))

        // 6. 弾幕・コメント表示設定
        SettingsDanmakuSection(
            danmakuSettings = danmakuSettings,
            onUpdateDanmakuSettings = onUpdateDanmakuSettings,
        )

        Spacer(modifier = Modifier.height(16.dp))

        // 7. コメント NG フィルター
        SettingsNgFilterSection(
            ngConfig = ngConfig,
            onUpdateNgConfig = onUpdateNgConfig,
        )

        Spacer(modifier = Modifier.height(16.dp))

        // 8. 共有設定
        SettingsShareSection(
            useNicovideoGay = useNicovideoGay,
            onUseNicovideoGayChanged = onUseNicovideoGayChanged,
        )

        Spacer(modifier = Modifier.height(16.dp))

        // 9. 視聴履歴の同期
        if (watchHistorySyncSlot != null) {
            watchHistorySyncSlot()
        } else if (syncViewModel != null) {
            SettingsWatchHistorySyncSection(
                userSession = userSession,
                viewModel = syncViewModel,
                externalUiState = syncUiState,
            )
        } else {
            SettingsWatchHistorySyncSection(userSession = userSession)
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 10. データ管理・バックアップ
        if (backupSlot != null) {
            backupSlot()
        } else {
            SettingsBackupSection()
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 11. ストレージ
        if (storageSlot != null) {
            storageSlot()
        } else {
            SettingsStorageSection()
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 12. アプリ情報・13. アップデート・14. サポート・フィードバック
        if (appInfoSlot != null) {
            appInfoSlot()
        } else if (appUpdateController != null) {
            SettingsAppInfoSection(
                themeSettings = themeSettings,
                onOpenOperationGuide = onOpenOperationGuide,
                appUpdateController = appUpdateController,
            )
        } else {
            SettingsAppInfoSection(
                themeSettings = themeSettings,
                onOpenOperationGuide = onOpenOperationGuide,
            )
        }
    }

    if (homeTabEditorViewModel != null) {
        HomeTabEditorOverlay(viewModel = homeTabEditorViewModel)
    }
}
