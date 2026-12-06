package com.github.stm7128.hycohyco.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.github.stm7128.hycohyco.domain.model.DownloadType
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoArrowPreference
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoPreferenceSection

/**
 * プレイヤー設定シート内のオフライン保存セクション
 */
@Composable
fun PlayerSettingsDownloadSection(
    onDownloadSelected: (DownloadType) -> Unit,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier
) {
    HycoPreferenceSection(
        title = "オフライン保存",
        modifier = modifier
    ) {
        HycoArrowPreference(
            title = "動画 + 弾幕",
            summary = "圏外でも120fps弾幕付きで完全オフライン再生できます",
            onClick = {
                onDownloadSelected(DownloadType.VIDEO_AND_DANMAKU)
                onDismissRequest()
            }
        )

        HycoArrowPreference(
            title = "音声のみ + 弾幕",
            summary = "音声トラックと120fps弾幕を省容量で保存します",
            onClick = {
                onDownloadSelected(DownloadType.AUDIO_ONLY_AND_DANMAKU)
                onDismissRequest()
            }
        )
    }
}
