package com.github.stm7128.hycohyco.ui.settings

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoAlertDialog
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoCard
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoModalBottomSheet
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoPreferenceSection
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoProgressIndicator
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoSwitchPreference
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextButton

/**
 * 「設定 → アプリ情報 → クラッシュ診断」の設定・確認用ボトムシート。
 *
 * 両テーマ（HyperOS / Material You）対応のため、`ui/designsystem/` の共通部品のみを使用する。
 */
@Composable
internal fun SettingsCrashDiagnosticsSheet(
    uiState: SettingsCrashDiagnosticsUiState,
    isDebuggable: Boolean,
    overlayTag: Any,
    onDismissRequest: () -> Unit,
    onSetEnabled: (Boolean) -> Unit,
    onCopyPreview: (String) -> Unit,
    onRequestDelete: () -> Unit,
    onConfirmDelete: () -> Unit,
    onDismissDeleteConfirm: () -> Unit,
    onRetryPendingDelete: () -> Unit,
    onRefresh: () -> Unit,
    onCreateDebugSample: () -> Unit,
) {
    HycoModalBottomSheet(
        visible = uiState.isSheetVisible,
        onDismissRequest = onDismissRequest,
        title = "クラッシュ診断",
        overlayTag = overlayTag,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            HycoCard {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    HycoText(
                        text = "プライバシーと保存範囲",
                        style = HycoTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = HycoTheme.colors.onSurface,
                    )
                    HycoText(
                        text = "初期状態はオフです。有効時のみ、未捕捉のエラー発生時に直近 1 件を端末内のバックアップ対象外領域へ保存します。外部送信・自動表示・自動 Issue 作成は行いません。",
                        style = HycoTheme.typography.bodySmall,
                        color = HycoTheme.colors.onSurfaceVariant,
                    )
                    HycoText(
                        text = "保存項目: スキーマ版・アプリ版・API レベル・例外型・許可済みのクラス/メソッド/行番号（最大 32 フレーム・16 KiB）",
                        style = HycoTheme.typography.bodySmall,
                        color = HycoTheme.colors.onSurfaceVariant,
                    )
                    HycoText(
                        text = "含めない項目: 例外メッセージ・自由文字列・URL・Cookie・ログ・アカウント/端末/動画 ID・履歴・画面名・絶対パス",
                        style = HycoTheme.typography.bodySmall,
                        color = HycoTheme.colors.onSurfaceVariant,
                    )
                    HycoText(
                        text = "設定自体は端末共通ですが、無効化・ログアウト・アカウント切替時に保存済みの記録を自動削除します。",
                        style = HycoTheme.typography.bodySmall,
                        color = HycoTheme.colors.onSurfaceVariant,
                    )
                }
            }

            HycoPreferenceSection(title = "設定") {
                HycoSwitchPreference(
                    title = "クラッシュ診断を有効にする",
                    summary = if (uiState.isEnabled) {
                        "オン（オフにすると記録も削除します）"
                    } else {
                        "オフ（新規記録は行われません）"
                    },
                    checked = uiState.isEnabled,
                    enabled = !uiState.isBusy,
                    onCheckedChange = onSetEnabled,
                )
            }

            uiState.errorMessage?.let { message ->
                HycoCard {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        HycoText(
                            text = message,
                            style = HycoTheme.typography.bodySmall,
                            color = HycoTheme.colors.error,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (uiState.pendingDeleteRetry) {
                                HycoButton(
                                    text = "削除を再試行",
                                    enabled = !uiState.isBusy,
                                    isDestructive = true,
                                    onClick = onRetryPendingDelete,
                                )
                            } else {
                                HycoTextButton(
                                    text = "再読み込み",
                                    enabled = !uiState.isBusy,
                                    onClick = onRefresh,
                                )
                            }
                        }
                    }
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

            HycoCard {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    HycoText(
                        text = "保存済みの記録",
                        style = HycoTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = HycoTheme.colors.onSurface,
                    )

                    when {
                        uiState.isLoading || uiState.isBusy -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                HycoProgressIndicator()
                                HycoText(
                                    text = if (uiState.isBusy) "処理中..." else "読み込み中...",
                                    style = HycoTheme.typography.bodyMedium,
                                    color = HycoTheme.colors.onSurfaceVariant,
                                )
                            }
                        }

                        uiState.recordState is CrashDiagnosticsRecordState.Available -> {
                            val preview = uiState.recordState.previewText
                            HycoText(
                                text = preview,
                                style = HycoTheme.typography.bodySmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    lineHeight = 16.sp,
                                ),
                                color = HycoTheme.colors.onSurface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                            )
                            HycoText(
                                text = "※ コピーした内容の貼り付け先（外部アプリ・チャット・Issue 等）からの削除は保証できません。",
                                style = HycoTheme.typography.bodySmall,
                                color = HycoTheme.colors.onSurfaceVariant,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                HycoButton(
                                    text = "内容をコピー",
                                    modifier = Modifier.weight(1f),
                                    onClick = { onCopyPreview(preview) },
                                )
                                HycoButton(
                                    text = "記録を削除",
                                    modifier = Modifier.weight(1f),
                                    isOutlined = true,
                                    isDestructive = true,
                                    onClick = onRequestDelete,
                                )
                            }
                        }

                        uiState.recordState is CrashDiagnosticsRecordState.CorruptedOrUnsupported -> {
                            HycoText(
                                text = "保存されている記録が破損しているか、非対応の形式のため表示できません。",
                                style = HycoTheme.typography.bodyMedium,
                                color = HycoTheme.colors.error,
                            )
                            HycoButton(
                                text = "破損した記録を削除",
                                isDestructive = true,
                                onClick = onRequestDelete,
                            )
                        }

                        uiState.recordState is CrashDiagnosticsRecordState.ReadError -> {
                            HycoText(
                                text = "保存された記録を読み込めませんでした。",
                                style = HycoTheme.typography.bodyMedium,
                                color = HycoTheme.colors.error,
                            )
                            HycoButton(
                                text = "再読み込み",
                                isOutlined = true,
                                onClick = onRefresh,
                            )
                        }

                        else -> {
                            HycoText(
                                text = "保存されている記録はありません。",
                                style = HycoTheme.typography.bodyMedium,
                                color = HycoTheme.colors.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            if (isDebuggable) {
                HycoTextButton(
                    text = "[Debug] サンプル記録を作成（クラッシュなし）",
                    enabled = uiState.isEnabled && !uiState.isBusy,
                    onClick = onCreateDebugSample,
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }

    HycoAlertDialog(
        visible = uiState.isDeleteConfirmVisible,
        onDismissRequest = onDismissDeleteConfirm,
        title = "診断記録を削除しますか？",
        message = "端末内に保存されている直近の診断記録を削除します。この操作は取り消せません。",
        confirmText = "削除する",
        dismissText = "キャンセル",
        isDestructive = true,
        onConfirm = onConfirmDelete,
    )
}
