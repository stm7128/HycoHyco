package com.github.stm7128.hycohyco.ui.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text as MaterialText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import top.yukonga.miuix.kmp.basic.Text as MiuixText

/**
 * 部分展開対応シートのドラッグ可能ヘッダー（ハンドルバー ＋ 任意タイトル行）。
 */
@Composable
internal fun TwoStageSheetHeader(
    title: String?,
    startAction: (@Composable () -> Unit)?,
    endAction: (@Composable () -> Unit)?,
    isMiuix: Boolean,
    dragHandleColor: Color,
    titleColor: Color,
    onDragDelta: (Float) -> Unit,
    onDragStopped: (Float) -> Unit,
    onHandleTap: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .draggable(
                orientation = Orientation.Vertical,
                state = rememberDraggableState { delta -> onDragDelta(delta) },
                onDragStopped = { velocity -> onDragStopped(velocity) }
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                    onClickLabel = "シートの高さを切り替え",
                    onClick = onHandleTap
                ),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .width(36.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(50))
                    .background(dragHandleColor)
            )
        }
        if (title != null || startAction != null || endAction != null) {
            SheetTitleBarRow(
                title = title,
                startAction = startAction,
                endAction = endAction,
                isMiuix = isMiuix,
                textColor = titleColor,
                modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp)
            )
        }
    }
}

/**
 * ボトムシート上部の共通タイトルバー（左アクション・中央タイトル・右アクション）。
 */
@Composable
internal fun SheetTitleBarRow(
    title: String?,
    startAction: (@Composable () -> Unit)?,
    endAction: (@Composable () -> Unit)?,
    isMiuix: Boolean,
    textColor: Color,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.fillMaxWidth()) {
        Box(modifier = Modifier.align(Alignment.CenterStart)) {
            startAction?.invoke()
        }
        if (title != null) {
            val titleModifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 48.dp)
            val titleStyle = HycoTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
            if (isMiuix) {
                MiuixText(
                    text = title,
                    style = titleStyle,
                    color = textColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = titleModifier
                )
            } else {
                MaterialText(
                    text = title,
                    style = titleStyle,
                    color = textColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = titleModifier
                )
            }
        }
        Box(modifier = Modifier.align(Alignment.CenterEnd)) {
            endAction?.invoke()
        }
    }
}
