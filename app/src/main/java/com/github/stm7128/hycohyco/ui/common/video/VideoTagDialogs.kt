package com.github.stm7128.hycohyco.ui.common.video

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.domain.model.VideoTag
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoAlertDialog
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextField

/**
 * 動画タグ長押し時のアクションメニューダイアログ
 */
@Composable
internal fun VideoTagActionDialog(
    visible: Boolean,
    tag: VideoTag,
    isEditable: Boolean,
    onDismiss: () -> Unit,
    onDismissFinished: () -> Unit = {},
    onSearchTag: () -> Unit,
    onOpenNicodic: () -> Unit,
    onRequestDelete: () -> Unit
) {
    val colors = HycoTheme.colors
    var confirmDelete by remember(tag.name) { mutableStateOf(false) }

    LaunchedEffect(visible) {
        if (!visible) confirmDelete = false
    }

    HycoAlertDialog(
        visible = visible,
        onDismissRequest = onDismiss,
        onDismissFinished = onDismissFinished,
        title = if (confirmDelete) "タグの削除" else tag.name,
        confirmText = if (confirmDelete) "削除" else "閉じる",
        isDestructive = confirmDelete,
        onConfirm = {
            if (confirmDelete) {
                onDismiss()
                onRequestDelete()
            } else {
                onDismiss()
            }
        },
        dismissText = if (confirmDelete) "戻る" else null,
        onDismiss = if (confirmDelete) { { confirmDelete = false } } else null,
        bodyContent = {
            if (confirmDelete) {
                Text(
                    text = "タグ「${tag.name}」をこの動画から削除しますか？",
                    fontSize = 14.sp,
                    color = colors.onSurface
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = buildString {
                            append(if (tag.isLocked) "ロックされたタグ" else "一般タグ")
                            if (tag.isNicodicArticleExists) append("・大百科記事あり")
                        },
                        fontSize = 12.sp,
                        color = colors.onSurfaceVariant
                    )
                    if (!tag.nicodicSummary.isNullOrBlank()) {
                        Text(
                            text = tag.nicodicSummary,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            color = colors.onSurfaceVariant,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    TagDialogActionItem(
                        icon = { Icon(Icons.Default.Search, contentDescription = null, tint = colors.primary, modifier = Modifier.size(18.dp)) },
                        label = "このタグで検索する",
                        labelColor = colors.onSurface,
                        onClick = {
                            onDismiss()
                            onSearchTag()
                        }
                    )
                    TagDialogActionItem(
                        icon = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, tint = colors.primary, modifier = Modifier.size(18.dp)) },
                        label = if (tag.isNicodicArticleExists) {
                            "ニコニコ大百科の記事を開く"
                        } else {
                            "ニコニコ大百科で調べる"
                        },
                        labelColor = colors.onSurface,
                        onClick = {
                            onDismiss()
                            onOpenNicodic()
                        }
                    )
                    if (isEditable && !tag.isLocked) {
                        TagDialogActionItem(
                            icon = { Icon(Icons.Default.DeleteOutline, contentDescription = null, tint = colors.error, modifier = Modifier.size(18.dp)) },
                            label = "このタグを削除する",
                            labelColor = colors.error,
                            onClick = { confirmDelete = true }
                        )
                    }
                }
            }
        }
    )
}

@Composable
private fun TagDialogActionItem(
    icon: @Composable () -> Unit,
    label: String,
    labelColor: Color,
    onClick: () -> Unit
) {
    HycoTextButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        contentColor = labelColor
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            icon()
            Spacer(modifier = Modifier.width(10.dp))
            Text(text = label, color = labelColor, fontSize = 14.sp)
        }
    }
}

/**
 * 新規タグ追加ダイアログ
 */
@Composable
internal fun AddVideoTagDialog(
    visible: Boolean,
    onDismiss: () -> Unit,
    onConfirmAdd: (String) -> Unit
) {
    val colors = HycoTheme.colors
    var tagInput by remember { mutableStateOf("") }
    val trimmed = tagInput.trim()

    LaunchedEffect(visible) {
        if (!visible) tagInput = ""
    }

    HycoAlertDialog(
        visible = visible,
        onDismissRequest = onDismiss,
        title = "タグを追加",
        confirmText = "追加",
        confirmEnabled = trimmed.isNotEmpty(),
        onConfirm = {
            if (trimmed.isNotEmpty()) {
                onConfirmAdd(trimmed)
                onDismiss()
            }
        },
        dismissText = "キャンセル",
        onDismiss = onDismiss,
        bodyContent = {
            Column {
                HycoTextField(
                    value = tagInput,
                    onValueChange = { tagInput = it },
                    placeholder = "追加するタグ名を入力",
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (trimmed.isNotEmpty()) {
                                onConfirmAdd(trimmed)
                                onDismiss()
                            }
                        }
                    )
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "※ 1件ずつ追加してください（既存のロックや上限数を超える場合は登録できません）。",
                    fontSize = 11.sp,
                    color = colors.onSurfaceVariant
                )
            }
        }
    )
}
