package com.github.stm7128.hycohyco.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.stm7128.hycohyco.player.danmaku.DanmakuCanvas
import com.github.stm7128.hycohyco.player.danmaku.DanmakuDisplaySettings
import com.github.stm7128.hycohyco.player.danmaku.DanmakuFontRegistry
import com.github.stm7128.hycohyco.player.danmaku.DanmakuRenderPipeline
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoFilterChip
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoHorizontalDivider
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIconButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoModalBottomSheet
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoSlider
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons
import com.github.stm7128.hycohyco.ui.settings.search.SettingId
import com.github.stm7128.hycohyco.ui.settings.search.SettingsCatalog
import java.util.Locale
import kotlin.math.roundToLong

private const val LANDSCAPE_ASPECT_RATIO = 16f / 9f
private const val PORTRAIT_ASPECT_RATIO = 9f / 16f
private const val PORTRAIT_PREVIEW_MAX_HEIGHT_DP = 320
private const val NANOS_PER_MS = 1_000_000L
private const val MAX_FRAME_DELTA_MS = 100L
private const val MS_PER_SECOND_FLOAT = 1_000f
private const val INITIAL_CUSTOM_ENTRY_ID = 1_000L
private const val PREVIEW_BG_BLACK = 0xFF000000L
private const val PREVIEW_BG_DARK_GRAY = 0xFF262626L
private const val PREVIEW_BG_LIGHT_GRAY = 0xFFD8D8D8L

private enum class PreviewBackground(val label: String, val color: Color) {
    BLACK("黒", Color(PREVIEW_BG_BLACK)),
    DARK_GRAY("暗灰", Color(PREVIEW_BG_DARK_GRAY)),
    LIGHT_GRAY("明灰", Color(PREVIEW_BG_LIGHT_GRAY)),
}

