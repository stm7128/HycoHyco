package com.github.stm7128.hycohyco.ui.settings

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.github.stm7128.hycohyco.data.local.StorageCacheManager
import com.github.stm7128.hycohyco.data.local.StorageUsage
import com.github.stm7128.hycohyco.domain.model.DownloadedVideoItem.Companion.formatFileSize
import com.github.stm7128.hycohyco.domain.util.suspendRunCatching
import com.github.stm7128.hycohyco.ui.common.AppUpdateController
import com.github.stm7128.hycohyco.ui.common.AppUpdatePhase
import com.github.stm7128.hycohyco.ui.common.clearThumbnailMemoryCache
import com.github.stm7128.hycohyco.ui.common.getThumbnailMemoryCacheBytes
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoAlertDialog
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoArrowPreference
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoInfoPreference
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoPreferenceSection
import com.github.stm7128.hycohyco.ui.settings.search.SettingId
import com.github.stm7128.hycohyco.ui.settings.search.SettingsCatalog
import com.github.stm7128.hycohyco.ui.settings.search.SettingsCategoryId
import com.github.stm7128.hycohyco.ui.settings.search.SettingsSearchTarget
import com.github.stm7128.hycohyco.ui.settings.search.settingsSearchAnchor
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

@Composable
internal fun SettingsStorageSection(
    storageCacheManager: StorageCacheManager = koinInject(),
    appUpdateController: AppUpdateController = koinInject()
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var usage by remember { mutableStateOf<StorageUsage?>(null) }
    var isProcessing by remember { mutableStateOf(true) }
    var showConfirmation by remember { mutableStateOf(false) }

    suspend fun measure() {
        usage = suspendRunCatching { storageCacheManager.measure(getThumbnailMemoryCacheBytes()) }.getOrNull()
    }

    LaunchedEffect(storageCacheManager) {
        isProcessing = true
        measure()
        isProcessing = false
    }

    SettingsStorageSectionContent(
        usage = usage,
        isProcessing = isProcessing,
        onClearCacheClick = { showConfirmation = true },
    )

    HycoAlertDialog(
        visible = showConfirmation,
        title = "キャッシュを削除",
        message = "一時ファイルとサムネイルのメモリキャッシュを削除しますか？",
        onDismissRequest = { showConfirmation = false },
        confirmText = "削除",
        dismissText = "キャンセル",
        isDestructive = true,
        onConfirm = {
            showConfirmation = false
            isProcessing = true
            val keepUpdateFiles = when (val phase = appUpdateController.uiState.value.updatePhase) {
                AppUpdatePhase.Idle -> false
                is AppUpdatePhase.Error -> phase.downloadedApkPath != null
                else -> true
            }
            scope.launch {
                val cleared = suspendRunCatching {
                    storageCacheManager.clearTemporaryCaches(keepUpdateFiles, ::clearThumbnailMemoryCache)
                }.getOrDefault(false)
                measure()
                isProcessing = false
                val message = when {
                    !cleared -> "一部のキャッシュを削除できませんでした"
                    keepUpdateFiles -> "利用中の更新ファイルを除いてキャッシュを削除しました"
                    else -> "キャッシュを削除しました"
                }
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            }
        }
    )
}

@Composable
internal fun SettingsStorageSectionContent(
    usage: StorageUsage?,
    isProcessing: Boolean,
    onClearCacheClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val unavailable = if (isProcessing) "計測中" else "容量を取得できませんでした"
    HycoPreferenceSection(
        title = SettingsCatalog.titleOf(SettingsCategoryId.STORAGE),
        modifier = modifier.settingsSearchAnchor(SettingsSearchTarget.Category(SettingsCategoryId.STORAGE)),
    ) {
        HycoInfoPreference(
            title = SettingsCatalog.titleOf(SettingId.STORAGE_OFFLINE_DOWNLOADS),
            summary = usage?.let { formatFileSize(it.offlineDownloadBytes) } ?: unavailable,
            modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.STORAGE_OFFLINE_DOWNLOADS)),
        )
        HycoInfoPreference(
            title = SettingsCatalog.titleOf(SettingId.STORAGE_TEMPORARY_CACHE),
            summary = usage?.let {
                "一時ファイル ${formatFileSize(it.temporaryFileBytes)} ／ サムネイルメモリ ${formatFileSize(it.thumbnailMemoryBytes)}"
            } ?: unavailable,
            modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.STORAGE_TEMPORARY_CACHE)),
        )
        HycoArrowPreference(
            title = SettingsCatalog.titleOf(SettingId.STORAGE_CLEAR_CACHE),
            onClick = onClearCacheClick,
            enabled = !isProcessing,
            modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.STORAGE_CLEAR_CACHE)),
        )
    }
}
