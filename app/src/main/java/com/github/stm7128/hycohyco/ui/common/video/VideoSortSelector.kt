package com.github.stm7128.hycohyco.ui.common.video

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.domain.model.VideoSortOrder
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoModalBottomSheet
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoSurface
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/**
 * ニコニコ公式準拠の並び替え（ソート）セレクターバー
 */
@Composable
fun VideoSortBar(
    selectedSort: VideoSortOrder,
    onSortSelected: (VideoSortOrder) -> Unit,
    modifier: Modifier = Modifier,
    sortOptions: List<VideoSortOrder> = VideoSortOrder.USER_VIDEO_SORT_ORDERS,
    totalCount: Int? = null,
    isWatchLater: Boolean = false,
    enabled: Boolean = true,
) {
    var showSheet by remember { mutableStateOf(false) }

    LaunchedEffect(enabled) {
        if (!enabled) showSheet = false
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (totalCount != null) {
            HycoText(
                text = "全 $totalCount 件",
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = HycoTheme.colors.onSurfaceVariant
            )
        } else {
            Spacer(modifier = Modifier.width(1.dp))
        }

        HycoSurface(
            shape = RoundedCornerShape(20.dp),
            color = HycoTheme.colors.surfaceContainer.copy(alpha = if (enabled) 0.85f else 0.45f),
            modifier = Modifier
                .clip(RoundedCornerShape(20.dp))
                .clickable(enabled = enabled) { showSheet = true }
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                HycoIcon(
                    imageVector = HycoIcons.SwapVert,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = if (enabled) HycoTheme.colors.primary else HycoTheme.colors.onSurfaceVariant
                )
                Spacer(modifier = Modifier.width(4.dp))
                HycoText(
                    text = selectedSort.getLabel(isWatchLater),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (enabled) HycoTheme.colors.onSurface else HycoTheme.colors.onSurfaceVariant
                )
                HycoIcon(
                    imageVector = HycoIcons.ArrowDropDown,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = HycoTheme.colors.onSurfaceVariant
                )
            }
        }
    }

    VideoSortBottomSheet(
        visible = showSheet,
        selectedSort = selectedSort,
        options = sortOptions,
        isWatchLater = isWatchLater,
        onDismiss = { showSheet = false },
        onSortSelected = { order ->
            showSheet = false
            onSortSelected(order)
        }
    )
}

/**
 * ニコニコ公式準拠の並び替え選択ボトムシート（常駐 `visible` 契約）。
 */
@Composable
fun VideoSortBottomSheet(
    visible: Boolean,
    selectedSort: VideoSortOrder,
    options: List<VideoSortOrder>,
    isWatchLater: Boolean,
    onDismiss: () -> Unit,
    onSortSelected: (VideoSortOrder) -> Unit,
    onDismissFinished: () -> Unit = {}
) {
    HycoModalBottomSheet(
        visible = visible,
        title = "並び替え",
        onDismissRequest = onDismiss,
        onDismissFinished = onDismissFinished
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
                items(options, key = { it.name }) { order ->
                    val isSelected = order == selectedSort
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSortSelected(order) }
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        HycoText(
                            text = order.getLabel(isWatchLater),
                            fontSize = 15.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            color = if (isSelected) {
                                HycoTheme.colors.primary
                            } else {
                                HycoTheme.colors.onSurface
                            }
                        )
                        if (isSelected) {
                            HycoIcon(
                                imageVector = HycoIcons.Check,
                                contentDescription = "選択中",
                                tint = HycoTheme.colors.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
    }
}
