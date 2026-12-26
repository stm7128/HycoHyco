package com.github.stm7128.hycohyco.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoCard
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIconButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextField
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons
import java.util.Locale
import kotlin.math.roundToLong

private const val MAX_BODY_LINES = 5
private const val MS_PER_SECOND_DOUBLE = 1_000.0
private const val MS_PER_SECOND_FLOAT = 1_000f
private const val MAX_START_SECONDS_LABEL = 60

/**
 * コメントアート・弾幕プレビュー用のエントリ追加フォームと一覧エディタ。
 *
 * 両テーマ対応のため `ui/designsystem/` 共通部品のみを使用する。
 */
@Composable
internal fun SettingsDanmakuPreviewEditor(
    entries: List<DanmakuPreviewEntry>,
    onAddEntry: (body: String, commandsText: String, vposMs: Long) -> Unit,
    onRemoveEntry: (Long) -> Unit,
    onClearEntries: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var bodyDraft by remember { mutableStateOf("") }
    var commandsDraft by remember { mutableStateOf("ue big red full @5") }
    var startSecondsDraft by remember { mutableStateOf("0") }

    val parsedVposMs = parsePreviewStartSecondsToMs(startSecondsDraft)
    val canAdd = bodyDraft.isNotBlank() && parsedVposMs != null

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        HycoText(
            text = "コメントを追加",
            style = HycoTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = HycoTheme.colors.onSurface,
        )

        HycoTextField(
            value = bodyDraft,
            onValueChange = { bodyDraft = it },
            label = "コメント本文（複数行可）",
            placeholder = "複数行のコメントアートを入力",
            singleLine = false,
            maxLines = MAX_BODY_LINES,
        )

        HycoTextField(
            value = commandsDraft,
            onValueChange = { commandsDraft = it },
            label = "コマンド（空白区切り）",
            placeholder = "例: ue big red full @5",
            singleLine = true,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HycoTextField(
                value = startSecondsDraft,
                onValueChange = { startSecondsDraft = it },
                label = "開始時刻（0〜${MAX_START_SECONDS_LABEL}秒）",
                placeholder = "0",
                singleLine = true,
                isError = parsedVposMs == null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f),
            )
            HycoButton(
                text = "追加",
                enabled = canAdd,
                onClick = {
                    val vposMs = parsedVposMs ?: return@HycoButton
                    onAddEntry(bodyDraft, commandsDraft, vposMs)
                    bodyDraft = ""
                },
            )
        }

        if (parsedVposMs == null) {
            HycoText(
                text = "開始時刻は 0 以上の数値で入力してください",
                style = HycoTheme.typography.bodySmall,
                color = HycoTheme.colors.error,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HycoText(
                text = "エントリ一覧（${entries.size}件）",
                style = HycoTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = HycoTheme.colors.onSurface,
            )
            HycoTextButton(
                text = "全消去",
                enabled = entries.isNotEmpty(),
                contentColor = HycoTheme.colors.error,
                onClick = onClearEntries,
            )
        }

        if (entries.isEmpty()) {
            HycoText(
                text = "エントリがありません。上のフォームから追加するか、プリセットを選択してください。",
                style = HycoTheme.typography.bodySmall,
                color = HycoTheme.colors.onSurfaceVariant,
            )
        } else {
            entries.forEach { entry ->
                PreviewEntryRow(
                    entry = entry,
                    onRemove = { onRemoveEntry(entry.id) },
                )
            }
        }
    }
}

@Composable
private fun PreviewEntryRow(
    entry: DanmakuPreviewEntry,
    onRemove: () -> Unit,
) {
    val lines = entry.body.lines()
    val firstLine = lines.firstOrNull { it.isNotEmpty() }.orEmpty()
    val extraLineCount = (lines.size - 1).coerceAtLeast(0)
    val roleSuffix = buildString {
        if (entry.isOwner) append(" [投稿者]")
        if (entry.isMyComment) append(" [自コメ]")
    }
    val commandSummary = entry.commandsText.trim().ifEmpty { "コマンドなし" } + roleSuffix
    val timeLabel = String.format(Locale.US, "%.1fs", entry.vposMs / MS_PER_SECOND_FLOAT)

    HycoCard(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                HycoText(
                    text = "$timeLabel  $commandSummary",
                    style = HycoTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    color = HycoTheme.colors.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                HycoText(
                    text = if (extraLineCount > 0) "$firstLine (+${extraLineCount}行)" else firstLine,
                    style = HycoTheme.typography.bodySmall,
                    color = HycoTheme.colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            HycoIconButton(onClick = onRemove) {
                HycoIcon(
                    imageVector = HycoIcons.DeleteOutline,
                    contentDescription = "エントリを削除",
                    tint = HycoTheme.colors.onSurfaceVariant,
                )
            }
        }
    }
}

private fun parsePreviewStartSecondsToMs(input: String): Long? {
    val trimmed = input.trim()
    if (trimmed.isEmpty()) return 0L
    val seconds = trimmed.toDoubleOrNull() ?: return null
    if (!seconds.isFinite() || seconds < 0.0) return null
    return (seconds * MS_PER_SECOND_DOUBLE)
        .roundToLong()
        .coerceIn(0L, DanmakuPreviewBuilder.MAX_PREVIEW_VPOS_MS)
}
