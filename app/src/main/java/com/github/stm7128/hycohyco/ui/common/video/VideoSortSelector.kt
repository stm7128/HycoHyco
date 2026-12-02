package com.github.stm7128.hycohyco.ui.common.video

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
    isWatchLater: Boolean = false
) {
    var showSheet by remember { mutableStateOf(false) }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (totalCount != null) {
            Text(
                text = "全 $totalCount 件",
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = HycoTheme.colors.onSurfaceVariant
            )
        } else {
            Spacer(modifier = Modifier.width(1.dp))
        }

        Surface(
            shape = RoundedCornerShape(20.dp),
            color = HycoTheme.colors.surfaceContainer.copy(alpha = 0.85f),
            modifier = Modifier
                .clip(RoundedCornerShape(20.dp))
                .clickable { showSheet = true }
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.SwapVert,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = HycoTheme.colors.primary
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = selectedSort.getLabel(isWatchLater),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = HycoTheme.colors.onSurface
                )
                Icon(
                    imageVector = Icons.Default.ArrowDropDown,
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
    onSortSelected: (VideoSortOrder) -> Unit
) {
    HycoModalBottomSheet(
        visible = visible,
        onDismissRequest = onDismiss
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 24.dp)
        ) {
            Text(
                text = "並び替え",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = HycoTheme.colors.onSurface,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
            )

            LazyColumn(
                modifier = Modifier.fillMaxWidth()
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
                        Text(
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
                            Icon(
                                imageVector = Icons.Default.Check,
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
}
