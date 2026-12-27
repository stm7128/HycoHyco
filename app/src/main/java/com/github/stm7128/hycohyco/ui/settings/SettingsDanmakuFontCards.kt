package com.github.stm7128.hycohyco.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.DanmakuFontSlot
import com.github.stm7128.hycohyco.domain.model.DanmakuFontSpecs
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoCard
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoLinearProgressIndicator
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextButton
import kotlin.math.roundToInt

/**
 * Noto 互換フォントパックの状態・進捗・取得/再取得/削除ボタンカード。
 */
@Composable
internal fun NotoFontPackCard(
    uiState: DanmakuFontUiState,
    onStartDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onRequestDelete: () -> Unit,
) {
    val pack = uiState.packStatus
    val statusSummary = when {
        uiState.isDownloading -> "ダウンロード中…"
        pack.isComplete -> "導入済み（${DanmakuFontSpecs.formatFontSizeBytes(pack.notoTotalBytes)}）"
        pack.hasPartialNotoFiles -> "一部のみ保存（${pack.installedFileCount}/${pack.totalExpectedCount} ファイル）"
        else -> "未ダウンロード（約 14.7 MB）"
    }

    HycoCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HycoText(
                    text = "Noto 互換フォントパック",
                    style = HycoTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = HycoTheme.colors.onSurface,
                )
                HycoText(
                    text = if (pack.totalUsedBytes > 0L) {
                        "合計 ${DanmakuFontSpecs.formatFontSizeBytes(pack.totalUsedBytes)}"
                    } else {
                        "0 B"
                    },
                    style = HycoTheme.typography.labelSmall,
                    color = HycoTheme.colors.onSurfaceVariant,
                )
            }

            HycoText(
                text = statusSummary,
                style = HycoTheme.typography.bodySmall,
                color = HycoTheme.colors.onSurfaceVariant,
            )

            HycoText(
                text = "内容: NotoSansJP-Bold（defont）/ NotoSansJP-Regular（gothic）/ NotoSerifJP-Regular（mincho）",
                style = HycoTheme.typography.bodySmall,
                color = HycoTheme.colors.onSurfaceVariant,
            )

            if (uiState.isDownloading) {
                val progress = uiState.downloadProgress
                val fraction = progress?.overallFraction ?: 0f
                val percent = (fraction * 100f).roundToInt().coerceIn(0, 100)
                HycoLinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    HycoText(
                        text = progress?.let { "${it.fileIndex + 1}/${it.totalFiles}: ${it.currentFileName} ($percent%)" }
                            ?: "接続中…",
                        style = HycoTheme.typography.bodySmall,
                        color = HycoTheme.colors.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    HycoTextButton(
                        text = "キャンセル",
                        onClick = onCancelDownload,
                    )
                }
            } else {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    HycoButton(
                        text = if (pack.isComplete || pack.hasPartialNotoFiles) "再取得" else "ダウンロード",
                        enabled = !uiState.isBusy,
                        isOutlined = pack.isComplete,
                        onClick = onStartDownload,
                    )
                    if (pack.installedFileCount > 0) {
                        HycoButton(
                            text = "削除",
                            enabled = !uiState.isBusy,
                            isOutlined = true,
                            isDestructive = true,
                            onClick = onRequestDelete,
                        )
                    }
                }
            }
        }
    }
}

/**
 * カスタムフォント 3 スロット（defont / gothic / mincho）の選択・表示・クリアカード群。
 */
@Composable
internal fun CustomFontSlotsCard(
    uiState: DanmakuFontUiState,
    onPickSlotFile: (DanmakuFontSlot) -> Unit,
    onClearSlotFile: (DanmakuFontSlot) -> Unit,
) {
    HycoCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            HycoText(
                text = "カスタムフォント（ローカルファイル）",
                style = HycoTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = HycoTheme.colors.onSurface,
            )
            HycoText(
                text = DanmakuFontSpecs.COMMERCIAL_FONT_NOTICE,
                style = HycoTheme.typography.bodySmall,
                color = HycoTheme.colors.onSurfaceVariant,
            )
            HycoText(
                text = "未設定スロットは Noto 互換パック導入済みなら Noto、未導入なら端末標準で表示されます。",
                style = HycoTheme.typography.bodySmall,
                color = HycoTheme.colors.onSurfaceVariant,
            )

            DanmakuFontSlot.entries.forEach { slot ->
                val storedBytes = uiState.packStatus.customSlotBytes[slot]
                val fileName = uiState.config.customFileNameOf(slot)
                val isConfigured = storedBytes != null
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        HycoText(
                            text = slot.label,
                            style = HycoTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = HycoTheme.colors.onSurface,
                        )
                        HycoText(
                            text = if (isConfigured) {
                                val label = fileName ?: slot.storageFileName
                                "$label (${DanmakuFontSpecs.formatFontSizeBytes(storedBytes)})"
                            } else {
                                "未設定（${slot.roleSummary}）"
                            },
                            style = HycoTheme.typography.bodySmall,
                            color = HycoTheme.colors.onSurfaceVariant,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (isConfigured) {
                            HycoTextButton(
                                text = "クリア",
                                enabled = !uiState.isBusy && !uiState.isDownloading,
                                contentColor = HycoTheme.colors.error,
                                onClick = { onClearSlotFile(slot) },
                            )
                        }
                        HycoTextButton(
                            text = "選択",
                            enabled = !uiState.isBusy && !uiState.isDownloading,
                            onClick = { onPickSlotFile(slot) },
                        )
                    }
                }
            }
        }
    }
}
