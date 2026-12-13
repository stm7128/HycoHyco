package com.github.stm7128.hycohyco.ui.common.video

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.domain.model.TagMutationOperation
import com.github.stm7128.hycohyco.domain.model.VideoTag
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIconButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoModalBottomSheet
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextField
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/** タグ一覧を表示しながら単発操作と複数選択の順次編集を行う */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun VideoTagEditSheet(
    visible: Boolean,
    tags: List<VideoTag>,
    canLockTags: Boolean,
    editState: VideoTagEditState,
    onDismiss: () -> Unit,
    onBatchOperations: (List<TagMutationOperation>, String) -> Unit
) {
    var input by remember { mutableStateOf("") }
    var selectedNames by remember { mutableStateOf(emptySet<String>()) }
    var pendingAdd by remember { mutableStateOf<PendingTagAddition?>(null) }
    var pendingDeletePlan by remember { mutableStateOf<BatchTagDeletePlan?>(null) }
    val names = remember(tags) { tags.mapTo(mutableSetOf()) { it.name } }
    val selected = tags.filter { it.name in selectedNames }
    val allSelected = tags.isNotEmpty() && selected.size == tags.size
    val enabled = !editState.isSubmitting && pendingAdd == null

    LaunchedEffect(names) {
        selectedNames = selectedNames.intersect(names)
        pendingDeletePlan = null
    }
    LaunchedEffect(editState, pendingAdd) {
        val pending = pendingAdd ?: return@LaunchedEffect
        if (!editState.isSubmitting && editState.submissionToken !== pending.previousSubmission) {
            if (!editState.feedbackIsError || editState.completedCount > 0) {
                input = pending.tags.drop(editState.completedCount).joinToString("\n")
            }
            pendingAdd = null
        }
    }

    HycoModalBottomSheet(
        visible = visible,
        onDismissRequest = onDismiss,
        onDismissFinished = {
            input = ""
            selectedNames = emptySet()
            pendingAdd = null
            pendingDeletePlan = null
        },
        title = "タグを編集 (${tags.size} 件)",
        allowPartialExpand = true
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            stickyHeader { TagEditFeedback(editState) }
            item {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HycoTextField(
                        value = input,
                        onValueChange = { if (enabled) input = it },
                        modifier = Modifier.weight(1f),
                        placeholder = "タグ名（改行で複数入力）",
                        singleLine = false,
                        maxLines = 4
                    )
                    HycoButton(
                        text = "追加",
                        enabled = enabled && input.isNotBlank(),
                        onClick = {
                            val additions = input.lineSequence().map(String::trim).filter(String::isNotEmpty).toList()
                            if (enabled && pendingAdd == null && additions.isNotEmpty()) {
                                pendingAdd = PendingTagAddition(additions, editState.submissionToken)
                                onBatchOperations(additions.map { TagMutationOperation.Add(it) }, "${additions.size} 件のタグを追加しました")
                            }
                        }
                    )
                }
            }
            if (tags.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        HycoText("${selected.size} 件を選択")
                        HycoTextButton(
                            text = if (allSelected) "選択解除" else "全選択",
                            enabled = enabled,
                            onClick = { selectedNames = if (allSelected) emptySet() else names }
                        )
                    }
                    if (selected.isNotEmpty()) {
                        TagBatchActions(
                            selected = selected,
                            canLockTags = canLockTags,
                            enabled = enabled,
                            onRequestBatchDelete = { pendingDeletePlan = it },
                            onBatchOperations = onBatchOperations,
                        )
                    }
                }
            }
            items(tags, key = VideoTag::name) { tag ->
                VideoTagEditRow(
                    tag = tag,
                    selected = tag.name in selectedNames,
                    enabled = enabled,
                    canLockTags = canLockTags,
                    onSelected = {
                        selectedNames = if (it) selectedNames + tag.name else selectedNames - tag.name
                    },
                    onBatchOperations = onBatchOperations
                )
            }
        }
    }

    TagBatchDeleteConfirmDialog(
        plan = pendingDeletePlan,
        confirmEnabled = enabled,
        onDismiss = { pendingDeletePlan = null },
        onConfirm = { plan ->
            pendingDeletePlan = null
            onBatchOperations(
                plan.targetTags.map { TagMutationOperation.Delete(it.name) },
                "${plan.deletableCount} 件のタグを削除しました",
            )
        },
    )
}

