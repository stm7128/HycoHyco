package com.github.stm7128.hycohyco.ui.player

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoProgressIndicator
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextField
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIconButton
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/**
 * コメント投稿シート下部のテキスト入力欄および送信ボタンバー
 */
@Composable
internal fun CommentInputBar(
    text: String,
    isSubmitting: Boolean,
    onTextChange: (String) -> Unit,
    onSend: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val canSend = text.isNotBlank() && !isSubmitting
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        HycoTextField(
            value = text,
            onValueChange = onTextChange,
            placeholder = "コメントを入力...",
            modifier = Modifier.weight(1f),
            singleLine = true
        )
        Spacer(modifier = Modifier.width(8.dp))
        HycoIconButton(onClick = onSend, enabled = canSend) {
            if (isSubmitting) {
                HycoProgressIndicator(
                    modifier = Modifier.size(24.dp),
                    strokeWidth = 2.dp
                )
            } else {
                HycoIcon(
                    imageVector = HycoIcons.Send,
                    contentDescription = "送信",
                    tint = if (text.isNotBlank()) {
                        HycoTheme.colors.primary
                    } else {
                        HycoTheme.colors.onSurfaceVariant.copy(alpha = 0.38f)
                    }
                )
            }
        }
    }
}
