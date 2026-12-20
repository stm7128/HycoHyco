package com.github.stm7128.hycohyco.ui.guide

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.PlayerGestureMode
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoModalBottomSheet
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextButton

/**
 * 初回セットアップと設定画面で共通利用する操作ガイドのボトムシート。
 *
 * `HycoModalBottomSheet` の常設 `visible` 契約に従い、閉鎖時は展開項目をリセットする。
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
    var expandedItemId by remember { mutableStateOf<GuideItemId?>(null) }
    val listState = rememberLazyListState()

    LaunchedEffect(visible) {
        if (!visible) {
            expandedItemId = null
        }
    }

    HycoModalBottomSheet(
        visible = visible,
        onDismissRequest = onDismissRequest,
        onDismissFinished = onDismissFinished,
        title = "操作ガイド",
        endAction = {
            HycoTextButton(
                text = "閉じる",
                onClick = onDismissRequest,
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
                    expandedItemId = if (expandedItemId == id) null else id
                },
                listState = listState,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
    }
}
