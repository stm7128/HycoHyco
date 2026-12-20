package com.github.stm7128.hycohyco.ui.settings

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIconButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoSurface
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextField
import com.github.stm7128.hycohyco.ui.designsystem.components.hycoPreferenceSegmentSurface
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/**
 * NG ワード・NG ユーザー ID の編集ブロック（タグ一覧・追加・削除）。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NgTagEditorBlock(
    title: String,
    placeholder: String,
    emptyLabel: String,
    inputValue: String,
    onInputValueChange: (String) -> Unit,
    onSubmit: () -> Unit,
    tags: List<String>,
    onRemoveTag: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = HycoTheme.colors

    Column(
        modifier = modifier
            .fillMaxWidth()
            .hycoPreferenceSegmentSurface()
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        HycoText(
            text = title,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.onSurface,
        )
        Spacer(modifier = Modifier.height(8.dp))

        HycoTextField(
            value = inputValue,
            onValueChange = onInputValueChange,
            placeholder = placeholder,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onSubmit() }),
            trailingIcon = {
                HycoIconButton(
                    onClick = onSubmit,
                    enabled = inputValue.isNotBlank(),
                    modifier = Modifier.size(28.dp),
                ) {
                    HycoIcon(
                        imageVector = HycoIcons.Add,
                        contentDescription = "追加",
                        tint = if (inputValue.isNotBlank()) colors.primary else colors.onSurfaceVariant.copy(alpha = 0.4f),
                    )
                }
            },
        )

        Spacer(modifier = Modifier.height(10.dp))

        if (tags.isEmpty()) {
            HycoText(
                text = emptyLabel,
                fontSize = 12.sp,
                color = colors.onSurfaceVariant,
            )
        } else {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                tags.forEach { tag ->
                    HycoSurface(
                        shape = RoundedCornerShape(16.dp),
                        color = colors.surface,
                        modifier = Modifier.clickable { onRemoveTag(tag) },
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 10.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            HycoText(
                                text = tag,
                                fontSize = 12.sp,
                                color = colors.onSurface,
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            HycoIcon(
                                imageVector = HycoIcons.Close,
                                contentDescription = "$tag を削除",
                                tint = colors.onSurfaceVariant,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
