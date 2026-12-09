package com.github.stm7128.hycohyco.ui.player

import androidx.compose.runtime.Composable
import com.github.stm7128.hycohyco.domain.model.CommentItem
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoAnimatedOverlaySlot

@Composable
internal fun CommentListPastLogBanner(dateLabel: String?, onResetToLatest: () -> Unit) {
    if (dateLabel != null) PastLogActiveBanner(dateLabel = dateLabel, onResetToLatest = onResetToLatest)
}

@Composable
internal fun CommentListDialogs(
    showPastLogDialog: Boolean,
    selectedCommentForNg: CommentItem?,
    commentToDelete: CommentItem?,
    onDismissPastLog: () -> Unit,
    onLoadPastComments: (Long, String) -> Unit,
    onDismissNg: () -> Unit,
    onAddNgUserId: (String) -> Unit,
    onAddNgWord: (String) -> Unit,
    onDismissDelete: () -> Unit,
    onDeleteComment: (CommentItem) -> Unit
) {
    PastCommentDatePickerDialog(
        visible = showPastLogDialog,
        onDateSelected = { timestamp, label ->
            onDismissPastLog()
            onLoadPastComments(timestamp, label)
        },
        onDismiss = onDismissPastLog
    )
    HycoAnimatedOverlaySlot(targetState = selectedCommentForNg) { visible, comment, onDismissFinished ->
        CommentNgSheet(
            visible = visible,
            comment = comment,
            onDismiss = onDismissNg,
            onAddNgUserId = onAddNgUserId,
            onAddNgWord = onAddNgWord,
            onDismissFinished = onDismissFinished
        )
    }
    HycoAnimatedOverlaySlot(targetState = commentToDelete) { visible, comment, onDismissFinished ->
        CommentDeleteDialog(
            visible = visible,
            comment = comment,
            onDismissRequest = onDismissDelete,
            onConfirmDelete = onDeleteComment,
            onDismissFinished = onDismissFinished
        )
    }
}
