package com.github.stm7128.hycohyco.ui.settings

import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncInterval
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncStatus
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoAlertDialog
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoArrowPreference
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoDropdownPreference
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoInfoPreference
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoPreferenceSection
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoSwitchPreference
import com.github.stm7128.hycohyco.ui.settings.search.SettingId
import com.github.stm7128.hycohyco.ui.settings.search.SettingsCatalog
import com.github.stm7128.hycohyco.ui.settings.search.SettingsCategoryId
import com.github.stm7128.hycohyco.ui.settings.search.SettingsSearchTarget
import com.github.stm7128.hycohyco.ui.settings.search.settingsSearchAnchor
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.koin.compose.viewmodel.koinViewModel

@Composable
internal fun SettingsWatchHistorySyncSection(
    userSession: UserSession,
    modifier: Modifier = Modifier,
    viewModel: SettingsWatchHistorySyncViewModel = koinViewModel(),
    externalUiState: SettingsWatchHistorySyncUiState? = null,
) {
    val uiState = externalUiState ?: viewModel.uiState.collectAsStateWithLifecycle().value

    SettingsWatchHistorySyncSectionContent(
        userSession = userSession,
        uiState = uiState,
        onSyncNow = viewModel::syncNow,
        onSelectAutoSyncInterval = viewModel::selectAutoSyncInterval,
        onToggleWifiOnly = viewModel::toggleWifiOnly,
        onRequestClearImported = viewModel::requestClearImported,
        modifier = modifier,
    )

    HycoAlertDialog(
        visible = uiState.pendingAutoInterval != null,
        onDismissRequest = { viewModel.dismissPendingAutoInterval() },
        title = "自動同期を有効にする",
        message = "初回はクラウド視聴履歴から現在取得できる範囲を取り込みます（動画本体は保存されず、端末から削除してもクラウドには影響しません）。",
        confirmText = "有効にする",
        onConfirm = { viewModel.confirmPendingAutoInterval() },
        dismissText = "キャンセル",
    )

    val accountLabel = uiState.accountName.ifBlank { "ID: ${uiState.accountId}" }
    HycoAlertDialog(
        visible = uiState.showClearImportedDialog,
        onDismissRequest = { viewModel.dismissClearImportedDialog() },
        title = "取り込み履歴を削除",
        message = "このアカウント（$accountLabel）の取り込み済みクラウド履歴を削除しますか？端末で直接視聴した共通履歴とニコニコ側のクラウド履歴は残ります。",
        confirmText = "削除",
        onConfirm = { viewModel.confirmClearImported() },
        dismissText = "キャンセル",
        isDestructive = true,
    )

    HycoAlertDialog(
        visible = uiState.showSyncRunningDialog,
        onDismissRequest = { viewModel.dismissSyncRunningDialog() },
        title = "同期を実行中です",
        message = "現在 ${uiState.syncProgress.pagesFetched} ページ目（${uiState.syncProgress.itemsReceived} 件）を処理中です。",
        confirmText = "中止する",
        onConfirm = { viewModel.cancelRunningSync() },
        dismissText = "閉じる",
    )
}

