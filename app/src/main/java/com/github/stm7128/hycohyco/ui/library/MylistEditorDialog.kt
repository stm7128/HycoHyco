package com.github.stm7128.hycohyco.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.CloudMylist
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoModalBottomSheet
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoSwitch
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextField

private const val MYLIST_NAME_LIMIT = 50

@Composable
internal fun MylistEditorDialog(
    visible: Boolean,
    mylist: CloudMylist?,
    onDismiss: () -> Unit,
    onConfirm: (String, String, Boolean) -> Unit
) {
    var name by remember(visible, mylist) { mutableStateOf(mylist?.name.orEmpty()) }
    var description by remember(visible, mylist) { mutableStateOf(mylist?.description.orEmpty()) }
    var isPublic by remember(visible, mylist) { mutableStateOf(mylist?.isPublic ?: false) }
    val trimmedName = name.trim()
    val isNameTooLong = trimmedName.length > MYLIST_NAME_LIMIT

    HycoModalBottomSheet(
        visible = visible,
        onDismissRequest = onDismiss,
        title = if (mylist == null) "新しいマイリストを作成" else "マイリストを編集"
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            HycoTextField(value = name, onValueChange = { name = it }, label = "名前", isError = isNameTooLong)
            if (isNameTooLong) HycoText("名前は ${MYLIST_NAME_LIMIT}文字以内で入力してください", color = HycoTheme.colors.error)
            HycoTextField(
                value = description,
                onValueChange = { description = it },
                label = "説明",
                singleLine = false,
                maxLines = 5
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                HycoText(if (isPublic) "公開する" else "非公開")
                HycoSwitch(checked = isPublic, onCheckedChange = { isPublic = it })
            }
            HycoButton(
                text = if (mylist == null) "作成" else "保存",
                onClick = { onConfirm(trimmedName, description, isPublic) },
                enabled = trimmedName.isNotEmpty() && !isNameTooLong,
                modifier = Modifier.align(Alignment.End)
            )
        }
    }
}
