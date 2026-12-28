package com.github.stm7128.hycohyco.ui.settings

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.data.backup.BackupImportPreview
import com.github.stm7128.hycohyco.data.backup.BackupManager
import com.github.stm7128.hycohyco.data.backup.BackupRestoreSummary
import com.github.stm7128.hycohyco.domain.util.DateTimeFormatters
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoArrowPreference
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoPreferenceSection
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoProgressIndicator
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons
import com.github.stm7128.hycohyco.ui.settings.search.SettingId
import com.github.stm7128.hycohyco.ui.settings.search.SettingsCatalog
import com.github.stm7128.hycohyco.ui.settings.search.SettingsCategoryId
import com.github.stm7128.hycohyco.ui.settings.search.SettingsSearchTarget
import com.github.stm7128.hycohyco.ui.settings.search.settingsSearchAnchor

/**
 * 設定画面のデータ管理・バックアップセクション
 */
@Composable
fun SettingsBackupSection(
    modifier: Modifier = Modifier,
    backupManager: BackupManager = koinInject(),
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isProcessing by remember { mutableStateOf(false) }
    var isAutoBackupRunning by remember { mutableStateOf(false) }
    var pendingPreview by remember { mutableStateOf<BackupImportPreview?>(null) }

    // エクスポート用 SAF ランチャー
    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            isProcessing = true
            scope.launch {
                val result = backupManager.exportBackupWithReport(context, uri)
                isProcessing = false
                result.fold(
                    onSuccess = { summary ->
                        val notes = buildList {
                            if (summary.excludedItemCount > 0 || summary.adjustedFieldCount > 0) {
                                add("除外:${summary.excludedItemCount}件・補正:${summary.adjustedFieldCount}件")
                            }
                            if (summary.exclusionReasons.isNotEmpty()) {
                                add(summary.exclusionReasons.joinToString("/"))
                            }
                        }
                        val suffix = if (notes.isNotEmpty()) " [${notes.joinToString(" ")}]" else ""
                        Toast.makeText(context, "バックアップを保存しました (${summary.exportedCount} 件)$suffix", Toast.LENGTH_LONG).show()
                    },
                    onFailure = { error ->
                        Toast.makeText(context, "エクスポート失敗: ${error.localizedMessage}", Toast.LENGTH_LONG).show()
                    }
                )
            }
        }
    }

    // インポート用 SAF ランチャー（先に事前検証とプレビュー生成のみを行い確認ダイアログを出す）
    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            isProcessing = true
            scope.launch {
                val previewResult = backupManager.previewImportBackup(context, uri)
                isProcessing = false
                previewResult.fold(
                    onSuccess = { preview -> pendingPreview = preview },
                    onFailure = { error ->
                        Toast.makeText(context, "ファイル検証失敗: ${error.localizedMessage}", Toast.LENGTH_LONG).show()
                    },
                )
            }
        }
    }

    SettingsBackupSectionContent(
        isProcessing = isProcessing || isAutoBackupRunning,
        onExportClick = {
            val dateStr = DateTimeFormatters.formatCurrentForBackup()
            exportLauncher.launch("hycohyco_backup_$dateStr.json")
        },
        onImportClick = {
            importLauncher.launch(arrayOf("application/json", "*/*"))
        },
        autoBackupSlot = {
            SettingsAutoBackupBlock(
                isExternalProcessing = isProcessing,
                onProcessingChanged = { isAutoBackupRunning = it },
            )
        },
        modifier = modifier,
    )

    SettingsBackupConfirmDialog(
        preview = pendingPreview,
        onDismissRequest = { pendingPreview = null },
        onConfirm = { preview, selectedSections ->
            pendingPreview = null
            isProcessing = true
            scope.launch {
                val result = backupManager.applyPreparedImport(preview, selectedSections)
                isProcessing = false
                result.fold(
                    onSuccess = { summary ->
                        Toast.makeText(context, formatRestoreSuccessToast(summary), Toast.LENGTH_LONG).show()
                    },
                    onFailure = { error ->
                        Toast.makeText(context, "復元失敗: ${error.localizedMessage}", Toast.LENGTH_LONG).show()
                    },
                )
            }
        },
    )
}

@Composable
internal fun SettingsBackupSectionContent(
    isProcessing: Boolean,
    onExportClick: () -> Unit,
    onImportClick: () -> Unit,
    modifier: Modifier = Modifier,
    autoBackupSlot: (@Composable () -> Unit)? = null,
) {
    HycoPreferenceSection(
        title = SettingsCatalog.titleOf(SettingsCategoryId.BACKUP),
        modifier = modifier.settingsSearchAnchor(SettingsSearchTarget.Category(SettingsCategoryId.BACKUP)),
        trailingAction = if (isProcessing) {
            {
                HycoProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = HycoTheme.colors.primary,
                )
            }
        } else {
            null
        },
    ) {
        HycoArrowPreference(
            title = SettingsCatalog.titleOf(SettingId.BACKUP_EXPORT),
            summary = "設定、NG、プレイリスト、端末共通の視聴履歴、再生統計を保存します（クラウド取り込み履歴・同期設定は含まれず、クラウドから消えた項目は別端末で再取得できません）",
            enabled = !isProcessing,
            onClick = onExportClick,
            modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.BACKUP_EXPORT)),
            trailing = {
                HycoIcon(
                    imageVector = HycoIcons.FileUpload,
                    contentDescription = "エクスポート",
                    tint = HycoTheme.colors.primary,
                )
            },
        )

        HycoArrowPreference(
            title = SettingsCatalog.titleOf(SettingId.BACKUP_IMPORT),
            summary = "以前書き出した JSON ファイルから復元します（旧形式の視聴履歴の動画種別は不明として復元され、自動同期は有効になりません）",
            enabled = !isProcessing,
            onClick = onImportClick,
            modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.BACKUP_IMPORT)),
            trailing = {
                HycoIcon(
                    imageVector = HycoIcons.FileDownload,
                    contentDescription = "インポート",
                    tint = HycoTheme.colors.primary,
                )
            },
        )

        autoBackupSlot?.invoke()
    }
}

private fun formatRestoreSuccessToast(summary: BackupRestoreSummary): String {
    val extras = buildList {
        if (summary.excludedItemCount > 0 || summary.adjustedFieldCount > 0) {
            val detail = if (summary.exclusionReasons.isNotEmpty()) {
                "(${summary.exclusionReasons.joinToString("/")})"
            } else {
                ""
            }
            add("除外:${summary.excludedItemCount}/補正:${summary.adjustedFieldCount}$detail")
        }
        if (summary.notifyFailed) {
            add("画面の最新化は再表示または再起動で反映されます")
        }
    }
    val extraText = if (extras.isNotEmpty()) " [${extras.joinToString("・")}]" else ""
    return "データを復元しました (プレイリスト:${summary.playlistCount}, 履歴:${summary.watchHistoryCount}, 統計:${summary.playbackStatsCount}, NG:${summary.ngWordCount})$extraText"
}