@Composable
internal fun SettingsWatchHistorySyncSectionContent(
    userSession: UserSession,
    uiState: SettingsWatchHistorySyncUiState,
    onSyncNow: () -> Unit,
    onSelectAutoSyncInterval: (WatchHistorySyncInterval) -> Unit,
    onToggleWifiOnly: (Boolean) -> Unit,
    onRequestClearImported: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isLoggedIn = uiState.isLoggedIn && userSession.isLoggedIn

    HycoPreferenceSection(
        title = SettingsCatalog.titleOf(SettingsCategoryId.WATCH_HISTORY_SYNC),
        modifier = modifier.settingsSearchAnchor(SettingsSearchTarget.Category(SettingsCategoryId.WATCH_HISTORY_SYNC)),
    ) {
        if (!isLoggedIn) {
            HycoInfoPreference(
                title = SettingsCatalog.titleOf(SettingsCategoryId.WATCH_HISTORY_SYNC),
                summary = "ニコニコアカウントにログインすると、クラウド視聴履歴の取り込みと自動同期を利用できます",
            )
            return@HycoPreferenceSection
        }

        val isReady = uiState.isSyncStateLoaded
        val syncSummary = when {
            !isReady -> "同期設定を読み込み中…"
            uiState.syncProgress.isRunning ->
                "同期中… (${uiState.syncProgress.pagesFetched} ページ / ${uiState.syncProgress.itemsReceived} 件)"
            uiState.isSyncSubmitting -> "同期を開始しています…"
            else -> "クラウド視聴履歴を端末へ一方向で取り込みます"
        }
        HycoArrowPreference(
            title = SettingsCatalog.titleOf(SettingId.WATCH_HISTORY_SYNC_NOW),
            summary = syncSummary,
            onClick = onSyncNow,
            modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.WATCH_HISTORY_SYNC_NOW)),
        )

        uiState.lastOperationFeedback?.let { feedback ->
            HycoInfoPreference(
                title = "今回の操作結果",
                summary = feedback,
            )
        }

        val intervals = WatchHistorySyncInterval.entries
        val currentIdx = intervals.indexOf(uiState.syncState.autoSyncInterval).coerceAtLeast(0)
        HycoDropdownPreference(
            title = SettingsCatalog.titleOf(SettingId.WATCH_HISTORY_AUTO_SYNC_INTERVAL),
            summary = if (isReady) "定期同期は目安であり、端末の省電力制御等で遅れる場合があります" else "読み込み中…",
            items = intervals.map { it.label },
            selectedIndex = currentIdx,
            onSelectedIndexChange = { idx ->
                intervals.getOrNull(idx)?.let(onSelectAutoSyncInterval)
            },
            modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.WATCH_HISTORY_AUTO_SYNC_INTERVAL)),
        )

        HycoSwitchPreference(
            title = SettingsCatalog.titleOf(SettingId.WATCH_HISTORY_SYNC_WIFI_ONLY),
            summary = "モバイルデータ通信時や接続判定不能時は同期を送信しません",
            checked = uiState.syncState.wifiOnly,
            onCheckedChange = onToggleWifiOnly,
            modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.WATCH_HISTORY_SYNC_WIFI_ONLY)),
        )

        val lastSuccessText = when {
            !isReady -> "読み込み中…"
            uiState.syncState.lastSyncSuccessAt > 0L -> DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm", Locale.ROOT)
                .format(Instant.ofEpochMilli(uiState.syncState.lastSyncSuccessAt).atZone(ZoneId.systemDefault()))
            else -> "未同期"
        }
        HycoInfoPreference(
            title = SettingsCatalog.titleOf(SettingId.WATCH_HISTORY_LAST_SYNC_AT),
            summary = lastSuccessText,
            modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.WATCH_HISTORY_LAST_SYNC_AT)),
        )

        val savedResultSummary = when {
            !isReady -> "読み込み中…"
            uiState.syncState.lastSyncStatus == WatchHistorySyncStatus.NEVER -> "まだ同期されていません"
            else -> uiState.syncState.lastSyncMessage.ifBlank { uiState.syncState.lastSyncStatus.name }
        }
        HycoInfoPreference(
            title = SettingsCatalog.titleOf(SettingId.WATCH_HISTORY_SAVED_RESULT),
            summary = savedResultSummary,
            modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.WATCH_HISTORY_SAVED_RESULT)),
        )

        HycoArrowPreference(
            title = SettingsCatalog.titleOf(SettingId.WATCH_HISTORY_CLEAR_IMPORTED),
            summary = "端末の共通再生履歴は残し、クラウドから取り込んだ分だけを削除します",
            onClick = onRequestClearImported,
            modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.WATCH_HISTORY_CLEAR_IMPORTED)),
        )
    }
}
