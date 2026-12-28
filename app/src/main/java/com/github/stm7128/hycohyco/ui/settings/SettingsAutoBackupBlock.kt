package com.github.stm7128.hycohyco.ui.settings

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.stm7128.hycohyco.data.backup.AutoBackupExecutor
import com.github.stm7128.hycohyco.data.backup.WorkManagerAutoBackupScheduler
import com.github.stm7128.hycohyco.data.local.AutoBackupPreferencesDataSource
import com.github.stm7128.hycohyco.domain.model.AutoBackupInterval
import com.github.stm7128.hycohyco.domain.model.AutoBackupSettings
import com.github.stm7128.hycohyco.domain.model.AutoBackupStatus
import com.github.stm7128.hycohyco.domain.util.DateTimeFormatters
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoArrowPreference
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoDropdownPreference
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoPreferenceDivider
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons
import com.github.stm7128.hycohyco.ui.settings.search.SettingId
import com.github.stm7128.hycohyco.ui.settings.search.SettingsCatalog
import com.github.stm7128.hycohyco.ui.settings.search.SettingsSearchTarget
import com.github.stm7128.hycohyco.ui.settings.search.settingsSearchAnchor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject

/**
 * 設定画面のバックアップセクション内に配置する自動バックアップ設定ブロック。
 */
