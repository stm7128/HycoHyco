package com.github.stm7128.hycohyco.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoAlertDialog
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIconButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextButton
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/**
 * ライブラリ各画面で共通利用する選択モード操作バー。
 */
@Composable
internal fun LibrarySelectionBar(
    selectedCount: Int,
    totalVisibleCount: Int,
    onClose: () -> Unit,
    onToggleSelectAll: () -> Unit,
    onConfirmAction: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    actionLabel: String = "削除",
    isBusy: Boolean = false,
) {
    val allSelected = totalVisibleCount > 0 && selectedCount >= totalVisibleCount
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(HycoTheme.colors.surfaceContainer)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HycoIconButton(onClick = onClose, enabled = !isBusy) {
            HycoIcon(
                imageVector = HycoIcons.Close,
                contentDescription = "選択を終了",
                tint = HycoTheme.colors.onSurface,
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            HycoText(
                text = "${selectedCount}件選択中",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = HycoTheme.colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                HycoText(
                    text = subtitle,
                    fontSize = 11.sp,
                    color = HycoTheme.colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        HycoTextButton(
            text = if (allSelected) "全解除" else "全選択",
            onClick = onToggleSelectAll,
            enabled = !isBusy && totalVisibleCount > 0,
        )
        Spacer(modifier = Modifier.width(4.dp))
        HycoButton(
            text = actionLabel,
            onClick = onConfirmAction,
            enabled = !isBusy && selectedCount > 0,
        )
    }
}

/**
 * 選択一括破壊的操作の共通確認ダイアログ。
 */
@Composable
internal fun LibraryBatchActionConfirmDialog(
    visible: Boolean,
    title: String,
    message: String,
    confirmText: String,
    onDismissRequest: () -> Unit,
    onConfirm: () -> Unit,
    isBusy: Boolean = false,
) {
    HycoAlertDialog(
        visible = visible,
        onDismissRequest = { if (!isBusy) onDismissRequest() },
        title = title,
        message = message,
        confirmText = confirmText,
        dismissText = "キャンセル",
        isDestructive = true,
        confirmEnabled = !isBusy,
        onConfirm = onConfirm,
    )
}
