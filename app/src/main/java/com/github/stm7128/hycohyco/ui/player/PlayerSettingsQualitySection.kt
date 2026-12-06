package com.github.stm7128.hycohyco.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.github.stm7128.hycohyco.domain.model.VideoQualityOption
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoDropdownPreference
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoPreferenceSection
import com.github.stm7128.hycohyco.ui.designsystem.components.resolveFloatOptionIndex

private val PLAYBACK_SPEEDS = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)
private val PLAYBACK_SPEED_LABELS = PLAYBACK_SPEEDS.map { speed ->
    if (speed == 1.0f) "標準 (1.0x)" else "${speed}x"
}

/**
 * プレイヤー設定シート内の再生速度・画質選択セクション
 */
@Composable
fun PlayerSettingsQualitySection(
    currentSpeed: Float,
    onSpeedSelected: (Float) -> Unit,
    availableQualities: List<VideoQualityOption>,
    selectedQualityId: String?,
    onQualitySelected: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val speedIndex = resolveFloatOptionIndex(currentSpeed, PLAYBACK_SPEEDS)

    HycoPreferenceSection(
        title = "再生速度・画質",
        modifier = modifier
    ) {
        HycoDropdownPreference(
            title = "再生速度",
            items = PLAYBACK_SPEED_LABELS,
            selectedIndex = speedIndex,
            onSelectedIndexChange = { index ->
                PLAYBACK_SPEEDS.getOrNull(index)?.let(onSpeedSelected)
            }
        )

        if (availableQualities.isNotEmpty()) {
            val matchedIndex = availableQualities.indexOfFirst { it.id == selectedQualityId }
            val isAutoQuality = selectedQualityId == null || matchedIndex < 0
            val qualityIndex = matchedIndex.coerceAtLeast(0)
            HycoDropdownPreference(
                title = "画質",
                summary = if (isAutoQuality) "自動選択" else null,
                items = availableQualities.map { it.label },
                selectedIndex = qualityIndex,
                showValue = !isAutoQuality,
                onSelectedIndexChange = { index ->
                    availableQualities.getOrNull(index)?.let { onQualitySelected(it.id) }
                }
            )
        }
    }
}
