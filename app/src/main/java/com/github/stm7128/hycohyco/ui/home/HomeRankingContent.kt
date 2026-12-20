package com.github.stm7128.hycohyco.ui.home

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.domain.model.RankingGenre
import com.github.stm7128.hycohyco.domain.model.RankingTerm
import com.github.stm7128.hycohyco.ui.common.video.VideoItemCard
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoCard
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoFilterChip
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoProgressIndicator
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoPullToRefreshBox
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextField

/**
 * ホーム画面の「ランキング」タブ本文（動画 ID 直接入力・ジャンル/期間選択・ランキング一覧）。
 */
@Composable
internal fun HomeRankingContent(
    uiState: HomeRankingUiState,
    selectedGenre: RankingGenre,
    selectedTerm: RankingTerm,
    isRankingRefreshing: Boolean,
    isDirectInputExpanded: Boolean,
    inputVideoId: String,
    bottomPadding: Dp,
    onToggleDirectInput: () -> Unit,
    onInputVideoIdChange: (String) -> Unit,
    onSelectGenre: (RankingGenre) -> Unit,
    onSelectTerm: (RankingTerm) -> Unit,
    onRefresh: () -> Unit,
    onPlayVideo: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val textColor = HycoTheme.colors.onBackground
    Column(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HycoText(
                    text = "人気ランキング",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = textColor,
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    HycoTextButton(
                        text = if (isDirectInputExpanded) "ID入力を閉じる" else "動画ID直接指定",
                        onClick = onToggleDirectInput,
                    )
                    HomeRefreshButton(
                        isLoading = isRankingRefreshing || uiState is HomeRankingUiState.Loading,
                        onClick = onRefresh,
                    )
                }
            }

            if (isDirectInputExpanded) {
                HycoCard(modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        HycoTextField(
                            value = inputVideoId,
                            onValueChange = { onInputVideoIdChange(it.trim()) },
                            placeholder = "例: sm9",
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        HycoButton(
                            text = "再生",
                            onClick = {
                                if (inputVideoId.isNotBlank()) {
                                    onPlayVideo(inputVideoId)
                                }
                            },
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RankingGenre.entries.forEach { genre ->
                HycoFilterChip(
                    selected = selectedGenre == genre,
                    onClick = { onSelectGenre(genre) },
                    label = genre.displayName,
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RankingTerm.entries.forEach { term ->
                HycoFilterChip(
                    selected = selectedTerm == term,
                    onClick = { onSelectTerm(term) },
                    label = term.displayName,
                )
            }
        }

        Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
            when (uiState) {
                is HomeRankingUiState.Loading -> {
                    HycoProgressIndicator(modifier = Modifier.align(Alignment.Center))
                }

                is HomeRankingUiState.Error -> {
                    HycoPullToRefreshBox(
                        isRefreshing = isRankingRefreshing,
                        onRefresh = onRefresh,
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize().padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            item {
                                HycoText(
                                    text = uiState.message,
                                    style = HycoTheme.typography.bodyMedium,
                                    color = HycoTheme.colors.error,
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                HycoTextButton(text = "再読み込み", onClick = onRefresh)
                            }
                        }
                    }
                }

                is HomeRankingUiState.Success -> {
                    HycoPullToRefreshBox(
                        isRefreshing = isRankingRefreshing,
                        onRefresh = onRefresh,
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = 8.dp,
                                bottom = 8.dp + bottomPadding,
                            ),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(uiState.videos, key = { it.contentId }) { video ->
                                VideoItemCard(
                                    video = video,
                                    onClick = { onPlayVideo(video.contentId) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
