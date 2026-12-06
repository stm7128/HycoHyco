package com.github.stm7128.hycohyco.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.github.stm7128.hycohyco.domain.model.PlayerGestureMode
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoDropdownPreference
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoPreferenceSection
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoSwitchPreference

private val DOUBLE_TAP_SEEK_OPTIONS = listOf(5, 10, 15, 30, 60)
private val DOUBLE_TAP_SEEK_LABELS = DOUBLE_TAP_SEEK_OPTIONS.map { "${it}秒" }

/**
 * 再生設定シート内の再生オプション（リピート・自動再生・ジェスチャー・スキップ・SNS共有）セクション
 */
@Composable
fun PlayerSettingsPlaybackOptionsSection(
    isRepeatEnabled: Boolean,
    onRepeatToggle: (Boolean) -> Unit,
    isAutoplayEnabled: Boolean,
    onAutoplayToggle: (Boolean) -> Unit,
    isResumePlaybackEnabled: Boolean,
    onResumePlaybackToggle: (Boolean) -> Unit,
    gestureMode: PlayerGestureMode,
    onGestureModeSelected: (PlayerGestureMode) -> Unit,
    doubleTapSeekSeconds: Int,
    onDoubleTapSeekSecondsChange: (Int) -> Unit,
    useNicovideoGay: Boolean,
    onUseNicovideoGayChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val gestureIndex = PlayerGestureMode.entries.indexOf(gestureMode).coerceAtLeast(0)
    val seekIndex = DOUBLE_TAP_SEEK_OPTIONS.indexOf(doubleTapSeekSeconds).takeIf { it >= 0 } ?: 1

    HycoPreferenceSection(
        title = "再生・操作オプション",
        modifier = modifier
    ) {
        HycoSwitchPreference(
            title = "1曲リピート再生",
            summary = "動画終了時に自動で最初から再生します",
            checked = isRepeatEnabled,
            onCheckedChange = onRepeatToggle
        )

        HycoSwitchPreference(
            title = "次の動画を自動再生",
            summary = "動画終了時に次のシリーズ動画を連続再生します",
            checked = isAutoplayEnabled,
            onCheckedChange = onAutoplayToggle
        )

        HycoSwitchPreference(
            title = "前回の続きから再生",
            summary = "動画を開いたときに前回の再生位置から自動で再開します",
            checked = isResumePlaybackEnabled,
            onCheckedChange = onResumePlaybackToggle
        )

        HycoDropdownPreference(
            title = "スライド操作（音量・輝度）",
            summary = gestureMode.description,
            items = PlayerGestureMode.entries.map { it.label },
            selectedIndex = gestureIndex,
            onSelectedIndexChange = { index ->
                PlayerGestureMode.entries.getOrNull(index)?.let(onGestureModeSelected)
            }
        )

        HycoDropdownPreference(
            title = "ダブルタップのスキップ秒数",
            summary = "画面左右ダブルタップでスキップする秒数",
            items = DOUBLE_TAP_SEEK_LABELS,
            selectedIndex = seekIndex,
            onSelectedIndexChange = { index ->
                DOUBLE_TAP_SEEK_OPTIONS.getOrNull(index)?.let(onDoubleTapSeekSecondsChange)
            }
        )

        HycoSwitchPreference(
            title = "共有URLを nicovideo.gay に置換",
            summary = "X (Twitter) や Discord でサムネイル付き埋め込みが表示されるリンクで共有",
            checked = useNicovideoGay,
            onCheckedChange = onUseNicovideoGayChange
        )
    }
}
