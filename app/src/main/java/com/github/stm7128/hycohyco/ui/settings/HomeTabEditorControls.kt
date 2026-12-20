package com.github.stm7128.hycohyco.ui.settings

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.HomeMode
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoCard
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIconButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoProgressIndicator
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoSwitch
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextButton
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons
import kotlinx.coroutines.CancellationException

/**
 * 長押し不要で縦方向のタッチスロップ超過から即座に開始する専用ドラッグハンドル。
 */
@Composable
internal fun HomeTabDragHandle(
    mode: HomeMode,
    dragEnabled: Boolean,
    onDragStart: (HomeMode) -> Unit,
    onDragDelta: (Float) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
) {
    val latestOnDragStart by rememberUpdatedState(onDragStart)
    val latestOnDragDelta by rememberUpdatedState(onDragDelta)
    val latestOnDragEnd by rememberUpdatedState(onDragEnd)
    val latestOnDragCancel by rememberUpdatedState(onDragCancel)
    val colors = HycoTheme.colors

    Box(
        modifier = Modifier
            .sizeIn(minWidth = 44.dp, minHeight = 44.dp)
            .semantics { contentDescription = "${mode.title}の並び替えハンドル" }
            .pointerInput(mode, dragEnabled) {
                if (!dragEnabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var started = false
                    try {
                        val drag = awaitVerticalTouchSlopOrCancellation(down.id) { change, overSlop ->
                            change.consume()
                            started = true
                            latestOnDragStart(mode)
                            latestOnDragDelta(overSlop)
                        }
                        if (drag != null) {
                            if (!started) {
                                started = true
                                latestOnDragStart(mode)
                            }
                            val finished = verticalDrag(drag.id) { change ->
                                val dy = change.positionChange().y
                                change.consume()
                                if (dy != 0f) {
                                    latestOnDragDelta(dy)
                                }
                            }
                            if (finished) {
                                latestOnDragEnd()
                            } else {
                                latestOnDragCancel()
                            }
                        } else if (started) {
                            latestOnDragCancel()
                        }
                    } catch (ce: CancellationException) {
                        if (started) {
                            latestOnDragCancel()
                        }
                        throw ce
                    }
                }
            }
            .testTag(HomeTabEditorTags.dragHandle(mode)),
        contentAlignment = Alignment.Center,
    ) {
        HycoIcon(
            imageVector = HycoIcons.DragHandle,
            contentDescription = null,
            tint = if (dragEnabled) colors.onSurfaceVariant else colors.onSurfaceVariant.copy(alpha = 0.35f),
            modifier = Modifier.size(22.dp),
        )
    }
}

/**
 * 上へ・下へ移動ボタンと表示切替スイッチの操作群。
 */
@Composable
internal fun HomeTabRowControls(
    mode: HomeMode,
    isVisible: Boolean,
    canHide: Boolean,
    canEdit: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onVisibilityChange: (Boolean) -> Unit,
) {
    val colors = HycoTheme.colors
    val upEnabled = canEdit && canMoveUp
    val downEnabled = canEdit && canMoveDown
    val switchEnabled = canEdit && (!isVisible || canHide)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        HycoIconButton(
            onClick = onMoveUp,
            enabled = upEnabled,
            modifier = Modifier
                .size(36.dp)
                .testTag(HomeTabEditorTags.moveUp(mode)),
        ) {
            HycoIcon(
                imageVector = HycoIcons.KeyboardArrowUp,
                contentDescription = "${mode.title}を上へ",
                tint = if (upEnabled) colors.onSurface else colors.onSurfaceVariant.copy(alpha = 0.35f),
                modifier = Modifier.size(20.dp),
            )
        }
        HycoIconButton(
            onClick = onMoveDown,
            enabled = downEnabled,
            modifier = Modifier
                .size(36.dp)
                .testTag(HomeTabEditorTags.moveDown(mode)),
        ) {
            HycoIcon(
                imageVector = HycoIcons.KeyboardArrowDown,
                contentDescription = "${mode.title}を下へ",
                tint = if (downEnabled) colors.onSurface else colors.onSurfaceVariant.copy(alpha = 0.35f),
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(modifier = Modifier.width(4.dp))
        HycoSwitch(
            checked = isVisible,
            onCheckedChange = if (switchEnabled) onVisibilityChange else null,
            enabled = switchEnabled,
            modifier = Modifier
                .semantics {
                    contentDescription = "${mode.title}の表示切り替え"
                    stateDescription = when {
                        !isVisible -> "非表示"
                        !canHide -> "表示中（最後の1件のため非表示にできません）"
                        else -> "表示中"
                    }
                }
                .testTag(HomeTabEditorTags.visibilitySwitch(mode)),
        )
    }
}

/** 初期設定読込中・読込失敗時の状態表示カード。 */
@Composable
internal fun HomeTabEditorLoadStatusBlock(
    isLoading: Boolean,
    loadError: String?,
    onReload: () -> Unit,
) {
    if (isLoading) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(160.dp),
            contentAlignment = Alignment.Center,
        ) {
            HycoProgressIndicator()
        }
    } else if (loadError != null) {
        HycoCard(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                HycoText(
                    text = loadError,
                    style = HycoTheme.typography.bodyMedium,
                    color = HycoTheme.colors.error,
                )
                HycoButton(
                    text = "再読み込み",
                    onClick = onReload,
                    modifier = Modifier.testTag(HomeTabEditorTags.RELOAD_BUTTON),
                )
            }
        }
    }
}

/** 保存失敗エラー案内とシート下部の初期化・キャンセル・保存操作行。 */
@Composable
internal fun HomeTabEditorFooter(
    uiState: HomeTabEditorUiState,
    canOperateRows: Boolean,
    isAllowDismiss: Boolean,
    onReload: () -> Unit,
    onResetToDefault: () -> Unit,
    onDismissRequest: () -> Unit,
    onSave: () -> Unit,
) {
    val colors = HycoTheme.colors
    if (uiState.saveError != null) {
        HycoCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HycoText(
                    text = uiState.saveError,
                    style = HycoTheme.typography.bodySmall,
                    color = colors.error,
                    modifier = Modifier.weight(1f),
                )
                if (uiState.isConflictError) {
                    Spacer(modifier = Modifier.width(8.dp))
                    HycoTextButton(
                        text = "最新を再読込",
                        onClick = onReload,
                        modifier = Modifier.testTag(HomeTabEditorTags.RELOAD_BUTTON),
                    )
                }
            }
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HycoTextButton(
            text = "初期状態に戻す",
            onClick = onResetToDefault,
            enabled = canOperateRows && uiState.canReset,
            modifier = Modifier.testTag(HomeTabEditorTags.RESET_BUTTON),
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            HycoTextButton(
                text = "キャンセル",
                onClick = onDismissRequest,
                enabled = isAllowDismiss,
                modifier = Modifier.testTag(HomeTabEditorTags.CANCEL_BUTTON),
            )
            HycoButton(
                text = if (uiState.isSaving) "保存中…" else "保存",
                onClick = onSave,
                enabled = canOperateRows && uiState.canSave,
                modifier = Modifier.testTag(HomeTabEditorTags.SAVE_BUTTON),
            )
        }
    }
}
