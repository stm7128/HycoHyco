package com.github.stm7128.hycohyco.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.domain.model.CommentListFilterOption
import com.github.stm7128.hycohyco.domain.model.CommentSortOrder
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIconButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextButton
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

@Composable
internal fun CommentListFilterBar(
    option: CommentListFilterOption,
    searchText: TextFieldState,
    isSearchExpanded: Boolean,
    onOptionChange: (CommentListFilterOption) -> Unit,
    textColor: Color,
    secondaryColor: Color,
    hasOwnerComments: Boolean = false,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            CommentSortOrder.entries.forEach { order ->
                val selected = option.sortOrder == order
                CommentFilterChip(
                    label = order.label,
                    selected = selected,
                    textColor = textColor,
                    secondaryColor = secondaryColor,
                    modifier = Modifier.selectable(selected, role = Role.RadioButton) {
                        onOptionChange(option.copy(sortOrder = order))
                    }
                )
            }
            CommentFilterChip(
                label = "自コメ",
                selected = option.onlyMyComments,
                textColor = textColor,
                secondaryColor = secondaryColor,
                modifier = Modifier.toggleable(option.onlyMyComments, role = Role.Checkbox) { checked ->
                    onOptionChange(
                        option.copy(
                            onlyMyComments = checked,
                            onlyOwnerComments = if (checked) false else option.onlyOwnerComments,
                        )
                    )
                }
            )
            if (hasOwnerComments) {
                CommentFilterChip(
                    label = "投稿者",
                    selected = option.onlyOwnerComments,
                    textColor = textColor,
                    secondaryColor = secondaryColor,
                    modifier = Modifier.toggleable(option.onlyOwnerComments, role = Role.Checkbox) { checked ->
                        onOptionChange(
                            option.copy(
                                onlyOwnerComments = checked,
                                onlyMyComments = if (checked) false else option.onlyMyComments,
                            )
                        )
                    }
                )
            }
        }
        AnimatedVisibility(isSearchExpanded || searchText.text.isNotEmpty()) {
            CommentSearchField(searchText, textColor, secondaryColor)
        }
    }
}

@Composable
private fun CommentFilterChip(label: String, selected: Boolean, textColor: Color, secondaryColor: Color, modifier: Modifier) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier = Modifier.clip(shape)
            .background(if (selected) textColor.copy(alpha = 0.16f) else Color.Transparent)
            .border(1.dp, secondaryColor.copy(alpha = if (selected) 0.7f else 0.4f), shape)
            .then(modifier)
            .heightIn(min = 34.dp)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        HycoText(label, color = textColor, fontSize = 12.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
    }
}

@Composable
private fun CommentSearchField(state: TextFieldState, textColor: Color, secondaryColor: Color) {
    val focus = LocalFocusManager.current
    BasicTextField(
        state = state,
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "コメント本文を検索" },
        lineLimits = TextFieldLineLimits.SingleLine,
        textStyle = TextStyle(color = textColor, fontSize = 14.sp),
        cursorBrush = SolidColor(textColor),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        onKeyboardAction = { focus.clearFocus() },
        decorator = { input ->
            Row(
                modifier = Modifier.fillMaxWidth()
                    .border(1.dp, secondaryColor.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                    .heightIn(min = 40.dp)
                    .padding(horizontal = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                HycoIcon(HycoIcons.Search, contentDescription = null, tint = secondaryColor, modifier = Modifier.size(18.dp))
                Box(Modifier.weight(1f)) {
                    if (state.text.isEmpty()) HycoText("コメント本文を検索", color = secondaryColor, fontSize = 14.sp)
                    input()
                }
                if (state.text.isNotEmpty()) {
                    HycoIconButton(onClick = { state.edit { replace(0, length, "") } }, modifier = Modifier.size(32.dp)) {
                        HycoIcon(HycoIcons.Clear, contentDescription = "検索語をクリア", tint = textColor, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    )
}

@Composable
internal fun CommentListEmptyResult(textColor: Color, onReset: () -> Unit) {
    Column(Modifier.padding(top = 8.dp)) {
        HycoText("条件に一致するコメントがありません", color = textColor, fontSize = 13.sp)
        HycoTextButton(onClick = onReset) { HycoText("条件をリセット", color = textColor) }
    }
}
