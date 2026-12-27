package com.github.stm7128.hycohyco.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.DanmakuFontMode
import com.github.stm7128.hycohyco.domain.model.DanmakuFontSlot
import com.github.stm7128.hycohyco.domain.model.DanmakuFontSpecs
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoAlertDialog
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoCard
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoFilterChip
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoModalBottomSheet
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.settings.search.SettingId
import com.github.stm7128.hycohyco.ui.settings.search.SettingsCatalog

/**
 * 「設定 → 弾幕・コメント表示設定 → コメントフォント（互換性）」のボトムシート。
 *
 * 両テーマ（HyperOS / Material You）対応のため、`ui/designsystem/` の共通部品のみを使用する。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SettingsDanmakuFontSheet(
    uiState: DanmakuFontUiState,
    overlayTag: Any,
    onDismissRequest: () -> Unit,
    onSelectMode: (DanmakuFontMode) -> Unit,
    onStartDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onRequestDeletePack: () -> Unit,
    onConfirmDeletePack: () -> Unit,
    onDismissDeletePack: () -> Unit,
    onImportCustomFont: (Uri, DanmakuFontSlot) -> Unit,
    onClearCustomFont: (DanmakuFontSlot) -> Unit,
) {
    var pendingSlot by remember { mutableStateOf<DanmakuFontSlot?>(null) }
    val documentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        val slot = pendingSlot
        pendingSlot = null
        if (uri != null && slot != null) {
            // ViewModel 側で applicationContext を使って安全にストリームコピーする
            onImportCustomFont(uri, slot)
        }
    }

    HycoModalBottomSheet(
        visible = uiState.isSheetVisible,
        onDismissRequest = onDismissRequest,
        title = SettingsCatalog.titleOf(SettingId.DANMAKU_FONT),
        overlayTag = overlayTag,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 冒頭の親切案内（AOSP 標準端末では変更不要であることを明記）
            HycoCard {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    HycoText(
                        text = "ご利用前の案内",
                        style = HycoTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = HycoTheme.colors.onSurface,
                    )
                    HycoText(
                        text = DanmakuFontSpecs.COMPAT_GUIDE_MESSAGE,
                        style = HycoTheme.typography.bodySmall,
                        color = HycoTheme.colors.onSurfaceVariant,
                    )
                }
            }

            // 適用モード選択
            HycoCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HycoText(
                        text = "適用フォント",
                        style = HycoTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = HycoTheme.colors.onSurface,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        DanmakuFontMode.entries.forEach { mode ->
                            HycoFilterChip(
                                selected = uiState.config.mode == mode,
                                onClick = { if (!uiState.isDownloading && !uiState.isBusy) onSelectMode(mode) },
                                label = mode.label,
                            )
                        }
                    }
                    HycoText(
                        text = uiState.config.mode.description,
                        style = HycoTheme.typography.bodySmall,
                        color = HycoTheme.colors.onSurfaceVariant,
                    )
                }
            }

            uiState.errorMessage?.let { message ->
                HycoCard {
                    HycoText(
                        text = message,
                        style = HycoTheme.typography.bodySmall,
                        color = HycoTheme.colors.error,
                    )
                }
            }

            uiState.statusMessage?.let { message ->
                HycoText(
                    text = message,
                    style = HycoTheme.typography.bodySmall,
                    color = HycoTheme.colors.primary,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }

            NotoFontPackCard(
                uiState = uiState,
                onStartDownload = onStartDownload,
                onCancelDownload = onCancelDownload,
                onRequestDelete = onRequestDeletePack,
            )

            CustomFontSlotsCard(
                uiState = uiState,
                onPickSlotFile = { slot ->
                    pendingSlot = slot
                    // MIME が環境によって不定な .ttc/.otf も選べるよう */* で開き、拡張子・形式検証はストレージ側で行う
                    documentLauncher.launch(arrayOf("*/*"))
                },
                onClearSlotFile = onClearCustomFont,
            )

            HycoText(
                text = DanmakuFontSpecs.NOTO_LICENSE_NOTICE,
                style = HycoTheme.typography.bodySmall,
                color = HycoTheme.colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )

            Spacer(modifier = Modifier.height(12.dp))
        }
    }

    HycoAlertDialog(
        visible = uiState.isDeleteConfirmVisible,
        onDismissRequest = onDismissDeletePack,
        title = "Noto 互換パックを削除しますか？",
        message = "端末内に保存されている Noto フォント 3 ファイルを削除します。" +
            "選択中のモードが「Noto 互換パック」の場合は自動で「端末標準」に戻ります。",
        confirmText = "削除する",
        dismissText = "キャンセル",
        isDestructive = true,
        onConfirm = onConfirmDeletePack,
    )
}
