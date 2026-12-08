package com.github.stm7128.hycohyco.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.github.stm7128.hycohyco.player.SleepTimerMode
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoDropdownPreference
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoPreferenceSection
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoSwitchPreference

/**
 * 再生設定シート内のスリープタイマー & バックグラウンド再生設定セクション
 */
@Composable
fun PlayerSettingsTimerSection(
    currentTimerMode: SleepTimerMode,
    remainingSeconds: Int?,
    onTimerModeSelected: (SleepTimerMode) -> Unit,
    isCoexistAudio: Boolean,
    onCoexistAudioChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    isAutoEnterPip: Boolean = true,
    onAutoEnterPipChange: (Boolean) -> Unit = {}
) {
    val timerSummary = when {
        remainingSeconds != null && remainingSeconds > 0 ->
            "自動停止まで残り: ${formatDuration(remainingSeconds * 1000L)}"
        currentTimerMode == SleepTimerMode.END_OF_VIDEO ->
            "この動画の終了時に自動停止"
        else ->
            "設定時間経過後に動画の再生を自動停止"
    }
    val timerIndex = SleepTimerMode.entries.indexOf(currentTimerMode).coerceAtLeast(0)

    HycoPreferenceSection(
        title = "タイマー・バックグラウンド",
        modifier = modifier
    ) {
        HycoDropdownPreference(
            title = "スリープタイマー",
            summary = timerSummary,
            items = SleepTimerMode.entries.map { it.label },
            selectedIndex = timerIndex,
            onSelectedIndexChange = { index ->
                SleepTimerMode.entries.getOrNull(index)?.let(onTimerModeSelected)
            }
        )

        HycoSwitchPreference(
            title = "他アプリの音と同時再生",
            summary = "ゲームや音楽アプリの音を止めずに裏で再生（オーディオフォーカスを要求しない）",
            checked = isCoexistAudio,
            onCheckedChange = onCoexistAudioChange
        )

        HycoSwitchPreference(
            title = "ホーム移動時に自動でPiP小窓化",
            summary = "オフにすると小窓を出さずバックグラウンド再生＋スーパー島（通知）へ移行します",
            checked = isAutoEnterPip,
            onCheckedChange = onAutoEnterPipChange
        )
    }
}
