package com.github.stm7128.hycohyco.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.domain.model.WatchHistoryQuery
import com.github.stm7128.hycohyco.domain.model.WatchHistorySortOrder
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoFilterChip
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIconButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoModalBottomSheet
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextField
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

@Composable
internal fun WatchHistorySearchBar(
    query: WatchHistoryQuery,
    onSearchTextChange: (String) -> Unit,
    onOpenSortSheet: () -> Unit,
    onOpenFilterSheet: () -> Unit,
    onResetQuery: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var inputText by remember { mutableStateOf(query.searchText) }
    var isInputFocused by remember { mutableStateOf(false) }
    LaunchedEffect(query.searchText, isInputFocused) {
        if (!isInputFocused && query.searchText != inputText) inputText = query.searchText
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        HycoTextField(
            value = inputText,
            onValueChange = { next ->
                inputText = next
                onSearchTextChange(next)
            },
            placeholder = "タイトル・投稿者・動画IDで検索",
            leadingIcon = {
                HycoIcon(
                    imageVector = HycoIcons.Search,
                    contentDescription = "検索",
                    modifier = Modifier.size(18.dp),
                )
            },
            trailingIcon = if (inputText.isNotEmpty()) {
                {
                    HycoIconButton(onClick = {
                        inputText = ""
                        onSearchTextChange("")
                    }) {
                        HycoIcon(
                            imageVector = HycoIcons.Close,
                            contentDescription = "検索をクリア",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            } else {
                null
            },
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { isInputFocused = it.isFocused },
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HycoFilterChip(
                selected = query.sortOrder != WatchHistorySortOrder.WATCHED_AT_DESC,
                onClick = onOpenSortSheet,
                label = query.sortOrder.label,
            )
            val filterLabel = if (query.activeFilterCount > 0) "絞り込み (${query.activeFilterCount})" else "絞り込み"
            HycoFilterChip(
                selected = query.activeFilterCount > 0,
                onClick = onOpenFilterSheet,
                label = filterLabel,
            )
            if (query.isFiltering) {
                com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextButton(
                    text = "解除",
                    onClick = {
                        inputText = ""
                        onResetQuery()
                    },
                )
            }
        }
    }
}

@Composable
internal fun WatchHistorySortSheet(
    visible: Boolean,
    currentOrder: WatchHistorySortOrder,
    onSelectOrder: (WatchHistorySortOrder) -> Unit,
    onDismiss: () -> Unit,
) {
    HycoModalBottomSheet(
        visible = visible,
        onDismissRequest = onDismiss,
        title = "並び替え",
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            WatchHistorySortOrder.entries.forEach { order ->
                val selected = order == currentOrder
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            onSelectOrder(order)
                            onDismiss()
                        }
                        .padding(vertical = 12.dp, horizontal = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    HycoText(
                        text = order.label,
                        fontSize = 15.sp,
                        color = if (selected) HycoTheme.colors.primary else HycoTheme.colors.onSurface,
                    )
                    if (selected) {
                        HycoIcon(
                            imageVector = HycoIcons.Check,
                            contentDescription = "選択中",
                            tint = HycoTheme.colors.primary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun HistoryListTopBar(
    visibleCount: Int,
    totalCount: Int,
    isFiltering: Boolean,
    showImportButton: Boolean,
    onImportClick: () -> Unit,
    onSelectClick: () -> Unit,
    onClearAllClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val countLabel = if (isFiltering) "$visibleCount / $totalCount 件の履歴" else "$visibleCount 件の履歴"
        HycoText(countLabel, fontSize = 12.sp, color = HycoTheme.colors.onBackgroundVariant)
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (showImportButton) {
                com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextButton(text = "取り込み", onClick = onImportClick)
            }
            com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextButton(text = "選択", onClick = onSelectClick)
            if (!isFiltering) {
                HycoIconButton(onClick = onClearAllClick) {
                    HycoIcon(
                        imageVector = HycoIcons.DeleteOutline,
                        contentDescription = "全消去",
                        tint = HycoTheme.colors.error,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}
