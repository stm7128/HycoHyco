package com.github.stm7128.hycohyco.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.github.stm7128.hycohyco.data.sync.WatchHistoryAutoSyncCoordinator
import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncInterval
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncProgress
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncState
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncStatus
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncTrigger
import com.github.stm7128.hycohyco.domain.repository.LibraryRepository
import com.github.stm7128.hycohyco.domain.repository.WatchHistorySyncRepository
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoAlertDialog
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoArrowPreference
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoDropdownPreference
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoInfoPreference
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoPreferenceSection
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoSwitchPreference
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

@Composable
internal fun SettingsWatchHistorySyncSection(
    userSession: UserSession,
    syncRepository: WatchHistorySyncRepository = koinInject(),
    autoSyncCoordinator: WatchHistoryAutoSyncCoordinator = koinInject(),
    libraryRepository: LibraryRepository = koinInject(),
) {
    val scope = rememberCoroutineScope()
    val accountId = userSession.userId
    val syncStateFlow = remember(accountId, userSession.isLoggedIn) {
        if (userSession.isLoggedIn && accountId > 0L) {
            syncRepository.observeSyncState(accountId)
        } else {
            flowOf(WatchHistorySyncState(accountId = 0L))
        }
    }
    val syncState by syncStateFlow.collectAsState(initial = WatchHistorySyncState(accountId = accountId))
    val syncProgress by syncRepository.syncProgress.collectAsState(initial = WatchHistorySyncProgress())

    var pendingAutoInterval by remember(accountId, userSession.isLoggedIn) { mutableStateOf<WatchHistorySyncInterval?>(null) }
    var showClearImportedDialog by remember(accountId, userSession.isLoggedIn) { mutableStateOf(false) }
    var showSyncRunningDialog by remember(accountId, userSession.isLoggedIn) { mutableStateOf(false) }

    HycoPreferenceSection(title = "視聴履歴の同期") {
        if (!userSession.isLoggedIn) {
            HycoInfoPreference(
                title = "視聴履歴の同期",
                summary = "ニコニコアカウントにログインすると、クラウド視聴履歴の取り込みと自動同期を利用できます",
            )
            return@HycoPreferenceSection
        }

        val syncSummary = if (syncProgress.isRunning) {
            "同期中… (${syncProgress.pagesFetched} ページ / ${syncProgress.itemsReceived} 件)"
        } else {
            "クラウド視聴履歴を端末へ一方向で取り込みます"
        }
        HycoArrowPreference(
            title = "今すぐ同期",
            summary = syncSummary,
            onClick = {
                if (syncProgress.isRunning) {
                    showSyncRunningDialog = true
                } else {
                    scope.launch {
                        syncRepository.sync(trigger = WatchHistorySyncTrigger.MANUAL_SYNC)
                    }
                }
            },
        )

        val intervals = WatchHistorySyncInterval.entries
        val currentIdx = intervals.indexOf(syncState.autoSyncInterval).coerceAtLeast(0)
        HycoDropdownPreference(
            title = "自動同期・同期のタイミング",
            summary = "定期同期は目安であり、端末の省電力制御等で遅れる場合があります",
            items = intervals.map { it.label },
            selectedIndex = currentIdx,
            onSelectedIndexChange = { idx ->
                val chosen = intervals.getOrNull(idx) ?: WatchHistorySyncInterval.OFF
                if (syncState.autoSyncInterval == WatchHistorySyncInterval.OFF &&
                    chosen != WatchHistorySyncInterval.OFF &&
                    !syncState.initialImportCompleted
                ) {
                    pendingAutoInterval = chosen
                } else {
                    scope.launch {
                        autoSyncCoordinator.updateSettingsAndReschedule(accountId, chosen, syncState.wifiOnly)
                    }
                }
            },
        )

        HycoSwitchPreference(
            title = "Wi-Fi 接続時のみ",
            summary = "モバイルデータ通信時や接続判定不能時は同期を送信しません",
            checked = syncState.wifiOnly,
            onCheckedChange = { checked ->
                scope.launch {
                    autoSyncCoordinator.updateSettingsAndReschedule(accountId, syncState.autoSyncInterval, checked)
                }
            },
        )

        val lastSuccessText = if (syncState.lastSyncSuccessAt > 0L) {
            DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm", Locale.ROOT)
                .format(Instant.ofEpochMilli(syncState.lastSyncSuccessAt).atZone(ZoneId.systemDefault()))
        } else {
            "未同期"
        }
        HycoInfoPreference(
            title = "最終成功日時",
            summary = lastSuccessText,
        )

        val resultSummary = when (syncState.lastSyncStatus) {
            WatchHistorySyncStatus.NEVER -> "まだ同期されていません"
            else -> syncState.lastSyncMessage.ifBlank { syncState.lastSyncStatus.name }
        }
        HycoInfoPreference(
            title = "直近の結果",
            summary = resultSummary,
        )

        HycoArrowPreference(
            title = "このアカウントの取り込み履歴を削除",
            summary = "端末の共通再生履歴は残し、クラウドから取り込んだ分だけを削除します",
            onClick = { showClearImportedDialog = true },
        )
    }

    HycoAlertDialog(
        visible = pendingAutoInterval != null,
        onDismissRequest = { pendingAutoInterval = null },
        title = "自動同期を有効にする",
        message = "初回はクラウド視聴履歴から現在取得できる範囲を取り込みます（動画本体は保存されず、端末から削除してもクラウドには影響しません）。",
        confirmText = "有効にする",
        onConfirm = {
            val chosen = pendingAutoInterval
            pendingAutoInterval = null
            if (chosen != null) {
                scope.launch {
                    autoSyncCoordinator.updateSettingsAndReschedule(accountId, chosen, syncState.wifiOnly)
                }
            }
        },
        dismissText = "キャンセル",
    )

    HycoAlertDialog(
        visible = showClearImportedDialog,
        onDismissRequest = { showClearImportedDialog = false },
        title = "取り込み履歴を削除",
        message = "このアカウント（${userSession.nickname.ifBlank { "ID: $accountId" }}）の取り込み済みクラウド履歴を削除しますか？端末で直接視聴した共通履歴とニコニコ側のクラウド履歴は残ります。",
        confirmText = "削除",
        onConfirm = {
            showClearImportedDialog = false
            scope.launch {
                (libraryRepository as? com.github.stm7128.hycohyco.domain.repository.WatchHistoryLocalProgressStore)
                    ?.clearImportedWatchHistory(accountId)
            }
        },
        dismissText = "キャンセル",
        isDestructive = true,
    )

    HycoAlertDialog(
        visible = showSyncRunningDialog,
        onDismissRequest = { showSyncRunningDialog = false },
        title = "同期を実行中です",
        message = "現在 ${syncProgress.pagesFetched} ページ目（${syncProgress.itemsReceived} 件）を処理中です。",
        confirmText = "中止する",
        onConfirm = {
            showSyncRunningDialog = false
            scope.launch { syncRepository.cancelActiveSync() }
        },
        dismissText = "閉じる",
    )
}
