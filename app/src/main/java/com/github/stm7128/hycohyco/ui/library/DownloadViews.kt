package com.github.stm7128.hycohyco.ui.library

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.domain.model.DownloadedVideoItem
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoFilterChip
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIconButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextField
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/**
 * オフラインダウンロード一覧画面
 */
@Composable
fun DownloadListView(
    downloads: List<DownloadedVideoItem>,
    totalSizeBytes: Long,
    onPlayVideo: (String) -> Unit,
    onDeleteDownload: (String) -> Unit,
    modifier: Modifier = Modifier,
    bottomPadding: Dp = 0.dp
) {
    val totalSizeText = DownloadedVideoItem.formatFileSize(totalSizeBytes)
    var query by rememberSaveable { mutableStateOf("") }
    var filterType by rememberSaveable { mutableStateOf(DownloadFilterType.ALL) }
    val filtered = remember(downloads, query, filterType) { filterDownloadedVideos(downloads, query, filterType) }

    if (downloads.isEmpty()) {
        Box(
            modifier = modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(32.dp)
            ) {
                HycoIcon(
                    imageVector = HycoIcons.DownloadDone,
                    contentDescription = null,
                    tint = HycoTheme.colors.onSurfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.size(64.dp)
                )
                Spacer(modifier = Modifier.height(16.dp))
                HycoText(
                    text = "ダウンロード済みの動画はありません",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = HycoTheme.colors.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(4.dp))
                HycoText(
                    text = "動画再生中の⚙設定シートから、\n120fps弾幕付きでオフライン保存できます",
                    fontSize = 12.sp,
                    color = HycoTheme.colors.onSurfaceVariant.copy(alpha = 0.7f),
                    lineHeight = 18.sp
                )
            }
        }
    } else {
        LazyColumn(
            modifier = modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 8.dp,
                bottom = 8.dp + bottomPadding
            )
        ) {
            // ストレージ使用量サマリー
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HycoText(
                        text = "ダウンロード (${filtered.size}/${downloads.size}件)",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = HycoTheme.colors.onBackground
                    )
                    HycoText(
                        text = "使用容量: $totalSizeText",
                        fontSize = 12.sp,
                        color = HycoTheme.colors.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            item {
                DownloadSearchControls(query, filterType, { query = it }, { filterType = it })
            }
            if (filtered.isEmpty()) {
                item {
                    Column(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        HycoText("条件に一致するダウンロードがありません", color = HycoTheme.colors.onSurfaceVariant)
                        HycoTextButton(text = "条件をクリア", onClick = {
                            query = ""
                            filterType = DownloadFilterType.ALL
                        })
                    }
                }
            }
            items(filtered, key = { it.videoId }) { item ->
                DownloadItemCard(
                    item = item,
                    onClick = { onPlayVideo(item.videoId) },
                    onDelete = { onDeleteDownload(item.videoId) }
                )
            }
        }
    }
}

@Composable
private fun DownloadSearchControls(
    query: String,
    filterType: DownloadFilterType,
    onQueryChange: (String) -> Unit,
    onFilterChange: (DownloadFilterType) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        HycoTextField(
            value = query,
            onValueChange = onQueryChange,
            placeholder = "タイトル・投稿者・動画IDで検索",
            leadingIcon = { HycoIcon(HycoIcons.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    HycoIconButton(onClick = { onQueryChange("") }) {
                        HycoIcon(HycoIcons.Clear, contentDescription = "検索語をクリア")
                    }
                }
            }
        )
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            DownloadFilterType.entries.forEach { type ->
                HycoFilterChip(selected = type == filterType, onClick = { onFilterChange(type) }, label = type.label)
            }
        }
    }
}

