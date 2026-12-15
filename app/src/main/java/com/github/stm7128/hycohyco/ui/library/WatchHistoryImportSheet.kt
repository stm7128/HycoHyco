package com.github.stm7128.hycohyco.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncProgress
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncStatus
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncSummary
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoAlertDialog
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoCard
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextButton

@Composable
internal fun WatchHistorySyncBanner(
    progress: WatchHistorySyncProgress,
    summary: WatchHistorySyncSummary?,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onDismissSummary: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!progress.isRunning && summary == null) return
    HycoCard(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        if (progress.isRunning) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    HycoText(
                        text = "クラウド履歴を取り込み中…",
                        fontSize = 13.sp,
                        color = HycoTheme.colors.onSurface,
                    )
                    HycoText(
                        text = "${progress.pagesFetched} ページ取得 / ${progress.itemsReceived} 件受信",
                        fontSize = 12.sp,
                        color = HycoTheme.colors.onSurfaceVariant,
                    )
                }
                HycoTextButton(text = "中止", onClick = onCancel)
            }
        } else if (summary != null) {
            val textColor = if (summary.status == WatchHistorySyncStatus.FAILED) {
                HycoTheme.colors.error
            } else {
                HycoTheme.colors.onSurface
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                HycoText(
                    text = summary.message.ifBlank { "同期が完了しました" },
                    fontSize = 12.sp,
                    color = textColor,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    if (summary.status == WatchHistorySyncStatus.FAILED || summary.status == WatchHistorySyncStatus.PARTIAL) {
                        HycoTextButton(text = "再試行", onClick = onRetry)
                    }
                    HycoTextButton(text = "閉じる", onClick = onDismissSummary)
                }
            }
        }
    }
}

@Composable
internal fun WatchHistoryImportConfirmDialog(
    visible: Boolean,
    accountName: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val accountLabel = accountName.ifBlank { "ログイン中のアカウント" }
    HycoAlertDialog(
        visible = visible,
        onDismissRequest = onDismiss,
        title = "クラウドから視聴履歴を取り込む",
        message = "対象アカウント: $accountLabel\n" +
            "・ニコニコのクラウド視聴履歴から現在取得できる範囲を端末へ取り込みます（動画本体は自動保存されません）。\n" +
            "・取り込んだ履歴は現在のアカウントに紐づけて端末へ保存されます。\n" +
            "・端末履歴から削除してもニコニコ側のクラウド履歴には影響しません。\n" +
            "・取り込みだけでは自動同期は有効になりません。",
        confirmText = "取り込む",
        onConfirm = onConfirm,
        dismissText = "キャンセル",
    )
}
