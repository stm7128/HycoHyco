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
import com.github.stm7128.hycohyco.data.backup.BackupImportConfirmRow
import com.github.stm7128.hycohyco.data.backup.BackupImportPreview
import com.github.stm7128.hycohyco.data.backup.BackupImportSections
import com.github.stm7128.hycohyco.data.backup.buildBackupImportConfirmRows
import com.github.stm7128.hycohyco.data.backup.buildBackupImportValidationNotice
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
            val rows = buildBackupImportConfirmRows(activePreview, selection)
            val validationNotice = buildBackupImportValidationNotice(activePreview, selection)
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
                rows.forEach { row ->
                    BackupSectionCheckboxRow(
                        row = row,
                        onCheckedChange = { checked ->
                            selection = row.kind.withSelectedIn(selection, checked)
                        },
                    )
                    if (row.kind.dividerAfter) {
                        HycoHorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    }
                }
                if (validationNotice != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    HycoText(
                        text = validationNotice,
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
    row: BackupImportConfirmRow,
    onCheckedChange: (Boolean) -> Unit,
) {
    val activeChecked = row.isActive
    val titleColor = if (row.present) {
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
                enabled = row.present,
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
            enabled = row.present,
        )
        Column(modifier = Modifier.weight(1f)) {
            HycoText(
                text = row.title,
                fontSize = 14.sp,
                fontWeight = if (activeChecked) FontWeight.Medium else FontWeight.Normal,
                color = titleColor,
            )
            HycoText(
                text = row.detail,
                fontSize = 11.sp,
                color = HycoTheme.colors.onSurfaceVariant.copy(alpha = if (row.present) 1f else 0.6f),
            )
        }
    }
}
