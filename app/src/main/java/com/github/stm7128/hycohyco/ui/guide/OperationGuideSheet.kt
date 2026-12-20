package com.github.stm7128.hycohyco.ui.guide

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.github.stm7128.hycohyco.domain.model.PlayerGestureMode
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoModalBottomSheet
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextButton
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * 初回セットアップと設定画面で共通利用するアニメーション付き操作ガイドのボトムシート。
 *
 * `HycoModalBottomSheet` の常設 `visible` 契約に従い、
 * 折りたたみ・他項目切替・画面外スクロール・シート閉鎖開始・バックグラウンド移行・破棄で
 * 進行中のデモ再生を即時停止する。
 */
@Composable
fun OperationGuideSheet(
    visible: Boolean,
    entryContext: GuideEntryContext,
    gestureMode: PlayerGestureMode?,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    onDismissFinished: () -> Unit = {},
    overlayTag: Any? = null,
) {
    val animatorScale = rememberSystemAnimatorDurationScale()
    val isReducedMotion = isReducedMotionScale(animatorScale)
    val controller = remember { GuideDemoPlaybackController(initialReducedMotion = isReducedMotion) }
    var playbackState by remember { mutableStateOf(controller.state) }
    var expandedItemId by remember { mutableStateOf<GuideItemId?>(null) }
    val listState = rememberLazyListState()
    val lifecycleOwner = LocalLifecycleOwner.current

    val syncState: (GuideDemoPlaybackState) -> Unit = { playbackState = it }

    LaunchedEffect(isReducedMotion) {
        syncState(controller.onReducedMotionChanged(isReducedMotion))
    }

    LaunchedEffect(visible) {
        if (visible) {
            syncState(controller.onSheetDismissingChanged(false))
        } else {
            syncState(controller.onSheetDismissingChanged(true))
            expandedItemId = null
            syncState(controller.onExpandedItemChanged(null))
        }
    }

    LaunchedEffect(expandedItemId) {
        syncState(controller.onExpandedItemChanged(expandedItemId))
    }

    LaunchedEffect(listState, visible) {
        if (!visible) {
            syncState(controller.onVisibleDemoIdsChanged(emptySet()))
            return@LaunchedEffect
        }
        snapshotFlow {
            listState.layoutInfo.visibleItemsInfo.mapNotNull { info ->
                val key = info.key as? String ?: return@mapNotNull null
                GuideItemId.entries.firstOrNull { it.name == key }
            }.toSet()
        }
            .distinctUntilChanged()
            .collect { visibleIds ->
                syncState(controller.onVisibleDemoIdsChanged(visibleIds))
            }
    }

    DisposableEffect(lifecycleOwner) {
        val initialActive = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        syncState(controller.onLifecycleActiveChanged(initialActive))
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START, Lifecycle.Event.ON_RESUME ->
                    syncState(controller.onLifecycleActiveChanged(true))
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP, Lifecycle.Event.ON_DESTROY ->
                    syncState(controller.onLifecycleActiveChanged(false))
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            syncState(controller.onDisposed())
        }
    }

    val handleDismiss: () -> Unit = {
        syncState(controller.onSheetDismissingChanged(true))
        onDismissRequest()
    }

    HycoModalBottomSheet(
        visible = visible,
        onDismissRequest = handleDismiss,
        onDismissFinished = onDismissFinished,
        title = "操作ガイド",
        endAction = {
            HycoTextButton(
                text = "閉じる",
                onClick = handleDismiss,
            )
        },
        overlayTag = overlayTag,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .padding(bottom = 12.dp)
                .testTag(OperationGuideTags.SHEET_CONTENT),
        ) {
            OperationGuideContent(
                entryContext = entryContext,
                gestureMode = gestureMode,
                expandedItemId = expandedItemId,
                onToggleItem = { id ->
                    val next = if (expandedItemId == id) null else id
                    expandedItemId = next
                },
                listState = listState,
                demoSlot = { spec, _ ->
                    GuideDemoHost(
                        spec = spec,
                        gestureMode = gestureMode,
                        playbackState = playbackState,
                        onStop = { id -> syncState(controller.stop(id)) },
                        onReplay = { id -> syncState(controller.replay(id)) },
                        onAnimationFinished = { id, generation ->
                            syncState(controller.onAnimationFinished(id, generation))
                        },
                    )
                },
                modifier = Modifier.weight(1f, fill = false),
            )
        }
    }
}
