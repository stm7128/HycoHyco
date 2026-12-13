package com.github.stm7128.hycohyco.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.data.backup.BackupImportPreview
import com.github.stm7128.hycohyco.data.backup.BackupImportSections
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoAlertDialog
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoCheckbox
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoHorizontalDivider
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText

/**
 * バックアップ復元前に取り込み項目をチェックボックスで選択・確認するダイアログ
 */
@Composable
internal fun SettingsBackupConfirmDialog(
    preview: BackupImportPreview?,
    onDismissRequest: () -> Unit,
    onConfirm: (BackupImportPreview, BackupImportSections) -> Unit,
) {
    var selection by remember(preview) {
        mutableStateOf(preview?.presentSections ?: BackupImportSections.NONE)
    }

    HycoAlertDialog(
        visible = preview != null,
        onDismissRequest = onDismissRequest,
        title = "復元する項目を選択",
        confirmText = "復元を実行",
        dismissText = "キャンセル",
        confirmEnabled = preview != null && selection.hasAnySelected,
        onConfirm = {
            val activePreview = preview ?: return@HycoAlertDialog
            onConfirm(activePreview, selection)
        },
        bodyContent = {
            val activePreview = preview ?: return@HycoAlertDialog
            val present = activePreview.presentSections
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                HycoText(
                    text = "チェックを外した項目や未含有項目は現在のデータを維持します。",
                    fontSize = 12.sp,
                    color = HycoTheme.colors.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(6.dp))
                BackupSectionCheckboxRow(
                    label = "テーマ設定（上書き）",
                    detail = if (present.themeSettings) "ファイルに含有" else "未含有（維持）",
                    present = present.themeSettings,
                    checked = selection.themeSettings,
                    onCheckedChange = { selection = selection.copy(themeSettings = it) },
                )
                BackupSectionCheckboxRow(
                    label = "プレイヤー設定（上書き）",
                    detail = if (present.playerSettings) "ファイルに含有" else "未含有（維持）",
                    present = present.playerSettings,
                    checked = selection.playerSettings,
                    onCheckedChange = { selection = selection.copy(playerSettings = it) },
                )
                BackupSectionCheckboxRow(
                    label = "弾幕設定（上書き）",
                    detail = if (present.danmakuSettings) "ファイルに含有" else "未含有（維持）",
                    present = present.danmakuSettings,
                    checked = selection.danmakuSettings,
                    onCheckedChange = { selection = selection.copy(danmakuSettings = it) },
                )
                BackupSectionCheckboxRow(
                    label = "NG 設定（上書き）",
                    detail = if (present.ngConfig) "NG項目 ${activePreview.ngWordCount} 件" else "未含有（維持）",
                    present = present.ngConfig,
                    checked = selection.ngConfig,
                    onCheckedChange = { selection = selection.copy(ngConfig = it) },
                )
                HycoHorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                BackupSectionCheckboxRow(
                    label = "プレイリスト（統合・同ID上書き）",
                    detail = if (present.playlists) "${activePreview.playlistCount} 件" else "未含有（維持）",
                    present = present.playlists,
                    checked = selection.playlists,
                    onCheckedChange = { selection = selection.copy(playlists = it) },
                )
                BackupSectionCheckboxRow(
                    label = "視聴履歴（統合・同ID上書き）",
                    detail = if (present.watchHistory) "${activePreview.watchHistoryCount} 件" else "未含有（維持）",
                    present = present.watchHistory,
                    checked = selection.watchHistory,
                    onCheckedChange = { selection = selection.copy(watchHistory = it) },
                )
                BackupSectionCheckboxRow(
                    label = "検索履歴（統合）",
                    detail = if (present.searchHistory) "${activePreview.searchHistoryCount} 件" else "未含有（維持）",
                    present = present.searchHistory,
                    checked = selection.searchHistory,
                    onCheckedChange = { selection = selection.copy(searchHistory = it) },
                )
                if (activePreview.excludedItemCount > 0 || activePreview.adjustedFieldCount > 0) {
                    Spacer(modifier = Modifier.height(6.dp))
                    val reasonText = if (activePreview.exclusionReasons.isNotEmpty()) {
                        " (${activePreview.exclusionReasons.joinToString("/")})"
                    } else {
                        ""
                    }
                    HycoText(
                        text = "事前の除外・補正: 除外 ${activePreview.excludedItemCount} 件 / 補正 ${activePreview.adjustedFieldCount} 件$reasonText",
                        fontSize = 11.sp,
                        color = HycoTheme.colors.onSurfaceVariant,
                    )
                }
            }
        },
    )
}

@Composable
private fun BackupSectionCheckboxRow(
    label: String,
    detail: String,
    present: Boolean,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val activeChecked = present && checked
    val titleColor = if (present) {
        HycoTheme.colors.onSurface
    } else {
        HycoTheme.colors.onSurfaceVariant.copy(alpha = 0.55f)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(
                value = activeChecked,
                enabled = present,
                role = Role.Checkbox,
                onValueChange = onCheckedChange,
            )
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        HycoCheckbox(
            checked = activeChecked,
            onCheckedChange = null,
            enabled = present,
        )
        Column(modifier = Modifier.weight(1f)) {
            HycoText(
                text = label,
                fontSize = 14.sp,
                fontWeight = if (activeChecked) FontWeight.Medium else FontWeight.Normal,
                color = titleColor,
            )
            HycoText(
                text = detail,
                fontSize = 11.sp,
                color = HycoTheme.colors.onSurfaceVariant.copy(alpha = if (present) 1f else 0.6f),
            )
        }
    }
}
