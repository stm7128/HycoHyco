package com.github.stm7128.hycohyco.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.DownloadType
import com.github.stm7128.hycohyco.domain.model.PlayerGestureMode
import com.github.stm7128.hycohyco.domain.model.VideoQualityOption
import com.github.stm7128.hycohyco.player.SleepTimerMode
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoModalBottomSheet

/**
 * 動画再生設定ボトムシート（画質・再生速度・タイマー・再生動作・オフライン保存）
 */
@Composable
fun PlayerSettingsSheet(
    visible: Boolean,
    onDismissRequest: () -> Unit,
    currentSpeed: Float,
    onSpeedSelected: (Float) -> Unit,
    isRepeatEnabled: Boolean,
    onRepeatToggle: (Boolean) -> Unit,
    availableQualities: List<VideoQualityOption>,
    selectedQualityId: String?,
    onQualitySelected: (String) -> Unit,
    modifier: Modifier = Modifier,
    gestureMode: PlayerGestureMode = PlayerGestureMode.FULLSCREEN_ONLY,
    onGestureModeSelected: (PlayerGestureMode) -> Unit = {},
    onDownloadSelected: (DownloadType) -> Unit = {},
    canDownload: Boolean = true,
    isAutoplayEnabled: Boolean = true,
    onAutoplayToggle: (Boolean) -> Unit = {},
    isResumePlaybackEnabled: Boolean = true,
    onResumePlaybackToggle: (Boolean) -> Unit = {},
    doubleTapSeekSeconds: Int = 10,
    onDoubleTapSeekSecondsChange: (Int) -> Unit = {},
    useNicovideoGay: Boolean = false,
    onUseNicovideoGayChange: (Boolean) -> Unit = {},
    currentTimerMode: SleepTimerMode = SleepTimerMode.OFF,
    remainingTimerSeconds: Int? = null,
    onTimerModeSelected: (SleepTimerMode) -> Unit = {},
    customTimerMinutes: Int = 20,
    onCustomTimerMinutesSelected: (Int) -> Unit = {},
    onExtendTimer: () -> Unit = {},
    isCoexistAudio: Boolean = false,
    onCoexistAudioChange: (Boolean) -> Unit = {},
    isAutoEnterPip: Boolean = true,
    onAutoEnterPipChange: (Boolean) -> Unit = {},
    onDismissFinished: () -> Unit = {},
) {
    HycoModalBottomSheet(
        visible = visible,
        title = "再生設定",
        allowPartialExpand = true,
        onDismissRequest = onDismissRequest,
        onDismissFinished = onDismissFinished,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. 再生速度・画質
            PlayerSettingsQualitySection(
                currentSpeed = currentSpeed,
                onSpeedSelected = onSpeedSelected,
                availableQualities = availableQualities,
                selectedQualityId = selectedQualityId,
                onQualitySelected = onQualitySelected
            )

            // 2. タイマー・バックグラウンド設定
            PlayerSettingsTimerSection(
                currentTimerMode = currentTimerMode,
                remainingSeconds = remainingTimerSeconds,
                onTimerModeSelected = onTimerModeSelected,
                customTimerMinutes = customTimerMinutes,
                onCustomTimerMinutesSelected = onCustomTimerMinutesSelected,
                onExtendTimer = onExtendTimer,
                isCoexistAudio = isCoexistAudio,
                onCoexistAudioChange = onCoexistAudioChange,
                isAutoEnterPip = isAutoEnterPip,
                onAutoEnterPipChange = onAutoEnterPipChange
            )

            // 3. 再生・操作オプション
            PlayerSettingsPlaybackOptionsSection(
                isRepeatEnabled = isRepeatEnabled,
                onRepeatToggle = onRepeatToggle,
                isAutoplayEnabled = isAutoplayEnabled,
                onAutoplayToggle = onAutoplayToggle,
                isResumePlaybackEnabled = isResumePlaybackEnabled,
                onResumePlaybackToggle = onResumePlaybackToggle,
                gestureMode = gestureMode,
                onGestureModeSelected = onGestureModeSelected,
                doubleTapSeekSeconds = doubleTapSeekSeconds,
                onDoubleTapSeekSecondsChange = onDoubleTapSeekSecondsChange,
                useNicovideoGay = useNicovideoGay,
                onUseNicovideoGayChange = onUseNicovideoGayChange
            )

            // 4. オフライン保存（動画・音声・120fps弾幕）
            if (canDownload) PlayerSettingsDownloadSection(
                onDownloadSelected = onDownloadSelected,
                onDismissRequest = onDismissRequest
            )
        }
    }
}
