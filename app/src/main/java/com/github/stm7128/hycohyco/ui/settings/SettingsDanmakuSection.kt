package com.github.stm7128.hycohyco.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.stm7128.hycohyco.player.danmaku.DanmakuAreaMode
import com.github.stm7128.hycohyco.player.danmaku.DanmakuDisplaySettings
import com.github.stm7128.hycohyco.ui.common.DanmakuSettingsOptions
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoArrowPreference
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoDropdownPreference
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoPreferenceSection
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoSliderPreference
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoSwitchPreference
import com.github.stm7128.hycohyco.ui.designsystem.components.resolveFloatOptionIndex
import com.github.stm7128.hycohyco.ui.settings.search.SettingId
import com.github.stm7128.hycohyco.ui.settings.search.SettingsCatalog
import com.github.stm7128.hycohyco.ui.settings.search.SettingsCategoryId
import com.github.stm7128.hycohyco.ui.settings.search.SettingsSearchTarget
import com.github.stm7128.hycohyco.ui.settings.search.settingsSearchAnchor
import org.koin.compose.viewmodel.koinViewModel

/**
 * メイン設定画面用の弾幕表示カスタマイズセクション
 */
@Composable
fun SettingsDanmakuSection(
    danmakuSettings: DanmakuDisplaySettings,
    onUpdateDanmakuSettings: (DanmakuDisplaySettings) -> Unit,
    modifier: Modifier = Modifier,
    danmakuFontViewModel: SettingsDanmakuFontViewModel = koinViewModel(),
) {
    val context = LocalContext.current
    val fontUiState by danmakuFontViewModel.uiState.collectAsStateWithLifecycle()
    var alphaDraft by remember(danmakuSettings.alpha) { mutableFloatStateOf(danmakuSettings.alpha) }
    var isPreviewSheetVisible by remember { mutableStateOf(false) }
    val previewOverlayTag = remember { Any() }
    val fontOverlayTag = remember { Any() }
    val fontScaleIndex = resolveFloatOptionIndex(
        currentValue = danmakuSettings.scale,
        options = DanmakuSettingsOptions.FONT_SCALE_VALUES
    )
    val speedScaleIndex = resolveFloatOptionIndex(
        currentValue = danmakuSettings.speedScale,
        options = DanmakuSettingsOptions.SPEED_SCALE_VALUES
    )
    val areaModeIndex = DanmakuAreaMode.entries.indexOf(danmakuSettings.areaMode).coerceAtLeast(0)
    val maxVisibleIndex = DanmakuSettingsOptions.MAX_VISIBLE_OPTIONS.indexOfFirst {
        it.first == danmakuSettings.maxVisibleComments
    }.coerceAtLeast(0)

    HycoPreferenceSection(
        title = SettingsCatalog.titleOf(SettingsCategoryId.DANMAKU),
        modifier = modifier.settingsSearchAnchor(SettingsSearchTarget.Category(SettingsCategoryId.DANMAKU))
    ) {
        HycoSwitchPreference(
            title = SettingsCatalog.titleOf(SettingId.DANMAKU_ENABLED),
            summary = "コメントを動画映像の上にオーバーレイ描画します",
            checked = danmakuSettings.isEnabled,
            onCheckedChange = { enabled ->
                onUpdateDanmakuSettings(danmakuSettings.copy(isEnabled = enabled))
            },
            modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.DANMAKU_ENABLED)),
        )

        HycoSliderPreference(
            title = SettingsCatalog.titleOf(SettingId.DANMAKU_ALPHA),
            value = alphaDraft,
            valueText = "${(alphaDraft * 100).toInt()}%",
            valueRange = 0.1f..1.0f,
            onValueChange = { alphaDraft = it },
            onValueChangeFinished = {
                onUpdateDanmakuSettings(danmakuSettings.copy(alpha = alphaDraft))
            },
            modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.DANMAKU_ALPHA)),
        )

        HycoDropdownPreference(
            title = SettingsCatalog.titleOf(SettingId.DANMAKU_FONT_SCALE),
            items = DanmakuSettingsOptions.FONT_SCALE_LABELS,
            selectedIndex = fontScaleIndex,
            onSelectedIndexChange = { index ->
                DanmakuSettingsOptions.FONT_SCALES.getOrNull(index)?.let { (scale, _) ->
                    onUpdateDanmakuSettings(danmakuSettings.copy(scale = scale))
                }
            },
            modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.DANMAKU_FONT_SCALE)),
        )

        HycoDropdownPreference(
            title = SettingsCatalog.titleOf(SettingId.DANMAKU_SPEED_SCALE),
            items = DanmakuSettingsOptions.SPEED_SCALE_LABELS,
            selectedIndex = speedScaleIndex,
            onSelectedIndexChange = { index ->
                DanmakuSettingsOptions.SPEED_SCALES.getOrNull(index)?.let { (speed, _) ->
                    onUpdateDanmakuSettings(danmakuSettings.copy(speedScale = speed))
                }
            },
            modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.DANMAKU_SPEED_SCALE)),
        )

        HycoDropdownPreference(
            title = SettingsCatalog.titleOf(SettingId.DANMAKU_AREA_MODE),
            summary = "字幕と重ならない表示範囲などを選べます",
            items = DanmakuAreaMode.entries.map { it.label },
            selectedIndex = areaModeIndex,
            onSelectedIndexChange = { index ->
                DanmakuAreaMode.entries.getOrNull(index)?.let { mode ->
                    onUpdateDanmakuSettings(danmakuSettings.copy(areaMode = mode))
                }
            },
            modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.DANMAKU_AREA_MODE)),
        )

        HycoDropdownPreference(
            title = SettingsCatalog.titleOf(SettingId.DANMAKU_MAX_VISIBLE_COMMENTS),
            summary = "通常コメントの最大同時表示数を制限します（投稿者・自コメは優先）",
            items = DanmakuSettingsOptions.MAX_VISIBLE_LABELS,
            selectedIndex = maxVisibleIndex,
            onSelectedIndexChange = { index ->
                DanmakuSettingsOptions.MAX_VISIBLE_OPTIONS.getOrNull(index)?.let { (limit, _) ->
                    onUpdateDanmakuSettings(danmakuSettings.copy(maxVisibleComments = limit))
                }
            },
            modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.DANMAKU_MAX_VISIBLE_COMMENTS)),
        )

        HycoSwitchPreference(
            title = SettingsCatalog.titleOf(SettingId.DANMAKU_SHOW_FIXED_COMMENTS),
            summary = "ue / shita コマンドの固定コメントを表示します",
            checked = danmakuSettings.showFixedComments,
            onCheckedChange = { show ->
                onUpdateDanmakuSettings(danmakuSettings.copy(showFixedComments = show))
            },
            modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.DANMAKU_SHOW_FIXED_COMMENTS)),
        )

        HycoArrowPreference(
            title = SettingsCatalog.titleOf(SettingId.DANMAKU_FONT),
            summary = fontUiState.preferenceSummary,
            onClick = danmakuFontViewModel::openSheet,
            modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.DANMAKU_FONT)),
        )

        HycoArrowPreference(
            title = SettingsCatalog.titleOf(SettingId.DANMAKU_PREVIEW),
            summary = "現在の設定や標準設定でコメントアート・コマンドの表示を確認します",
            onClick = { isPreviewSheetVisible = true },
            modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.DANMAKU_PREVIEW)),
        )
    }

    SettingsDanmakuFontSheet(
        uiState = fontUiState,
        overlayTag = fontOverlayTag,
        onDismissRequest = danmakuFontViewModel::dismissSheet,
        onSelectMode = danmakuFontViewModel::selectMode,
        onStartDownload = danmakuFontViewModel::startNotoDownload,
        onCancelDownload = danmakuFontViewModel::cancelNotoDownload,
        onRequestDeletePack = danmakuFontViewModel::requestDeleteNotoPack,
        onConfirmDeletePack = danmakuFontViewModel::confirmDeleteNotoPack,
        onDismissDeletePack = danmakuFontViewModel::dismissDeleteNotoPack,
        onImportCustomFont = { uri, slot -> danmakuFontViewModel.importCustomFont(context, uri, slot) },
        onClearCustomFont = danmakuFontViewModel::clearCustomFont,
    )

    SettingsDanmakuPreviewSheet(
        visible = isPreviewSheetVisible,
        danmakuSettings = danmakuSettings,
        overlayTag = previewOverlayTag,
        onDismissRequest = { isPreviewSheetVisible = false },
    )
}
