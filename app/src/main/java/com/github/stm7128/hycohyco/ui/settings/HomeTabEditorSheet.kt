package com.github.stm7128.hycohyco.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.stm7128.hycohyco.domain.model.HomeMode
import com.github.stm7128.hycohyco.domain.model.HomeTabLayout
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoCard
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoModalBottomSheet
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText

private val ROW_ITEM_SPACING = 8.dp

/**
 * [HomeTabEditorViewModel] に接続するホームタブ編集オーバーレイ。
 */
@Composable
fun HomeTabEditorOverlay(
    viewModel: HomeTabEditorViewModel,
    overlayTag: Any? = null,
    headerNote: String? = null,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    HomeTabEditorSheet(
        uiState = uiState,
        onDismissRequest = viewModel::requestDismiss,
        onReload = viewModel::reload,
        onMoveMode = viewModel::moveMode,
        onMoveUp = viewModel::moveUp,
        onMoveDown = viewModel::moveDown,
        onSetModeVisible = viewModel::setModeVisible,
        onResetToDefault = viewModel::resetToDefault,
        onSave = viewModel::save,
        overlayTag = overlayTag,
        headerNote = headerNote,
    )
}

/**
 * ホーム上部タブの並び順・表示/非表示を編集するモーダルボトムシート。
 *
 * シート内では下書きとして編集し、保存押下時のみ永続化する。
 */
