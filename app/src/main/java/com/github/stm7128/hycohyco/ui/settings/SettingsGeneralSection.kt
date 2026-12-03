package com.github.stm7128.hycohyco.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.HomeMode
import com.github.stm7128.hycohyco.domain.model.PlayerGestureMode
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoDropdownPreference
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoPreferenceSection
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoSwitchPreference

private val DOUBLE_TAP_SEEK_OPTIONS = listOf(5, 10, 15, 30, 60)

/**
 * ホーム画面設定・プレイヤーグローバル動作設定・共有設定セクション
 */
@Composable
fun SettingsGeneralSection(
    defaultHomeMode: HomeMode,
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
    useNicovideoGay: Boolean,
    onUseNicovideoGayChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val homeModeIndex = HomeMode.entries.indexOf(defaultHomeMode).coerceAtLeast(0)
    val gestureModeIndex = PlayerGestureMode.entries.indexOf(gestureMode).coerceAtLeast(0)
    val doubleTapIndex = DOUBLE_TAP_SEEK_OPTIONS.indexOf(doubleTapSeekSeconds).coerceAtLeast(0)

    Column(modifier = modifier) {
        // 1. ホーム画面設定
        HycoPreferenceSection(title = "ホーム画面設定") {
            HycoDropdownPreference(
                title = "起動時の表示タブ",
                summary = "アプリ起動時に最初に開くホーム画面を選択します",
                items = HomeMode.entries.map { it.title },
                selectedIndex = homeModeIndex,
                onSelectedIndexChange = { index ->
                    HomeMode.entries.getOrNull(index)?.let(onDefaultHomeModeChanged)
                }
            )

            HycoSwitchPreference(
                title = "ボトムバーに「ショート」タブを表示",
                summary = "下部のナビゲーションバーからニコニコショートを直接開けるようにします",
                checked = showShortsBottomTab,
                onCheckedChange = onShowShortsBottomTabChanged
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 2. プレイヤー操作・再生挙動設定 (グローバル)
        HycoPreferenceSection(title = "プレイヤー操作・再生設定") {
            HycoDropdownPreference(
                title = "スライド操作（音量・輝度）",
                summary = gestureMode.description,
                items = PlayerGestureMode.entries.map { it.label },
                selectedIndex = gestureModeIndex,
                onSelectedIndexChange = { index ->
                    PlayerGestureMode.entries.getOrNull(index)?.let(onGestureModeChanged)
                }
            )

            HycoDropdownPreference(
                title = "ダブルタップのスキップ秒数",
                summary = "画面左右のダブルタップで早送り・巻き戻しする秒数",
                items = DOUBLE_TAP_SEEK_OPTIONS.map { "${it}秒" },
                selectedIndex = doubleTapIndex,
                onSelectedIndexChange = { index ->
                    DOUBLE_TAP_SEEK_OPTIONS.getOrNull(index)?.let(onDoubleTapSeekSecondsChanged)
                }
            )

            HycoSwitchPreference(
                title = "次の動画を自動再生",
                summary = "シリーズ動画の再生終了時に次の動画をカウントダウン後に自動再生します",
                checked = isAutoplayEnabled,
                onCheckedChange = onAutoplayEnabledChanged
            )

            HycoSwitchPreference(
                title = "前回の続きから再生",
                summary = "動画を開いたときに前回の再生位置から自動で再開します",
                checked = isResumePlaybackEnabled,
                onCheckedChange = onResumePlaybackEnabledChanged
            )

            HycoSwitchPreference(
                title = "ホーム移動時に自動でPiP小窓化",
                summary = "オフにすると小窓を出さずバックグラウンド再生＋スーパー島（通知）へ移行します",
                checked = isAutoEnterPip,
                onCheckedChange = onAutoEnterPipChanged
            )

            HycoSwitchPreference(
                title = "他アプリの音と同時再生",
                summary = "ゲームや音楽アプリの音を止めずに裏で再生（オーディオフォーカスを要求しない）",
                checked = isCoexistAudio,
                onCheckedChange = onCoexistAudioChanged
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 3. 共有設定
        HycoPreferenceSection(title = "共有設定") {
            HycoSwitchPreference(
                title = "共有URLを nicovideo.gay に置換",
                summary = "X (Twitter) や Discord でサムネイル・埋め込みが表示されるリンクで共有します",
                checked = useNicovideoGay,
                onCheckedChange = onUseNicovideoGayChanged
            )
        }
    }
}
