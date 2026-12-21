package com.github.stm7128.hycohyco.ui.settings

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoCard
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoProgressIndicator
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText

/**
 * クラッシュ診断シート内の「保存済みの記録」表示カード。
 */
@Composable
internal fun CrashDiagnosticsRecordCard(
    uiState: SettingsCrashDiagnosticsUiState,
    onCopyPreview: (String) -> Unit,
    onRequestDelete: () -> Unit,
    onRefresh: () -> Unit,
) {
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

                !uiState.isAvailable -> {
                    HycoText(
                        text = CrashDiagnosticsMessages.UNAVAILABLE,
                        style = HycoTheme.typography.bodyMedium,
                        color = HycoTheme.colors.error,
                    )
                }

                uiState.recordState is CrashDiagnosticsRecordState.PendingDeletion -> {
                    HycoText(
                        text = "削除待ちの記録は非表示にしています。上の再試行ボタンから削除を完了してください。",
                        style = HycoTheme.typography.bodyMedium,
                        color = HycoTheme.colors.error,
                    )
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
}
