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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.stm7128.hycohyco.domain.model.SearchTarget
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.util.NicoParsedIntent
import com.github.stm7128.hycohyco.domain.util.NicoUrlParser
import com.github.stm7128.hycohyco.ui.common.LocalWatchedTagActions
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoAnimatedOverlaySlot
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoFilterChip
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
    val filterCriteria by viewModel.filterCriteria.collectAsStateWithLifecycle()
    val isShortsTagSearch by viewModel.isShortsTagSearch.collectAsStateWithLifecycle()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val searchHistory by viewModel.searchHistory.collectAsStateWithLifecycle()
    val submittedTagQuery by viewModel.submittedTagQuery.collectAsStateWithLifecycle()
    val watchedTagActions = LocalWatchedTagActions.current
    val focusManager = LocalFocusManager.current
    var inputQuery by remember { mutableStateOf(query) }
    var isInputFocused by remember { mutableStateOf(false) }
    LaunchedEffect(query, isInputFocused) {
        if (!isInputFocused && query != inputQuery) inputQuery = query
    }
    var selectedUser by remember { mutableStateOf<Pair<Long, String>?>(null) }
    var showFilterSheet by remember(target) { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(top = contentPadding.calculateTopPadding())
    ) {
        // 検索入力バー（StateFlow の遅延書き戻しによる IME 競合を防ぐため同期 MutableState で保持）
        HycoTextField(
            value = inputQuery,
            onValueChange = { next ->
                inputQuery = next
                viewModel.onQueryChange(next)
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .onFocusChanged { isInputFocused = it.isFocused },
            placeholder = if (target == SearchTarget.USER) {
                "ユーザー名・user/ID を入力"
            } else {
                "動画タイトル・タグを入力"
            },
            leadingIcon = {
                HycoIcon(imageVector = HycoIcons.Search, contentDescription = "検索")
            },
            trailingIcon = {
                if (inputQuery.isNotEmpty()) {
                    HycoIconButton(onClick = {
                        inputQuery = ""
                        viewModel.onQueryChange("")
                    }) {
                        HycoIcon(imageVector = HycoIcons.Clear, contentDescription = "クリア")
                    }
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(
                onSearch = {
                    focusManager.clearFocus()
                    when (val parsed = NicoUrlParser.parseDirectSearchInput(inputQuery)) {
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
            query = inputQuery,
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

        // 対象チップとは別の行に詳細絞り込みと並び替えを配置する。
        if (target != SearchTarget.USER) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = if (target.supportsAdvancedFilters) Arrangement.SpaceBetween else Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (target.supportsAdvancedFilters) {
                    SearchFilterButton(filterCriteria) {
                        focusManager.clearFocus()
                        showFilterSheet = true
                    }
                }
                SearchSortSelectorButton(
                    selectedSort = sort,
                    onSortSelected = { viewModel.onSortChange(it) }
                )
            }
        }

        // タグ検索結果上部のワンタップ タグウォッチ追加/解除導線
        val activeTag = submittedTagQuery
        if (activeTag != null && watchedTagActions != null &&
            (uiState is SearchUiState.Results || uiState is SearchUiState.Empty)
        ) {
            val isWatched = watchedTagActions.isWatched(activeTag)
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp)) {
                HycoFilterChip(
                    selected = isWatched,
                    onClick = { watchedTagActions.onToggleWatchTag(activeTag) },
                    label = if (isWatched) "「$activeTag」をウォッチ中（解除）" else "「$activeTag」をタグウォッチに追加",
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
                inputQuery = keyword
                viewModel.onQueryChange(keyword)
                viewModel.search()
            },
            onClearAllHistory = { viewModel.clearSearchHistory() },
            onSelectPopularTag = { tag ->
                focusManager.clearFocus()
                inputQuery = tag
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

    SearchFilterSheet(
        visible = showFilterSheet && target.supportsAdvancedFilters,
        appliedFilter = filterCriteria,
        onDismiss = { showFilterSheet = false },
        onApply = {
            showFilterSheet = false
            viewModel.applyFilterCriteria(it)
        }
    )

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
