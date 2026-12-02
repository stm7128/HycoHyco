package com.github.stm7128.hycohyco.ui.player

import androidx.compose.runtime.Composable
import com.github.stm7128.hycohyco.domain.model.CommentItem
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoAlertDialog

/**
 * 自コメント削除確認ダイアログ
 */
@Composable
fun CommentDeleteDialog(
    visible: Boolean,
    comment: CommentItem?,
    onDismissRequest: () -> Unit,
    onConfirmDelete: (CommentItem) -> Unit,
    onDismissFinished: () -> Unit = {}
) {
    HycoAlertDialog(
        visible = visible && comment != null,
        onDismissRequest = onDismissRequest,
        title = "コメントの削除",
        message = comment?.let { "「${it.body}」\nこのコメントを削除しますか？" },
        confirmText = "削除",
        onConfirm = {
            comment?.let(onConfirmDelete)
            onDismissRequest()
        },
        dismissText = "キャンセル",
        isDestructive = true,
        onDismissFinished = onDismissFinished
    )
}
