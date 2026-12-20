package com.github.stm7128.hycohyco.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.testTag as semanticsTestTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.github.stm7128.hycohyco.domain.model.HomeMode
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoSurface
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/**
 * `LazyColumn` の親コンテナ上で独立描画するドラッグ対象オーバーレイカード。
 *
 * 元の行が画面外へ破棄されても表示を維持し、操作不能な複製ボタンや二重の
 * アクセシビリティ要素を生成しない。
 */
@Composable
internal fun HomeTabDraggedOverlayCard(
    mode: HomeMode,
    positionIndex: Int,
    totalCount: Int,
    isVisible: Boolean,
    canHide: Boolean,
    isEffectiveStartup: Boolean,
    isOriginalStartupHidden: Boolean,
    overlayTopY: Float,
    slotHeightPx: Float,
    modifier: Modifier = Modifier,
) {
    val colors = HycoTheme.colors
    val heightDp = with(LocalDensity.current) { slotHeightPx.toDp() }.coerceAtLeast(56.dp)

    HycoSurface(
        modifier = modifier
            .fillMaxWidth()
            .height(heightDp)
            .zIndex(1f)
            .graphicsLayer {
                translationY = overlayTopY
                scaleX = 1.02f
                scaleY = 1.02f
            }
            .clearAndSetSemantics { semanticsTestTag = HomeTabEditorTags.DRAG_OVERLAY },
        shape = RoundedCornerShape(12.dp),
        color = colors.surfaceContainer,
        contentColor = colors.onSurface,
        border = BorderStroke(2.dp, colors.primary),
        shadowElevation = 6.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.sizeIn(minWidth = 44.dp, minHeight = 44.dp),
                contentAlignment = Alignment.Center,
            ) {
                HycoIcon(
                    imageVector = HycoIcons.DragHandle,
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            TabTitleAndStatusColumn(
                mode = mode,
                positionIndex = positionIndex,
                totalCount = totalCount,
                isVisible = isVisible,
                canHide = canHide,
                isEffectiveStartup = isEffectiveStartup,
                isOriginalStartupHidden = isOriginalStartupHidden,
                modifier = Modifier.weight(1f),
            )
        }
    }
}
