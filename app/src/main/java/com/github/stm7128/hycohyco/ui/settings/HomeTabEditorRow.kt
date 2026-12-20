package com.github.stm7128.hycohyco.ui.settings

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.testTag as semanticsTestTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.HomeMode
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoSurface
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText

internal object HomeTabEditorTags {
    const val SHEET_CONTENT = "home_tab_editor_sheet"
    const val LIST = "home_tab_editor_list"
    const val DRAG_OVERLAY = "home_tab_editor_drag_overlay"
    const val STARTUP_NOTICE = "home_tab_editor_startup_notice"
    const val RESET_BUTTON = "home_tab_editor_reset_button"
    const val CANCEL_BUTTON = "home_tab_editor_cancel_button"
    const val SAVE_BUTTON = "home_tab_editor_save_button"
    const val RELOAD_BUTTON = "home_tab_editor_reload_button"
    const val ANNOUNCEMENT = "home_tab_editor_announcement"

    fun row(mode: HomeMode): String = "home_tab_editor_row_${mode.name}"
    fun dragHandle(mode: HomeMode): String = "home_tab_editor_drag_${mode.name}"
    fun moveUp(mode: HomeMode): String = "home_tab_editor_up_${mode.name}"
    fun moveDown(mode: HomeMode): String = "home_tab_editor_down_${mode.name}"
    fun visibilitySwitch(mode: HomeMode): String = "home_tab_editor_switch_${mode.name}"
}

/**
 * ホームタブ編集シート内の1タブ行コンポーザブル。
 *
 * ドラッグ中は元のスロットに同一高さのプレースホルダーだけを残し、
 * 移動表示は親コンテナ上の [HomeTabDraggedOverlayCard] が独立描画する。
 */
@Composable
internal fun HomeTabEditorRow(
    mode: HomeMode,
    positionIndex: Int,
    totalCount: Int,
    isVisible: Boolean,
    canHide: Boolean,
    isEffectiveStartup: Boolean,
    isOriginalStartupHidden: Boolean,
    canEdit: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    isDraggedPlaceholder: Boolean,
    draggedSlotHeightPx: Float,
    previewDisplacementY: Float,
    dragEnabled: Boolean,
    handleBoundsRegistry: HomeTabHandleBoundsRegistry,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onVisibilityChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = HycoTheme.colors
    val density = LocalDensity.current

    if (isDraggedPlaceholder) {
        val placeholderHeight = with(density) { draggedSlotHeightPx.toDp() }.coerceAtLeast(56.dp)
        HycoSurface(
            modifier = modifier
                .fillMaxWidth()
                .height(placeholderHeight)
                .clearAndSetSemantics { semanticsTestTag = HomeTabEditorTags.row(mode) },
            shape = RoundedCornerShape(12.dp),
            color = colors.surface.copy(alpha = 0.5f),
            contentColor = colors.onSurfaceVariant,
            border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.45f)),
            shadowElevation = 0.dp,
        ) {
            Box(modifier = Modifier.fillMaxWidth())
        }
        return
    }

    val animatedPreviewY by animateFloatAsState(
        targetValue = previewDisplacementY,
        label = "homeTabPreviewOffset",
    )
    val containerColor = if (!isVisible) colors.surface else colors.surfaceContainer
    val border = when {
        isEffectiveStartup -> BorderStroke(1.5.dp, colors.primary.copy(alpha = 0.65f))
        !isVisible -> BorderStroke(1.dp, colors.outline)
        else -> null
    }

    HycoSurface(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer { translationY = animatedPreviewY }
            .testTag(HomeTabEditorTags.row(mode)),
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
        contentColor = colors.onSurface,
        border = border,
        shadowElevation = 0.dp,
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
        ) {
            val fontScale = density.fontScale
            val useStackedActions = maxWidth < 340.dp || fontScale >= 1.3f

            val handleBlock: @Composable () -> Unit = {
                HomeTabDragHandle(
                    mode = mode,
                    dragEnabled = dragEnabled,
                    handleBoundsRegistry = handleBoundsRegistry,
                )
            }
            val titleBlock: @Composable (Modifier) -> Unit = { colModifier ->
                TabTitleAndStatusColumn(
                    mode = mode,
                    positionIndex = positionIndex,
                    totalCount = totalCount,
                    isVisible = isVisible,
                    canHide = canHide,
                    isEffectiveStartup = isEffectiveStartup,
                    isOriginalStartupHidden = isOriginalStartupHidden,
                    modifier = colModifier,
                )
            }
            val controlsBlock: @Composable () -> Unit = {
                HomeTabRowControls(
                    mode = mode,
                    isVisible = isVisible,
                    canHide = canHide,
                    canEdit = canEdit,
                    canMoveUp = canMoveUp,
                    canMoveDown = canMoveDown,
                    onMoveUp = onMoveUp,
                    onMoveDown = onMoveDown,
                    onVisibilityChange = onVisibilityChange,
                )
            }

            if (useStackedActions) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        handleBlock()
                        Spacer(modifier = Modifier.width(4.dp))
                        titleBlock(Modifier.weight(1f))
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        controlsBlock()
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    handleBlock()
                    Spacer(modifier = Modifier.width(4.dp))
                    titleBlock(Modifier.weight(1f))
                    Spacer(modifier = Modifier.width(4.dp))
                    controlsBlock()
                }
            }
        }
    }
}

@Composable
internal fun TabTitleAndStatusColumn(
    mode: HomeMode,
    positionIndex: Int,
    totalCount: Int,
    isVisible: Boolean,
    canHide: Boolean,
    isEffectiveStartup: Boolean,
    isOriginalStartupHidden: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = HycoTheme.colors
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        HycoText(
            text = mode.title,
            style = HycoTheme.typography.bodyLarge,
            fontWeight = if (isEffectiveStartup) FontWeight.Bold else FontWeight.Medium,
            color = if (isVisible) colors.onSurface else colors.onSurfaceVariant,
        )
        val statusText = buildString {
            append("${positionIndex + 1}/$totalCount")
            when {
                isEffectiveStartup -> append(" ・ 起動タブ")
                isOriginalStartupHidden -> append(" ・ 元の起動タブ（非表示）")
                !isVisible -> append(" ・ 非表示")
                !canHide -> append(" ・ 最後の1件は非表示不可")
            }
        }
        HycoText(
            text = statusText,
            style = HycoTheme.typography.bodySmall,
            color = if (isEffectiveStartup) colors.primary else colors.onSurfaceVariant,
        )
    }
}
