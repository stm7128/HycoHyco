package com.github.stm7128.hycohyco.ui.common.video

import com.github.stm7128.hycohyco.ui.common.openExternalWebLink
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.domain.model.VideoTag
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoAnimatedOverlaySlot
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoProgressIndicator
import java.net.URLEncoder
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextButton
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/**
 * 動画・ニコニコショート共通の折り返しタグチップ一覧コンポーネント
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VideoTagChipGroup(
    tags: List<VideoTag>,
    isEditable: Boolean,
    onTagClick: (String) -> Unit = {},
    modifier: Modifier = Modifier,
    isSubmitting: Boolean = false,
    hasR18Tag: Boolean = false,
    onAddTag: (String) -> Unit = {},
    onDeleteTag: (String) -> Unit = {},
    onOpenNicodic: ((String) -> Unit)? = null,
    canLockTags: Boolean = false,
    tagActions: VideoTagActions? = null,
    editState: VideoTagEditState = VideoTagEditState()
) {
    if (tags.isEmpty() && !isEditable) return

    val colors = HycoTheme.colors
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    var selectedTagForMenu by remember { mutableStateOf<VideoTag?>(null) }
    var isAddDialogVisible by remember { mutableStateOf(false) }
    var isEditSheetVisible by remember { mutableStateOf(false) }
    val actions = tagActions ?: VideoTagActions(onTagClick, onAddTag, onDeleteTag)
    val onBatchOperations = actions.onBatchOperations
    val busy = isSubmitting || editState.isSubmitting

    val openNicodicArticle: (VideoTag) -> Unit = { targetTag ->
        val resolvedUrl = targetTag.nicodicUrl?.takeIf { it.isNotBlank() } ?: run {
            val encoded = runCatching {
                URLEncoder.encode(targetTag.name, "UTF-8").replace("+", "%20")
            }.getOrDefault(targetTag.name)
            "https://dic.nicovideo.jp/a/$encoded"
        }
        if (onOpenNicodic != null) {
            onOpenNicodic(resolvedUrl)
        } else {
            openExternalWebLink(context, uriHandler, resolvedUrl)
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                HycoText(
                    text = "タグ (${tags.size})",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurfaceVariant
                )
                if (hasR18Tag) {
                    HycoText(
                        text = "R-18",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.error,
                        modifier = Modifier
                            .background(colors.error.copy(alpha = 0.14f), RoundedCornerShape(4.dp))
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    )
                }
                if (busy) {
                    HycoProgressIndicator(
                        modifier = Modifier.size(13.dp),
                        strokeWidth = 2.dp,
                        color = colors.primary
                    )
                }
            }
            if (isEditable && onBatchOperations != null) {
                HycoTextButton(
                    onClick = {
                        actions.onClearEditFeedback()
                        isEditSheetVisible = true
                    },
                    enabled = !busy
                ) {
                    HycoIcon(HycoIcons.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    HycoText(text = "編集")
                }
            } else {
                HycoText("長押しで大百科・操作", fontSize = 11.sp, color = colors.onSurfaceVariant.copy(alpha = 0.75f))
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            tags.forEach { tag ->
                VideoTagChip(
                    tag = tag,
                    onClick = { actions.onTagClick(tag.name) },
                    onLongClick = { selectedTagForMenu = tag },
                    onNicodicClick = { openNicodicArticle(tag) }
                )
            }

            if (isEditable) {
                AddTagChip(
                    enabled = !busy,
                    onClick = { isAddDialogVisible = true }
                )
            }
        }
    }

    HycoAnimatedOverlaySlot(targetState = selectedTagForMenu) { visible, targetTag, onDismissFinished ->
        val currentTag = tags.firstOrNull { it.name == targetTag.name }
        VideoTagActionDialog(
            visible = visible,
            tag = currentTag ?: targetTag,
            isEditable = isEditable && !busy && currentTag != null,
            onDismiss = { selectedTagForMenu = null },
            onDismissFinished = onDismissFinished,
            onSearchTag = { actions.onTagClick(targetTag.name) },
            onOpenNicodic = { openNicodicArticle(currentTag ?: targetTag) },
            onRequestDelete = { actions.onDeleteTag(targetTag.name) },
            canLockTags = canLockTags && isEditable && !busy && currentTag != null,
            onToggleLock = { currentTag?.let { actions.onToggleTagLock(it.name, !it.isLocked) } }
        )
    }

    AddVideoTagDialog(
        visible = isAddDialogVisible && isEditable,
        onDismiss = { isAddDialogVisible = false },
        onConfirmAdd = actions.onAddTag
    )

    if (onBatchOperations != null) {
        VideoTagEditSheet(
            visible = isEditSheetVisible && isEditable,
            tags = tags,
            canLockTags = canLockTags,
            editState = editState,
            onDismiss = { isEditSheetVisible = false },
            onBatchOperations = onBatchOperations
        )
    }
}
