package com.github.stm7128.hycohyco.ui.search

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.stm7128.hycohyco.domain.model.SearchTarget
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.util.NicoParsedIntent
import com.github.stm7128.hycohyco.domain.util.NicoUrlParser
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoAnimatedOverlaySlot
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoFilterChip
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextField
import com.github.stm7128.hycohyco.ui.user.UserDetailSheet
import org.koin.androidx.compose.koinViewModel
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIconButton
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/**
 * 動画・タグ検索画面
 */
@Composable
fun SearchScreen(
    onPlayVideo: (String) -> Unit,
    modifier: Modifier = Modifier,
    onOpenShort: (String, List<VideoSummary>) -> Unit = { id, _ -> onPlayVideo(id) },
    onOpenMylist: (Long) -> Unit = {},
    onOpenSeries: (Long) -> Unit = {},
    contentPadding: PaddingValues = PaddingValues(0.dp),
    viewModel: SearchViewModel = koinViewModel()
) {
    val query by viewModel.query.collectAsStateWithLifecycle()
    val target by viewModel.target.collectAsStateWithLifecycle()
    val sort by viewModel.sort.collectAsStateWithLifecycle()
    val isShortsTagSearch by viewModel.isShortsTagSearch.collectAsStateWithLifecycle()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val searchHistory by viewModel.searchHistory.collectAsStateWithLifecycle()
    val focusManager = LocalFocusManager.current
    var selectedUser by remember { mutableStateOf<Pair<Long, String>?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(top = contentPadding.calculateTopPadding())
    ) {
        // 検索入力バー
        HycoTextField(
            value = query,
            onValueChange = viewModel::onQueryChange,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            placeholder = if (target == SearchTarget.USER) {
                "ユーザー名・user/ID を入力"
            } else {
                "動画タイトル・タグを入力"
            },
            leadingIcon = {
                HycoIcon(imageVector = HycoIcons.Search, contentDescription = "検索")
            },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    HycoIconButton(onClick = { viewModel.onQueryChange("") }) {
                        HycoIcon(imageVector = HycoIcons.Clear, contentDescription = "クリア")
                    }
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(
                onSearch = {
                    focusManager.clearFocus()
                    when (val parsed = NicoUrlParser.parse(query)) {
                        is NicoParsedIntent.PlayShort -> onOpenShort(parsed.videoId, emptyList())
                        is NicoParsedIntent.PlayVideo -> onPlayVideo(parsed.videoId)
                        is NicoParsedIntent.OpenUser -> selectedUser = Pair(parsed.userId, "")
                        is NicoParsedIntent.OpenMylist -> onOpenMylist(parsed.mylistId)
                        is NicoParsedIntent.OpenSeries -> onOpenSeries(parsed.seriesId)
                        else -> viewModel.search()
                    }
                }
            )
        )

        // 動画 ID / URL / ユーザー・マイリスト・シリーズ URL 入力時の直接遷移ショートカットカード
        DirectVideoJumpCard(
            query = query,
            onPlayVideo = onPlayVideo,
            onOpenShort = { onOpenShort(it, emptyList()) },
            onOpenUser = { userId -> selectedUser = Pair(userId, "") },
            onOpenMylist = onOpenMylist,
            onOpenSeries = onOpenSeries
        )

        // フィルタチップ (キーワード / タグ / ショート / ユーザー)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SearchTarget.entries.forEach { t ->
                HycoFilterChip(
                    selected = target == t,
                    onClick = { viewModel.onTargetChange(t) },
                    label = if (t == SearchTarget.SHORTS && isShortsTagSearch) "ショート(タグ)" else t.displayName
                )
            }
        }

        // 並び替えセレクター行（右端見切れを防ぐため対象チップ行から独立配置）
        if (target != SearchTarget.USER) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                HycoText(
                    text = "並び替え",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = HycoTheme.colors.onSurfaceVariant
                )
                SearchSortSelectorButton(
                    selectedSort = sort,
                    onSortSelected = { viewModel.onSortChange(it) }
                )
            }
        }

        // 検索結果コンテンツ
        SearchResultsContent(
            uiState = uiState,
            isRefreshing = isRefreshing,
            target = target,
            searchHistory = searchHistory,
            onSelectKeyword = { keyword ->
                focusManager.clearFocus()
                viewModel.onQueryChange(keyword)
                viewModel.search()
            },
            onClearAllHistory = { viewModel.clearSearchHistory() },
            onSelectPopularTag = { tag ->
                focusManager.clearFocus()
                viewModel.searchTag(tag)
            },
            onRetry = { viewModel.search() },
            onRefresh = { viewModel.refresh() },
            onLoadMore = { viewModel.loadNextPage() },
            onPlayVideo = onPlayVideo,
            onOpenShort = onOpenShort,
            onUserClick = { id, name -> selectedUser = Pair(id, name) },
            bottomPadding = contentPadding.calculateBottomPadding(),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        )
    }

    HycoAnimatedOverlaySlot(targetState = selectedUser) { visible, userPair, onDismissFinished ->
        val (userId, nickname) = userPair
        UserDetailSheet(
            visible = visible,
            userId = userId,
            initialNickname = nickname,
            onDismissRequest = { selectedUser = null },
            onVideoClick = { videoId ->
                selectedUser = null
                onPlayVideo(videoId)
            },
            onShortClick = { videoId, queue ->
                selectedUser = null
                onOpenShort(videoId, queue)
            },
            onDismissFinished = onDismissFinished
        )
    }
}