@Composable
fun HomeTabEditorSheet(
    uiState: HomeTabEditorUiState,
    onDismissRequest: () -> Unit,
    onReload: () -> Unit,
    onMoveMode: (HomeMode, Int) -> Unit,
    onMoveUp: (HomeMode) -> Unit,
    onMoveDown: (HomeMode) -> Unit,
    onSetModeVisible: (HomeMode, Boolean) -> Unit,
    onResetToDefault: () -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
    overlayTag: Any? = null,
    headerNote: String? = null,
    listState: LazyListState = rememberLazyListState(),
) {
    val dragState = remember { HomeTabDragState() }
    val handleBoundsRegistry = remember { HomeTabHandleBoundsRegistry() }
    val density = LocalDensity.current
    val itemSpacingPx = with(density) { ROW_ITEM_SPACING.toPx() }
    var containerHeightPx by remember { mutableFloatStateOf(0f) }

    // 閉鎖・編集不可遷移・コンポジション破棄時にドラッグ・自動スクロール状態を必ず解除する
    DisposableEffect(uiState.isVisible) {
        if (!uiState.isVisible) {
            dragState.cancelDrag()
            handleBoundsRegistry.clear()
        }
        onDispose {
            dragState.cancelDrag()
            handleBoundsRegistry.clear()
        }
    }
    LaunchedEffect(uiState.canEdit) {
        if (!uiState.canEdit) {
            dragState.cancelDrag()
        }
    }

    HomeTabAutoScrollEffect(
        dragState = dragState,
        lazyListState = listState,
        containerHeightPx = containerHeightPx,
    )

    val isAllowDismiss = !dragState.isDragging && !uiState.isSaving

    HycoModalBottomSheet(
        visible = uiState.isVisible,
        onDismissRequest = { if (isAllowDismiss) onDismissRequest() },
        modifier = modifier,
        title = "ホームのタブを編集",
        allowDismiss = isAllowDismiss,
        overlayTag = overlayTag,
    ) {
        BackHandler(enabled = uiState.isVisible && dragState.isDragging) {
            dragState.cancelDrag()
        }

        val colors = HycoTheme.colors
        val canOperateRows = uiState.canEdit && !dragState.isDragging

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp)
                .testTag(HomeTabEditorTags.SHEET_CONTENT),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            uiState.accessibilityAnnouncement?.let { message ->
                Box(
                    modifier = Modifier
                        .size(1.dp)
                        .semantics {
                            liveRegion = LiveRegionMode.Polite
                            contentDescription = message
                        }
                        .testTag(HomeTabEditorTags.ANNOUNCEMENT),
                )
            }

            if (uiState.isLoading || (uiState.loadError != null && !uiState.isLayoutReady)) {
                HomeTabEditorLoadStatusBlock(
                    isLoading = uiState.isLoading,
                    loadError = uiState.loadError,
                    onReload = onReload,
                )
            } else {
                val baseOrder = if (dragState.isDragging) dragState.startOrder else uiState.draftLayout.orderedModes
                val previewOrder = remember(baseOrder, dragState.draggedMode, dragState.targetIndex) {
                    val active = dragState.draggedMode
                    if (active != null) HomeTabLayout.reorderModes(baseOrder, active, dragState.targetIndex) else baseOrder
                }
                val previewLayout = remember(previewOrder, uiState.draftLayout.hiddenModes, uiState.preferredDefaultHomeMode) {
                    HomeTabLayout.resolve(
                        orderedModes = previewOrder,
                        hiddenModes = uiState.draftLayout.hiddenModes,
                        defaultHomeMode = uiState.preferredDefaultHomeMode,
                    )
                }

                HycoText(
                    text = "ハンドルをドラッグするか上下ボタンで並べ替え、スイッチで表示を切り替えます。",
                    style = HycoTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
                if (headerNote != null) {
                    HycoText(
                        text = headerNote,
                        style = HycoTheme.typography.bodySmall,
                        color = colors.primary,
                    )
                }

                val notice = uiState.baseLayout?.let { base ->
                    if (previewLayout.defaultHomeMode != base.defaultHomeMode) {
                        "起動タブ「${base.defaultHomeMode.title}」が非表示のため、保存後の起動先は「${previewLayout.defaultHomeMode.title}」に変更されます"
                    } else null
                }
                if (notice != null) {
                    HycoCard(modifier = Modifier.fillMaxWidth().testTag(HomeTabEditorTags.STARTUP_NOTICE)) {
                        HycoText(text = notice, style = HycoTheme.typography.bodySmall, color = colors.primary)
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .clipToBounds()
                        .onSizeChanged { size ->
                            containerHeightPx = size.height.toFloat()
                            val activeId = dragState.activeSessionId
                            if (activeId != HomeTabDragState.NO_SESSION_ID) {
                                dragState.onViewportLayoutChanged(activeId, listState.layoutInfo)
                            }
                        }
                        .onGloballyPositioned { coordinates ->
                            handleBoundsRegistry.setContainerCoordinates(coordinates)
                        }
                        .homeTabDragContainer(
                            dragState = dragState,
                            handleBoundsRegistry = handleBoundsRegistry,
                            canEdit = uiState.canEdit,
                            currentOrder = uiState.draftLayout.orderedModes,
                            layoutInfoProvider = { listState.layoutInfo },
                            onCommitMove = onMoveMode,
                        ),
                ) {
                    LazyColumn(
                        state = listState,
                        userScrollEnabled = !dragState.isDragging,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(HomeTabEditorTags.LIST),
                        contentPadding = PaddingValues(vertical = 2.dp),
                        verticalArrangement = Arrangement.spacedBy(ROW_ITEM_SPACING),
                    ) {
                        itemsIndexed(items = baseOrder, key = { _, mode -> mode.name }) { _, mode ->
                            val isDragged = dragState.draggedMode == mode
                            val stepPx = dragState.draggedSlotHeightPx + itemSpacingPx
                            val previewPos = previewOrder.indexOf(mode).coerceAtLeast(0)
                            val isVisible = uiState.draftLayout.isVisible(mode)

                            HomeTabEditorRow(
                                mode = mode,
                                positionIndex = previewPos,
                                totalCount = baseOrder.size,
                                isVisible = isVisible,
                                canHide = uiState.draftLayout.canHide(mode),
                                isEffectiveStartup = previewLayout.defaultHomeMode == mode,
                                isOriginalStartupHidden = !isVisible && uiState.baseLayout?.defaultHomeMode == mode,
                                canEdit = canOperateRows,
                                canMoveUp = uiState.draftLayout.canMoveUp(mode),
                                canMoveDown = uiState.draftLayout.canMoveDown(mode),
                                isDraggedPlaceholder = isDragged,
                                draggedSlotHeightPx = dragState.draggedSlotHeightPx,
                                previewDisplacementY = dragState.previewDisplacementFor(mode, stepPx),
                                dragEnabled = uiState.canEdit && !dragState.isDragging,
                                handleBoundsRegistry = handleBoundsRegistry,
                                onMoveUp = { onMoveUp(mode) },
                                onMoveDown = { onMoveDown(mode) },
                                onVisibilityChange = { visible -> onSetModeVisible(mode, visible) },
                            )
                        }
                    }

                    val draggedMode = dragState.draggedMode
                    if (draggedMode != null && dragState.isDragging) {
                        val isDraggedVisible = uiState.draftLayout.isVisible(draggedMode)
                        HomeTabDraggedOverlayCard(
                            mode = draggedMode,
                            positionIndex = previewOrder.indexOf(draggedMode).coerceAtLeast(0),
                            totalCount = baseOrder.size,
                            isVisible = isDraggedVisible,
                            canHide = uiState.draftLayout.canHide(draggedMode),
                            isEffectiveStartup = previewLayout.defaultHomeMode == draggedMode,
                            isOriginalStartupHidden = !isDraggedVisible && uiState.baseLayout?.defaultHomeMode == draggedMode,
                            overlayTopY = dragState.clampedOverlayTopY(containerHeightPx),
                            slotHeightPx = dragState.draggedSlotHeightPx,
                        )
                    }
                }
            }

            HomeTabEditorFooter(
                uiState = uiState,
                canOperateRows = canOperateRows,
                isAllowDismiss = isAllowDismiss,
                onReload = onReload,
                onResetToDefault = onResetToDefault,
                onDismissRequest = onDismissRequest,
                onSave = onSave,
            )
        }
    }
}