/** コメントアート・弾幕プレビュー用ボトムシート（通常再生と同一描画経路を使用）。 */
@Composable
internal fun SettingsDanmakuPreviewSheet(
    visible: Boolean,
    danmakuSettings: DanmakuDisplaySettings,
    overlayTag: Any,
    onDismissRequest: () -> Unit,
) {
    val initialPreset = remember { DanmakuPreviewPresets.all.first() }
    var isPortraitMode by remember { mutableStateOf(false) }
    var selectedBackground by remember { mutableStateOf(PreviewBackground.BLACK) }
    var useCurrentSettings by remember { mutableStateOf(true) }
    var selectedPresetId by remember { mutableStateOf<String?>(initialPreset.id) }
    var entries by remember { mutableStateOf(initialPreset.entries) }
    var nextEntryId by remember { mutableLongStateOf(INITIAL_CUSTOM_ENTRY_ID) }
    var isPlaying by remember { mutableStateOf(false) }
    var positionMs by remember { mutableLongStateOf(0L) }

    val fontRevision by DanmakuFontRegistry.revision.collectAsStateWithLifecycle()
    val effectiveSettings = remember(danmakuSettings, useCurrentSettings) {
        if (useCurrentSettings) danmakuSettings.copy(isEnabled = true) else DanmakuDisplaySettings()
    }
    val renderItems = remember(entries, effectiveSettings, isPortraitMode, fontRevision) {
        DanmakuRenderPipeline.buildFromFiltered(
            filteredComments = DanmakuPreviewBuilder.toCommentItems(entries),
            settings = effectiveSettings,
            isPortraitMode = isPortraitMode,
        )
    }
    val totalDurationMs = remember(renderItems) { DanmakuPreviewBuilder.calculateTimelineDurationMs(renderItems) }

    LaunchedEffect(visible) { isPlaying = visible }
    LaunchedEffect(totalDurationMs) { if (positionMs > totalDurationMs) positionMs = 0L }
    LaunchedEffect(visible, isPlaying, totalDurationMs) {
        if (!visible || !isPlaying) return@LaunchedEffect
        val safeDuration = totalDurationMs.coerceAtLeast(1L)
        var lastFrameNanos = withFrameNanos { it }
        while (true) {
            withFrameNanos { nowNanos ->
                val deltaMs = ((nowNanos - lastFrameNanos) / NANOS_PER_MS).coerceIn(0L, MAX_FRAME_DELTA_MS)
                lastFrameNanos = nowNanos
                val next = positionMs + deltaMs
                positionMs = if (next >= safeDuration) next % safeDuration else next
            }
        }
    }

    val activePreset = remember(selectedPresetId) {
        DanmakuPreviewPresets.all.firstOrNull { it.id == selectedPresetId }
    }

    HycoModalBottomSheet(
        visible = visible,
        onDismissRequest = onDismissRequest,
        title = SettingsCatalog.titleOf(SettingId.DANMAKU_PREVIEW),
        overlayTag = overlayTag,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                val frameModifier = if (isPortraitMode) {
                    Modifier.heightIn(max = PORTRAIT_PREVIEW_MAX_HEIGHT_DP.dp).aspectRatio(PORTRAIT_ASPECT_RATIO)
                } else {
                    Modifier.fillMaxWidth().aspectRatio(LANDSCAPE_ASPECT_RATIO)
                }
                Box(
                    modifier = frameModifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(selectedBackground.color)
                        .border(1.dp, HycoTheme.colors.outline.copy(alpha = 0.25f), RoundedCornerShape(12.dp)),
                ) {
                    DanmakuCanvas(
                        renderItems = renderItems,
                        positionProvider = { positionMs },
                        settings = effectiveSettings,
                        isPortraitMode = isPortraitMode,
                        isAnimating = isPlaying,
                    )
                }
            }

            PreviewPlaybackControls(
                isPlaying = isPlaying,
                positionMs = positionMs,
                totalDurationMs = totalDurationMs,
                onTogglePlay = { isPlaying = !isPlaying },
                onResetPosition = { positionMs = 0L },
                onSeekTo = { positionMs = it },
            )

            PreviewDisplayOptions(
                isPortraitMode = isPortraitMode,
                selectedBackground = selectedBackground,
                useCurrentSettings = useCurrentSettings,
                onPortraitModeChange = { isPortraitMode = it },
                onBackgroundChange = { selectedBackground = it },
                onUseCurrentSettingsChange = { useCurrentSettings = it },
            )

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                HycoText(
                    text = "プリセット",
                    style = HycoTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = HycoTheme.colors.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    DanmakuPreviewPresets.all.forEach { preset ->
                        HycoFilterChip(
                            selected = selectedPresetId == preset.id,
                            onClick = {
                                selectedPresetId = preset.id
                                entries = preset.entries
                                positionMs = 0L
                                isPlaying = true
                            },
                            label = preset.label,
                        )
                    }
                }
                HycoText(
                    text = activePreset?.description ?: "カスタム編集（${entries.size}件）",
                    style = HycoTheme.typography.bodySmall,
                    color = HycoTheme.colors.onSurfaceVariant,
                )
            }

            HycoHorizontalDivider()

            SettingsDanmakuPreviewEditor(
                entries = entries,
                onAddEntry = { body, commandsText, vposMs ->
                    val newEntry = DanmakuPreviewEntry(nextEntryId++, body, commandsText, vposMs)
                    selectedPresetId = null
                    entries = entries + newEntry
                    positionMs = newEntry.vposMs.coerceIn(0L, DanmakuPreviewBuilder.MAX_PREVIEW_VPOS_MS)
                },
                onRemoveEntry = { targetId ->
                    selectedPresetId = null
                    entries = entries.filterNot { it.id == targetId }
                },
                onClearEntries = {
                    selectedPresetId = null
                    entries = emptyList()
                    positionMs = 0L
                },
            )
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun PreviewPlaybackControls(
    isPlaying: Boolean,
    positionMs: Long,
    totalDurationMs: Long,
    onTogglePlay: () -> Unit,
    onResetPosition: () -> Unit,
    onSeekTo: (Long) -> Unit,
) {
    val maxDurationFloat = totalDurationMs.toFloat().coerceAtLeast(1f)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        HycoIconButton(onClick = onTogglePlay) {
            HycoIcon(
                imageVector = if (isPlaying) HycoIcons.Pause else HycoIcons.PlayArrow,
                contentDescription = if (isPlaying) "一時停止" else "再生",
            )
        }
        HycoIconButton(onClick = onResetPosition) {
            HycoIcon(imageVector = HycoIcons.SkipPrevious, contentDescription = "先頭へ戻す")
        }
        HycoSlider(
            value = positionMs.toFloat().coerceIn(0f, maxDurationFloat),
            onValueChange = { onSeekTo(it.roundToLong().coerceIn(0L, totalDurationMs)) },
            valueRange = 0f..maxDurationFloat,
            modifier = Modifier.weight(1f),
        )
        HycoText(
            text = String.format(Locale.US, "%.1f / %.1fs", positionMs / MS_PER_SECOND_FLOAT, totalDurationMs / MS_PER_SECOND_FLOAT),
            style = HycoTheme.typography.bodySmall,
            color = HycoTheme.colors.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp),
        )
    }
}

@Composable
private fun PreviewDisplayOptions(
    isPortraitMode: Boolean,
    selectedBackground: PreviewBackground,
    useCurrentSettings: Boolean,
    onPortraitModeChange: (Boolean) -> Unit,
    onBackgroundChange: (PreviewBackground) -> Unit,
    onUseCurrentSettingsChange: (Boolean) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HycoFilterChip(selected = !isPortraitMode, onClick = { onPortraitModeChange(false) }, label = "16:9 横型")
            HycoFilterChip(selected = isPortraitMode, onClick = { onPortraitModeChange(true) }, label = "9:16 縦型")
            PreviewBackground.entries.forEach { bg ->
                HycoFilterChip(selected = selectedBackground == bg, onClick = { onBackgroundChange(bg) }, label = bg.label)
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HycoFilterChip(selected = useCurrentSettings, onClick = { onUseCurrentSettingsChange(true) }, label = "現在の設定")
            HycoFilterChip(selected = !useCurrentSettings, onClick = { onUseCurrentSettingsChange(false) }, label = "標準設定")
        }
    }
}
