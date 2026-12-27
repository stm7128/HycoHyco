package com.github.stm7128.hycohyco.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.player.SleepTimerManager
import com.github.stm7128.hycohyco.player.SleepTimerMode
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoDropdownPreference
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoPreferenceSection
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoSwitchPreference
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextButton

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
    onAutoEnterPipChange: (Boolean) -> Unit = {},
    customTimerMinutes: Int = SleepTimerManager.DEFAULT_CUSTOM_MINUTES,
    onCustomTimerMinutesSelected: (Int) -> Unit = {},
    onExtendTimer: () -> Unit = {},
) {
    var showCustomDialog by remember { mutableStateOf(false) }
    val safeCustomMinutes = customTimerMinutes.coerceIn(
        SleepTimerManager.MIN_CUSTOM_MINUTES,
        SleepTimerManager.MAX_CUSTOM_MINUTES,
    )
    val isCountingDown = remainingSeconds != null && remainingSeconds > 0
    val timerSummary = when {
        isCountingDown -> "自動停止まで残り: ${formatDuration(remainingSeconds * 1000L)}"
        currentTimerMode == SleepTimerMode.END_OF_VIDEO -> "この動画の終了時に自動停止"
        else -> "設定時間経過後に動画の再生を自動停止"
    }
    val timerIndex = SleepTimerMode.entries.indexOf(currentTimerMode).coerceAtLeast(0)
    val timerItems = SleepTimerMode.entries.map { mode ->
        if (mode == SleepTimerMode.CUSTOM) "カスタム (${safeCustomMinutes}分)" else mode.label
    }

    HycoPreferenceSection(
        title = "タイマー・バックグラウンド",
        modifier = modifier
    ) {
        HycoDropdownPreference(
            title = "スリープタイマー",
            summary = timerSummary,
            items = timerItems,
            selectedIndex = timerIndex,
            onSelectedIndexChange = { index ->
                val selected = SleepTimerMode.entries.getOrNull(index) ?: return@HycoDropdownPreference
                if (selected == SleepTimerMode.CUSTOM) {
                    showCustomDialog = true
                } else {
                    onTimerModeSelected(selected)
                }
            }
        )

        if (isCountingDown) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HycoButton(
                    text = "+${SleepTimerManager.DEFAULT_EXTEND_MINUTES}分",
                    onClick = onExtendTimer,
                    isOutlined = true,
                )
                HycoTextButton(
                    text = "解除",
                    onClick = { onTimerModeSelected(SleepTimerMode.OFF) },
                    contentColor = HycoTheme.colors.error,
                )
            }
        }

        HycoSwitchPreference(
            title = "他アプリの音と同時再生",
            summary = "ゲームや音楽アプリの音を止めずに裏で再生（オーディオフォーカスを要求しない）",
            checked = isCoexistAudio,
            onCheckedChange = onCoexistAudioChange
        )

        HycoSwitchPreference(
            title = "ホーム移動時に自動でPiP小窓化",
            summary = "オフにすると小窓を出さずバックグラウンド再生（通知コントローラー）へ移行します",
            checked = isAutoEnterPip,
            onCheckedChange = onAutoEnterPipChange
        )
    }

    SleepTimerCustomDialog(
        visible = showCustomDialog,
        initialMinutes = safeCustomMinutes,
        onDismissRequest = { showCustomDialog = false },
        onConfirmMinutes = onCustomTimerMinutesSelected,
    )
}