@Composable
internal fun SettingsAutoBackupBlock(
    isExternalProcessing: Boolean,
    onProcessingChanged: (Boolean) -> Unit,
    preferences: AutoBackupPreferencesDataSource = koinInject(),
    executor: AutoBackupExecutor = koinInject(),
    scheduler: WorkManagerAutoBackupScheduler = koinInject(),
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by preferences.settings.collectAsStateWithLifecycle(initialValue = AutoBackupSettings())
    var isRunningNow by remember { mutableStateOf(false) }

    val folderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { treeUri ->
        if (treeUri != null) {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            val granted = try {
                context.contentResolver.takePersistableUriPermission(treeUri, flags)
                true
            } catch (_: SecurityException) {
                false
            }
            if (!granted) {
                Toast.makeText(context, "フォルダへの永続アクセス権限を取得できませんでした", Toast.LENGTH_LONG).show()
                return@rememberLauncherForActivityResult
            }
            val newTreeUri = treeUri.toString()
            scope.launch {
                try {
                    val displayName = withContext(Dispatchers.IO) {
                        AutoBackupExecutor.resolveTreeDisplayName(context, treeUri)
                    }
                    val oldTreeUri = preferences.settings.first().treeUri
                    preferences.setFolder(newTreeUri, displayName)
                    if (oldTreeUri.isNotBlank() && oldTreeUri != newTreeUri) {
                        try {
                            context.contentResolver.releasePersistableUriPermission(Uri.parse(oldTreeUri), flags)
                        } catch (_: SecurityException) {
                            // 既に失効・解放済みの場合は無視する
                        } catch (_: IllegalArgumentException) {
                            // 不正な旧 URI の場合は無視する
                        }
                    }
                    scheduler.syncSchedule(preferences.settings.first())
                    Toast.makeText(context, "保存先を「$displayName」に設定しました", Toast.LENGTH_SHORT).show()
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    Toast.makeText(context, "保存先の保存に失敗しました: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    SettingsAutoBackupBlockContent(
        settings = settings,
        isBusy = isExternalProcessing || isRunningNow,
        onSelectFolderClick = { folderLauncher.launch(null) },
        onSelectInterval = { interval ->
            scope.launch {
                try {
                    preferences.setInterval(interval)
                    scheduler.syncSchedule(preferences.settings.first())
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    Toast.makeText(context, "間隔の保存に失敗しました: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                }
            }
        },
        onSelectMaxGenerations = { count ->
            scope.launch {
                try {
                    preferences.setMaxGenerations(count)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    Toast.makeText(context, "世代数の保存に失敗しました: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                }
            }
        },
        onRunNowClick = {
            if (isRunningNow || isExternalProcessing) return@SettingsAutoBackupBlockContent
            isRunningNow = true
            onProcessingChanged(true)
            scope.launch {
                try {
                    val status = executor.execute()
                    val msg = when (status) {
                        AutoBackupStatus.SUCCESS -> "自動バックアップを実行しました"
                        AutoBackupStatus.PERMISSION_LOST -> "フォルダのアクセス権限が失効しています。再選択してください"
                        AutoBackupStatus.FAILED,
                        AutoBackupStatus.IDLE -> "自動バックアップに失敗しました"
                    }
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                } catch (ce: CancellationException) {
                    throw ce
                } finally {
                    isRunningNow = false
                    onProcessingChanged(false)
                }
            }
        },
    )
}

@Composable
internal fun SettingsAutoBackupBlockContent(
    settings: AutoBackupSettings,
    isBusy: Boolean,
    onSelectFolderClick: () -> Unit,
    onSelectInterval: (AutoBackupInterval) -> Unit,
    onSelectMaxGenerations: (Int) -> Unit,
    onRunNowClick: () -> Unit,
) {
    val folderSummary = when {
        settings.lastStatus == AutoBackupStatus.PERMISSION_LOST && settings.treeUri.isNotBlank() ->
            "${settings.folderDisplayName.ifBlank { "選択済みフォルダ" }}（権限失効・再選択してください）"
        settings.treeUri.isNotBlank() ->
            settings.folderDisplayName.ifBlank { "選択済みフォルダ" }
        else -> "未設定（タップしてフォルダを選択）"
    }
    val runNowSummary = formatAutoBackupLastRunSummary(settings)

    HycoPreferenceDivider()

    HycoArrowPreference(
        title = SettingsCatalog.titleOf(SettingId.BACKUP_AUTO_FOLDER),
        summary = folderSummary,
        enabled = !isBusy,
        onClick = onSelectFolderClick,
        modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.BACKUP_AUTO_FOLDER)),
        trailing = {
            HycoIcon(
                imageVector = HycoIcons.Folder,
                contentDescription = "フォルダを選択",
                tint = if (settings.lastStatus == AutoBackupStatus.PERMISSION_LOST) {
                    HycoTheme.colors.error
                } else {
                    HycoTheme.colors.primary
                },
            )
        },
    )

    HycoDropdownPreference(
        title = SettingsCatalog.titleOf(SettingId.BACKUP_AUTO_INTERVAL),
        summary = "端末のバッテリーと空き容量に余裕がある時に自動保存します（手動 JSON には含まれません）",
        items = AutoBackupInterval.entries.map { it.displayName },
        selectedIndex = AutoBackupInterval.entries.indexOf(settings.interval).coerceAtLeast(0),
        enabled = !isBusy && settings.treeUri.isNotBlank(),
        onSelectedIndexChange = { index ->
            AutoBackupInterval.entries.getOrNull(index)?.let(onSelectInterval)
        },
        modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.BACKUP_AUTO_INTERVAL)),
    )

    HycoDropdownPreference(
        title = SettingsCatalog.titleOf(SettingId.BACKUP_AUTO_GENERATIONS),
        summary = "自動バックアップファイルのみを新しい順に保持し、手動バックアップは削除しません",
        items = AutoBackupSettings.GENERATION_OPTIONS.map { "${it} 世代" },
        selectedIndex = AutoBackupSettings.GENERATION_OPTIONS.indexOf(settings.maxGenerations).coerceAtLeast(0),
        enabled = !isBusy,
        onSelectedIndexChange = { index ->
            AutoBackupSettings.GENERATION_OPTIONS.getOrNull(index)?.let(onSelectMaxGenerations)
        },
        modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.BACKUP_AUTO_GENERATIONS)),
    )

    HycoArrowPreference(
        title = SettingsCatalog.titleOf(SettingId.BACKUP_AUTO_RUN_NOW),
        summary = runNowSummary,
        enabled = !isBusy && settings.treeUri.isNotBlank(),
        onClick = onRunNowClick,
        modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.BACKUP_AUTO_RUN_NOW)),
    )
}

internal fun formatAutoBackupLastRunSummary(settings: AutoBackupSettings): String {
    if (settings.lastRunAtMillis <= 0L) {
        return if (settings.treeUri.isBlank()) {
            "保存先フォルダを選択すると自動バックアップを実行できます"
        } else {
            "まだ実行履歴がありません（タップして今すぐ保存）"
        }
    }
    val dateText = DateTimeFormatters.formatEpochMillisToDateTime(settings.lastRunAtMillis)
    val detail = settings.lastMessage.takeIf { it.isNotBlank() }?.let { " • $it" }.orEmpty()
    return "最終: $dateText（${settings.lastStatus.displayName}）$detail"
}
