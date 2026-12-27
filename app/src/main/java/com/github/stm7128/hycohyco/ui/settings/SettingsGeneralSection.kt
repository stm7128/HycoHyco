package com.github.stm7128.hycohyco.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.github.stm7128.hycohyco.domain.model.HomeMode
import com.github.stm7128.hycohyco.domain.model.HomeTabLayout
import com.github.stm7128.hycohyco.domain.model.PlayerGestureMode
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoArrowPreference
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoDropdownPreference
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoPreferenceSection
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoSwitchPreference
import com.github.stm7128.hycohyco.ui.settings.search.SettingId
import com.github.stm7128.hycohyco.ui.settings.search.SettingsCatalog
import com.github.stm7128.hycohyco.ui.settings.search.SettingsCategoryId
import com.github.stm7128.hycohyco.ui.settings.search.SettingsSearchTarget
import com.github.stm7128.hycohyco.ui.settings.search.settingsSearchAnchor

private val DOUBLE_TAP_SEEK_OPTIONS = listOf(5, 10, 15, 30, 60)

/**
 * ホーム画面設定セクション。
 */
@Composable
fun SettingsHomeSection(
    homeTabLayout: HomeTabLayout,
    onOpenHomeTabEditor: () -> Unit,
    onDefaultHomeModeChanged: (HomeMode) -> Unit,
    showShortsBottomTab: Boolean,
    onShowShortsBottomTabChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val visibleModes = homeTabLayout.visibleModes
    val homeModeIndex = visibleModes.indexOf(homeTabLayout.defaultHomeMode).coerceAtLeast(0)

    HycoPreferenceSection(
        title = SettingsCatalog.titleOf(SettingsCategoryId.HOME),
        modifier = modifier.settingsSearchAnchor(SettingsSearchTarget.Category(SettingsCategoryId.HOME)),
    ) {
        HycoArrowPreference(
            title = SettingsCatalog.titleOf(SettingId.HOME_TAB_LAYOUT),
            summary = buildHomeTabLayoutSummary(homeTabLayout),
            onClick = onOpenHomeTabEditor,
            modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.HOME_TAB_LAYOUT)),
        )

        HycoDropdownPreference(
            title = SettingsCatalog.titleOf(SettingId.DEFAULT_HOME_MODE),
            summary = "アプリ起動時に最初に開くホーム画面を選択します",
            items = visibleModes.map { it.title },
            selectedIndex = homeModeIndex,
            onSelectedIndexChange = { index ->
                visibleModes.getOrNull(index)?.let(onDefaultHomeModeChanged)
            },
            modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.DEFAULT_HOME_MODE)),
        )

        HycoSwitchPreference(
            title = SettingsCatalog.titleOf(SettingId.SHOW_SHORTS_BOTTOM_TAB),
            summary = "下部のナビゲーションバーからニコニコショートを直接開けるようにします",
            checked = showShortsBottomTab,
            onCheckedChange = onShowShortsBottomTabChanged,
            modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.SHOW_SHORTS_BOTTOM_TAB)),
        )
    }
}

private fun buildHomeTabLayoutSummary(layout: HomeTabLayout): String {
    val visibleText = layout.visibleModes.joinToString("・") { it.title }
    return if (layout.hiddenModes.isEmpty()) {
        "表示順: $visibleText"
    } else {
        "表示: $visibleText（非表示 ${layout.hiddenModes.size}件）"
    }
}

/**
 * プレイヤー操作・再生設定セクション（グローバル）。
 */
@Composable
fun SettingsPlayerSection(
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
    modifier: Modifier = Modifier,
) {
    val gestureModeIndex = PlayerGestureMode.entries.indexOf(gestureMode).coerceAtLeast(0)
    val doubleTapIndex = DOUBLE_TAP_SEEK_OPTIONS.indexOf(doubleTapSeekSeconds).coerceAtLeast(0)

    HycoPreferenceSection(
        title = SettingsCatalog.titleOf(SettingsCategoryId.PLAYER),
        modifier = modifier.settingsSearchAnchor(SettingsSearchTarget.Category(SettingsCategoryId.PLAYER)),
    ) {
        HycoDropdownPreference(
            title = SettingsCatalog.titleOf(SettingId.GESTURE_MODE),
            summary = gestureMode.description,
            items = PlayerGestureMode.entries.map { it.label },
            selectedIndex = gestureModeIndex,
            onSelectedIndexChange = { index ->
                PlayerGestureMode.entries.getOrNull(index)?.let(onGestureModeChanged)
            },
            modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.GESTURE_MODE)),
        )

        HycoDropdownPreference(
            title = SettingsCatalog.titleOf(SettingId.DOUBLE_TAP_SEEK_SECONDS),
            summary = "画面左右のダブルタップで早送り・巻き戻しする秒数",
            items = DOUBLE_TAP_SEEK_OPTIONS.map { "${it}秒" },
            selectedIndex = doubleTapIndex,
            onSelectedIndexChange = { index ->
                DOUBLE_TAP_SEEK_OPTIONS.getOrNull(index)?.let(onDoubleTapSeekSecondsChanged)
            },
            modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.DOUBLE_TAP_SEEK_SECONDS)),
        )

        HycoSwitchPreference(
            title = SettingsCatalog.titleOf(SettingId.AUTOPLAY_ENABLED),
            summary = "シリーズ動画の再生終了時に次の動画をカウントダウン後に自動再生します",
            checked = isAutoplayEnabled,
            onCheckedChange = onAutoplayEnabledChanged,
            modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.AUTOPLAY_ENABLED)),
        )

        HycoSwitchPreference(
            title = SettingsCatalog.titleOf(SettingId.RESUME_PLAYBACK_ENABLED),
            summary = "動画を開いたときに前回の再生位置から自動で再開します",
            checked = isResumePlaybackEnabled,
            onCheckedChange = onResumePlaybackEnabledChanged,
            modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.RESUME_PLAYBACK_ENABLED)),
        )

        HycoSwitchPreference(
            title = SettingsCatalog.titleOf(SettingId.AUTO_ENTER_PIP),
            summary = "オフにすると小窓を出さずバックグラウンド再生（通知コントローラー）へ移行します",
            checked = isAutoEnterPip,
            onCheckedChange = onAutoEnterPipChanged,
            modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.AUTO_ENTER_PIP)),
        )

        HycoSwitchPreference(
            title = SettingsCatalog.titleOf(SettingId.COEXIST_AUDIO),
            summary = "ゲームや音楽アプリの音を止めずに裏で再生（オーディオフォーカスを要求しない）",
            checked = isCoexistAudio,
            onCheckedChange = onCoexistAudioChanged,
            modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.COEXIST_AUDIO)),
        )
    }
}

/**
 * 共有設定セクション。
 */
@Composable
fun SettingsShareSection(
    useNicovideoGay: Boolean,
    onUseNicovideoGayChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    HycoPreferenceSection(
        title = SettingsCatalog.titleOf(SettingsCategoryId.SHARE),
        modifier = modifier.settingsSearchAnchor(SettingsSearchTarget.Category(SettingsCategoryId.SHARE)),
    ) {
        HycoSwitchPreference(
            title = SettingsCatalog.titleOf(SettingId.USE_NICOVIDEO_GAY),
            summary = "X (Twitter) や Discord でサムネイル・埋め込みが表示されるリンクで共有します",
            checked = useNicovideoGay,
            onCheckedChange = onUseNicovideoGayChanged,
            modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.USE_NICOVIDEO_GAY)),
        )
    }
}
