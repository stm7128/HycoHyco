package com.github.stm7128.hycohyco.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.repository.AppUpdateRepository
import com.github.stm7128.hycohyco.ui.common.EndlessScrollEffect
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoCard
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoModalBottomSheet
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextButton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * 取得処理とページング状態を内包した更新履歴ボトムシートのホスト。
 * 閉鎖・再表示時は成功済みリストを保持し、明示的な再試行時のみ先頭ページから再取得する。
 */
@Composable
internal fun SettingsChangelogSheetHost(
    visible: Boolean,
    appUpdateRepository: AppUpdateRepository,
    currentVersion: String = "",
    overlayTag: Any,
    onDismissRequest: () -> Unit,
    onOpenExternalUrl: (String) -> Unit,
) {
    var uiState by remember { mutableStateOf<SettingsChangelogUiState>(SettingsChangelogUiState.Loading) }
    var reloadToken by remember { mutableIntStateOf(0) }
    var consumedReloadToken by remember { mutableIntStateOf(0) }
    var requestGeneration by remember { mutableIntStateOf(0) }
    var loadMoreJob by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(visible, reloadToken) {
        if (!visible) return@LaunchedEffect
        val isExplicitReload = reloadToken != consumedReloadToken
        if (uiState is SettingsChangelogUiState.Success && !isExplicitReload) return@LaunchedEffect
        if (isExplicitReload) consumedReloadToken = reloadToken
        loadMoreJob?.cancel()
        loadMoreJob = null
        val generation = ++requestGeneration
        uiState = SettingsChangelogUiState.Loading
        val result = try {
            appUpdateRepository.fetchReleasesPage(page = 1, perPage = CHANGELOG_PAGE_SIZE)
        } catch (e: CancellationException) {
            throw e
        }
        if (generation != requestGeneration) return@LaunchedEffect
        uiState = result.fold(
            onSuccess = { page ->
                createInitialChangelogSuccessState(
                    incoming = page.releases,
                    pageNumber = page.page,
                    hasNextPage = page.hasNextPage,
                )
            },
            onFailure = { error ->
                val (message, isRateLimited) = resolveChangelogError(error)
                SettingsChangelogUiState.Error(message = message, isRateLimited = isRateLimited)
            }
        )
    }

    val loadNextPage: () -> Unit = {
        val current = uiState
        if (current is SettingsChangelogUiState.Success && current.hasNextPage && !current.isLoadingMore) {
            val generation = requestGeneration
            loadMoreJob?.cancel()
            uiState = current.copy(isLoadingMore = true, loadMoreError = null, isLoadMoreRateLimited = false)
            loadMoreJob = scope.launch {
                val result = try {
                    appUpdateRepository.fetchReleasesPage(page = current.nextPage, perPage = CHANGELOG_PAGE_SIZE)
                } catch (e: CancellationException) {
                    throw e
                }
                if (generation != requestGeneration) return@launch
                val latest = uiState
                if (latest !is SettingsChangelogUiState.Success) return@launch
                uiState = result.fold(
                    onSuccess = { page ->
                        latest.applyNextChangelogPage(
                            incoming = page.releases,
                            pageNumber = page.page,
                            hasNextPage = page.hasNextPage,
                        )
                    },
                    onFailure = { error ->
                        val (message, isRateLimited) = resolveChangelogError(error)
                        latest.copy(
                            isLoadingMore = false,
                            loadMoreError = message,
                            isLoadMoreRateLimited = isRateLimited,
                        )
                    }
                )
            }
        }
    }

    SettingsChangelogSheet(
        visible = visible,
        uiState = uiState,
        currentVersion = currentVersion,
        overlayTag = overlayTag,
        onDismissRequest = onDismissRequest,
        onRetry = { reloadToken += 1 },
        onLoadMore = loadNextPage,
        onOpenExternalUrl = onOpenExternalUrl,
    )
}

/**
 * 「設定 → アップデート → 更新履歴を見る」のボトムシート本体。
 * 両テーマ（HyperOS / Material You）対応のため、`ui/designsystem/` の共通部品のみを使用する。
 */
@Composable
internal fun SettingsChangelogSheet(
    visible: Boolean,
    uiState: SettingsChangelogUiState,
    currentVersion: String = "",
    overlayTag: Any,
    onDismissRequest: () -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit = {},
    onOpenExternalUrl: (String) -> Unit,
) {
    val listState = rememberLazyListState()
    val successState = uiState as? SettingsChangelogUiState.Success

    EndlessScrollEffect(
        listState = listState,
        hasMore = successState?.hasNextPage == true,
        isLoadingMore = successState?.isLoadingMore == true,
        loadMoreError = successState?.loadMoreError,
        enabled = visible && successState != null && !successState.autoLoadPausedForEmptyPages,
        loadWhenEmpty = true,
        triggerKey = successState?.nextPage,
        onLoadMore = onLoadMore,
    )

    HycoModalBottomSheet(
        visible = visible,
        onDismissRequest = onDismissRequest,
        title = "更新履歴",
        overlayTag = overlayTag,
    ) {
        when (uiState) {
            SettingsChangelogUiState.Loading -> ChangelogLoadingView()
            is SettingsChangelogUiState.Error -> {
                Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                    ChangelogErrorCard(
                        title = if (uiState.isRateLimited) "API レート制限に達しました" else "更新履歴を取得できませんでした",
                        message = uiState.message,
                        onRetry = onRetry,
                        onOpenExternalUrl = onOpenExternalUrl,
                    )
                }
            }
            is SettingsChangelogUiState.Success -> {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxWidth().fillMaxHeight(0.86f),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    if (uiState.releases.isEmpty() && !uiState.hasNextPage && !uiState.isLoadingMore && uiState.loadMoreError == null) {
                        item(key = "changelog_empty") {
                            HycoCard {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    HycoText(
                                        text = "表示できる安定版リリースがありません",
                                        style = HycoTheme.typography.bodyMedium,
                                        color = HycoTheme.colors.onSurface,
                                    )
                                    HycoTextButton(
                                        text = "GitHub Releases を開く",
                                        onClick = { onOpenExternalUrl(IssueFeedbackHelper.RELEASES_URL) },
                                    )
                                }
                            }
                        }
                    } else {
                        itemsIndexed(
                            items = uiState.releases,
                            key = { _, release -> release.tagName },
                        ) { index, release ->
                            ChangelogTimelineNode(
                                release = release,
                                isFirst = index == 0,
                                isLast = index == uiState.releases.lastIndex && !uiState.hasNextPage,
                                isCurrent = isCurrentReleaseVersion(currentVersion, release),
                                onOpenReleasePage = { onOpenExternalUrl(release.htmlUrl) },
                            )
                        }
                    }
                    item(key = "changelog_footer") {
                        ChangelogFooter(
                            state = uiState,
                            onLoadMore = onLoadMore,
                            onOpenExternalUrl = onOpenExternalUrl,
                        )
                    }
                }
            }
        }
    }
}
