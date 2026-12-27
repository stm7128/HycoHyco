package com.github.stm7128.hycohyco.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.domain.model.MAX_WATCHED_TAGS
import com.github.stm7128.hycohyco.domain.model.MAX_WATCHED_TAG_LENGTH
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoCard
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIconButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoModalBottomSheet
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextField
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/**
 * タグウォッチの追加・上下並び替え・削除を行う管理ボトムシート（常駐 `visible` 契約）。
 */
@Composable
internal fun HomeTagWatchManageSheet(
    visible: Boolean,
    watchedTags: List<String>,
    feedbackMessage: String?,
    onDismissRequest: () -> Unit,
    onAddTag: (String) -> Unit,
    onRemoveTag: (String) -> Unit,
    onMoveTag: (Int, Int) -> Unit,
    onClearFeedback: () -> Unit,
) {
    val colors = HycoTheme.colors
    var inputText by remember { mutableStateOf("") }

    LaunchedEffect(visible) {
        if (!visible) {
            inputText = ""
            onClearFeedback()
        }
    }

    val submit: () -> Unit = {
        val trimmed = inputText.trim()
        if (trimmed.isNotEmpty()) {
            onAddTag(trimmed)
            inputText = ""
        }
    }

    HycoModalBottomSheet(
        visible = visible,
        title = "タグウォッチの管理 (${watchedTags.size} / $MAX_WATCHED_TAGS)",
        allowPartialExpand = true,
        onDismissRequest = onDismissRequest,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HycoTextField(
                    value = inputText,
                    onValueChange = { if (it.length <= MAX_WATCHED_TAG_LENGTH) inputText = it },
                    placeholder = "追加するタグ名を入力",
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    modifier = Modifier.weight(1f),
                )
                HycoButton(
                    text = "追加",
                    onClick = submit,
                    enabled = inputText.isNotBlank() && watchedTags.size < MAX_WATCHED_TAGS,
                )
            }

            if (!feedbackMessage.isNullOrBlank()) {
                HycoText(
                    text = feedbackMessage,
                    fontSize = 12.sp,
                    color = colors.primary,
                )
            }

            if (watchedTags.isEmpty()) {
                HycoText(
                    text = "まだタグが登録されていません。上の入力欄や動画詳細のタグメニューから追加できます。",
                    fontSize = 13.sp,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 16.dp),
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(vertical = 4.dp),
                ) {
                    itemsIndexed(watchedTags, key = { _, tag -> tag }) { index, tag ->
                        HycoCard(
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                HycoText(
                                    text = tag,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = colors.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                HycoIconButton(
                                    onClick = { onMoveTag(index, index - 1) },
                                    enabled = index > 0,
                                    modifier = Modifier.size(36.dp),
                                ) {
                                    HycoIcon(HycoIcons.KeyboardArrowUp, "上へ移動", modifier = Modifier.size(20.dp))
                                }
                                HycoIconButton(
                                    onClick = { onMoveTag(index, index + 1) },
                                    enabled = index < watchedTags.lastIndex,
                                    modifier = Modifier.size(36.dp),
                                ) {
                                    HycoIcon(HycoIcons.KeyboardArrowDown, "下へ移動", modifier = Modifier.size(20.dp))
                                }
                                HycoIconButton(
                                    onClick = { onRemoveTag(tag) },
                                    modifier = Modifier.size(36.dp),
                                ) {
                                    HycoIcon(
                                        HycoIcons.DeleteOutline,
                                        "削除",
                                        tint = colors.error,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
        }
    }
}
