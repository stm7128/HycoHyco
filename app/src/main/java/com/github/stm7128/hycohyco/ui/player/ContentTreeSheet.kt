package com.github.stm7128.hycohyco.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.domain.model.ContentTreeItem
import com.github.stm7128.hycohyco.domain.repository.VideoRepository
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoModalBottomSheet
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoProgressIndicator
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTabRow
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextButton
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText

@Immutable
data class ContentTreeSheetTarget(
    val videoId: String,
    val videoTitle: String,
    val initialIsParents: Boolean,
    val parentsTotal: Int,
    val childrenTotal: Int,
)

private data class TreeSidePagingState(
    val items: List<ContentTreeItem> = emptyList(),
    val total: Int = 0,
    val nextOffset: Int = 0,
    val hasMore: Boolean = false,
    val isLoading: Boolean = false,
    val isLoadedOnce: Boolean = false,
    val errorMessage: String? = null,
)

/**
 * コンテンツツリー（親作品・子作品）全一覧モーダルシート
 */
@Composable
internal fun ContentTreeSheet(
    visible: Boolean,
    target: ContentTreeSheetTarget,
    onDismissRequest: () -> Unit,
    onPlayVideo: (String) -> Unit,
    onOpenUrl: (String) -> Unit,
    onDismissFinished: (() -> Unit)? = null,
    videoRepository: VideoRepository = koinInject(),
) {
    val colors = HycoTheme.colors
    val scope = rememberCoroutineScope()
    var selectedTab by remember(target.videoId, target.initialIsParents) {
        mutableIntStateOf(if (target.initialIsParents) 0 else 1)
    }
    var parentsState by remember(target.videoId) {
        mutableStateOf(TreeSidePagingState(total = target.parentsTotal))
    }
    var childrenState by remember(target.videoId) {
        mutableStateOf(TreeSidePagingState(total = target.childrenTotal))
    }

    fun loadSide(isParents: Boolean, reset: Boolean) {
        val current = if (isParents) parentsState else childrenState
        if (current.isLoading) return
        val offset = if (reset) 0 else current.nextOffset
        val updateState: (TreeSidePagingState) -> Unit = { next ->
            if (isParents) parentsState = next else childrenState = next
        }
        updateState(current.copy(isLoading = true, errorMessage = null))
        scope.launch {
            PlayerContentTreeOperations.loadPage(
                videoRepository = videoRepository,
                videoId = target.videoId,
                isParents = isParents,
                offset = offset,
                limit = 20
            ).onSuccess { page ->
                val merged = if (reset) page.items else (current.items + page.items).distinctBy { "${it.id}_${it.globalId}" }
                updateState(
                    TreeSidePagingState(
                        items = merged,
                        total = page.total,
                        nextOffset = page.nextOffset,
                        hasMore = page.hasMore,
                        isLoading = false,
                        isLoadedOnce = true,
                        errorMessage = null
                    )
                )
            }.onFailure { err ->
                updateState(
                    current.copy(
                        isLoading = false,
                        isLoadedOnce = true,
                        errorMessage = err.localizedMessage ?: "読み込み失敗"
                    )
                )
            }
        }
    }

    val isParentsTab = selectedTab == 0
    val activeState = if (isParentsTab) parentsState else childrenState

    LaunchedEffect(target.videoId, selectedTab) {
        val state = if (isParentsTab) parentsState else childrenState
        if (!state.isLoadedOnce && !state.isLoading) {
            loadSide(isParents = isParentsTab, reset = true)
        }
    }

    HycoModalBottomSheet(
        visible = visible,
        title = "コンテンツツリー",
        allowPartialExpand = true,
        onDismissRequest = onDismissRequest,
        onDismissFinished = onDismissFinished ?: {}
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
        ) {
            if (target.videoTitle.isNotBlank()) {
                HycoText(
                    text = target.videoTitle,
                    fontSize = 12.sp,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            HycoTabRow(
                tabs = listOf("親作品 (${parentsState.total})", "子作品 (${childrenState.total})"),
                selectedTabIndex = selectedTab,
                onTabSelected = { selectedTab = it },
                contour = true
            )

            Spacer(modifier = Modifier.height(10.dp))

            val listState = rememberLazyListState()
            LaunchedEffect(selectedTab, target.videoId) {
                listState.scrollToItem(0)
            }
            val shouldLoadMore by remember(activeState.items.size, activeState.hasMore, activeState.isLoading) {
                derivedStateOf {
                    val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                    val totalCount = listState.layoutInfo.totalItemsCount
                    totalCount > 0 && last >= totalCount - 3
                }
            }
            LaunchedEffect(shouldLoadMore, isParentsTab, activeState.items.size, activeState.hasMore, activeState.isLoading) {
                if (shouldLoadMore && activeState.hasMore && !activeState.isLoading) {
                    loadSide(isParents = isParentsTab, reset = false)
                }
            }

            when {
                activeState.isLoading && activeState.items.isEmpty() -> {
                    Box(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 180.dp).padding(vertical = 32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        HycoProgressIndicator(modifier = Modifier.size(32.dp))
                    }
                }
                activeState.errorMessage != null && activeState.items.isEmpty() -> {
                    Column(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 180.dp).padding(vertical = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        HycoText(activeState.errorMessage, color = colors.error, fontSize = 13.sp)
                        HycoTextButton(text = "再読み込み", onClick = { loadSide(isParentsTab, reset = true) })
                    }
                }
                activeState.items.isEmpty() -> {
                    Box(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 180.dp).padding(vertical = 32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        HycoText(
                            text = if (isParentsTab) "親作品の登録はありません" else "子作品の登録はありません",
                            fontSize = 13.sp,
                            color = colors.onSurfaceVariant
                        )
                    }
                }
                else -> {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                        contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(activeState.items, key = { "${it.id}_${it.globalId}" }) { item ->
                            ContentTreeItemRow(
                                item = item,
                                textColor = colors.onSurface,
                                secondaryColor = colors.onSurfaceVariant,
                                onClick = {
                                    if (item.isPlayableVideo) {
                                        onDismissRequest()
                                        onPlayVideo(item.globalId)
                                    } else if (item.preferredExternalUrl.isNotBlank()) {
                                        onOpenUrl(item.preferredExternalUrl)
                                    }
                                }
                            )
                        }
                        if (activeState.isLoading) {
                            item {
                                Box(Modifier.fillMaxWidth().padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                                    HycoProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