private data class PendingTagAddition(val tags: List<String>, val previousSubmission: Any?)

@Composable
private fun TagEditFeedback(state: VideoTagEditState) {
    val message = state.progressText ?: state.feedbackMessage ?: return
    val colors = HycoTheme.colors
    val color = if (state.feedbackIsError) colors.error else colors.onSurface
    HycoText(
        text = message,
        color = color,
        modifier = Modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite }
            .background(colors.surfaceContainer, RoundedCornerShape(8.dp))
            .padding(10.dp)
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TagBatchActions(
    selected: List<VideoTag>,
    canLockTags: Boolean,
    enabled: Boolean,
    onRequestBatchDelete: (BatchTagDeletePlan) -> Unit,
    onBatchOperations: (List<TagMutationOperation>, String) -> Unit
) {
    val deletePlan = buildBatchTagDeletePlan(selected)
    val (locked, unlocked) = selected.partition { it.isLocked }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        HycoTextButton(
            text = "まとめて削除",
            contentColor = HycoTheme.colors.error,
            enabled = enabled && deletePlan.canExecute,
            onClick = { onRequestBatchDelete(deletePlan) }
        )
        if (canLockTags) {
            HycoTextButton(
                text = "まとめてロック",
                enabled = enabled && unlocked.isNotEmpty(),
                onClick = {
                    onBatchOperations(unlocked.map { TagMutationOperation.SetLock(it.name, true) }, "${unlocked.size} 件のタグをロックしました")
                }
            )
            HycoTextButton(
                text = "まとめて解除",
                enabled = enabled && locked.isNotEmpty(),
                onClick = {
                    onBatchOperations(locked.map { TagMutationOperation.SetLock(it.name, false) }, "${locked.size} 件のタグのロックを解除しました")
                }
            )
        }
    }
}

@Composable
private fun VideoTagEditRow(
    tag: VideoTag,
    selected: Boolean,
    enabled: Boolean,
    canLockTags: Boolean,
    onSelected: (Boolean) -> Unit,
    onBatchOperations: (List<TagMutationOperation>, String) -> Unit
) {
    val colors = HycoTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surfaceContainer, RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .toggleable(value = selected, enabled = enabled, role = Role.Checkbox, onValueChange = onSelected)
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(20.dp).border(1.dp, colors.outline, RoundedCornerShape(4.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (selected) {
                    HycoIcon(HycoIcons.Check, contentDescription = null, tint = colors.primary, modifier = Modifier.size(16.dp))
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                HycoText(tag.name)
                if (tag.isLocked) HycoText("ロック中", fontSize = 11.sp, color = colors.onSurfaceVariant)
            }
            if (tag.isNicodicArticleExists) {
                HycoText("百", color = colors.warningAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
        if (canLockTags) {
            val action = if (tag.isLocked) "ロック解除" else "ロック"
            HycoIconButton(
                enabled = enabled,
                onClick = {
                    onBatchOperations(listOf(TagMutationOperation.SetLock(tag.name, !tag.isLocked)), "タグ「${tag.name}」を${action}しました")
                }
            ) {
                HycoIcon(
                    if (tag.isLocked) HycoIcons.LockOpen else HycoIcons.Lock,
                    contentDescription = "タグ「${tag.name}」を$action"
                )
            }
        }
        HycoIconButton(
            enabled = enabled && !tag.isLocked,
            onClick = { onBatchOperations(listOf(TagMutationOperation.Delete(tag.name)), "タグ「${tag.name}」を削除しました") }
        ) {
            HycoIcon(HycoIcons.DeleteOutline, contentDescription = "タグ「${tag.name}」を削除")
        }
    }
}
