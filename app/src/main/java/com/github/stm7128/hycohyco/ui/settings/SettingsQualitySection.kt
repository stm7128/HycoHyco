package com.github.stm7128.hycohyco.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.github.stm7128.hycohyco.domain.model.QualityPreference
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoAnimatedOverlaySlot
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoArrowPreference
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoPreferenceSection

/**
 * 画質選択シートの対象回線。
 */
internal enum class QualitySheetTarget {
    WIFI,
    CELLULAR,
}

/**
 * 設定画面のデフォルト画質設定セクション。
 */
@Composable
internal fun SettingsQualitySection(
    defaultQualityWifi: QualityPreference,
    defaultQualityCellular: QualityPreference,
    onOpenQualitySheet: (QualitySheetTarget) -> Unit,
    modifier: Modifier = Modifier,
) {
    HycoPreferenceSection(
        title = "デフォルト画質設定",
        modifier = modifier,
    ) {
        HycoArrowPreference(
            title = "Wi-Fi 接続時の画質",
            summary = defaultQualityWifi.label,
            onClick = { onOpenQualitySheet(QualitySheetTarget.WIFI) },
        )
        HycoArrowPreference(
            title = "モバイルデータ通信時の画質",
            summary = defaultQualityCellular.label,
            onClick = { onOpenQualitySheet(QualitySheetTarget.CELLULAR) },
        )
    }
}

/**
 * 回線別デフォルト画質選択シートオーバーレイ。
 */
@Composable
internal fun SettingsQualitySheetOverlay(
    activeTarget: QualitySheetTarget?,
    defaultQualityWifi: QualityPreference,
    defaultQualityCellular: QualityPreference,
    onSelectQuality: (QualitySheetTarget, QualityPreference) -> Unit,
    onDismissRequest: () -> Unit,
) {
    HycoAnimatedOverlaySlot(targetState = activeTarget) { visible, target, onDismissFinished ->
        val isWifi = target == QualitySheetTarget.WIFI
        QualitySelectorSheet(
            visible = visible,
            title = if (isWifi) "Wi-Fi 接続時の画質" else "モバイルデータ通信時の画質",
            currentQuality = if (isWifi) defaultQualityWifi else defaultQualityCellular,
            onQualitySelected = { quality -> onSelectQuality(target, quality) },
            onDismissRequest = onDismissRequest,
            onDismissFinished = onDismissFinished,
        )
    }
}
