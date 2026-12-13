package com.github.stm7128.hycohyco.ui.main

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.ui.player.PlaybackQueueOrigin
import com.github.stm7128.hycohyco.ui.player.PlayerViewModel
import com.github.stm7128.hycohyco.ui.player.buildPlaybackQueuePlan
import com.github.stm7128.hycohyco.ui.player.buildPlaybackQueuePlanFromIds
import com.github.stm7128.hycohyco.ui.player.playQueueVideo
import com.github.stm7128.hycohyco.ui.player.playQueueWithPlan
import com.github.stm7128.hycohyco.ui.search.SearchViewModel
import com.github.stm7128.hycohyco.ui.shorts.ShortsViewModel

/**
 * シリーズ・マイリスト・あとで見る等のコレクション一覧から通常動画をキュー再生するための CompositionLocal。
 * バケツリレーが深い [UserDetailSheet] 等からもショート排他制御込みで安全に呼び出せるようにする。
 */
internal val LocalCollectionQueuePlayHandler =
    staticCompositionLocalOf<((VideoSummary, List<VideoSummary>) -> Unit)?> { null }

/**
 * メインシェル各画面・オーバーレイからの動画再生／キュー起動／タグ検索導線を束ねるアクションホルダー。
 */
@Stable
internal class MainShellPlaybackActions(
    private val context: Context,
    private val playerViewModel: PlayerViewModel,
    private val shortsViewModel: ShortsViewModel,
    private val searchViewModel: SearchViewModel,
    private val getSelectedTab: () -> MainTab,
    private val onSelectTab: (MainTab) -> Unit,
) {
    val openShort: (String, List<VideoSummary>) -> Unit = { videoId, queue ->
        playerViewModel.closePlayer()
        shortsViewModel.openShortById(videoId = videoId, context = context, initialQueue = queue)
    }

    val playStandardOrShort: (String, Long?, Boolean) -> Unit = { videoId, posMs, forceOffline ->
        launchPlayStandardOrShort(
            videoId = videoId,
            posMs = posMs,
            forceOffline = forceOffline,
            selectedTab = getSelectedTab(),
            onSelectTab = onSelectTab,
            playerViewModel = playerViewModel,
            shortsViewModel = shortsViewModel,
            context = context,
            openShort = openShort,
        )
    }

    val playInStandardPlayer: (String) -> Unit = { videoId ->
        releaseShortsForStandardPlayback(shortsViewModel, getSelectedTab(), onSelectTab)
        playerViewModel.playVideo(videoId, context)
    }

    val playQueuedInStandardPlayer: (String) -> Unit = { videoId ->
        releaseShortsForStandardPlayback(shortsViewModel, getSelectedTab(), onSelectTab)
        playerViewModel.playQueueVideo(videoId, context)
    }

    val playPlaylistIds: (List<String>, Int) -> Unit = { videoIds, startIndex ->
        val plan = buildPlaybackQueuePlanFromIds(
            videoIds = videoIds,
            startIndex = startIndex,
            origin = PlaybackQueueOrigin.PLAYLIST,
        )
        if (plan != null) {
            releaseShortsForStandardPlayback(shortsViewModel, getSelectedTab(), onSelectTab)
            playerViewModel.playQueueWithPlan(plan, context)
        }
    }

    val playCollectionItem: (VideoSummary, List<VideoSummary>) -> Unit = { selected, orderedVideos ->
        if (selected.isShort) {
            val shortQueue = orderedVideos.filter { it.isShort }.ifEmpty { listOf(selected) }
            openShort(selected.contentId, shortQueue)
        } else {
            val plan = buildPlaybackQueuePlan(
                videos = orderedVideos,
                selectedVideo = selected,
                origin = PlaybackQueueOrigin.COLLECTION_AUTO,
            )
            if (plan != null) {
                releaseShortsForStandardPlayback(shortsViewModel, getSelectedTab(), onSelectTab)
                playerViewModel.playQueueWithPlan(plan, context)
            } else {
                playStandardOrShort(selected.contentId, null, false)
            }
        }
    }

    val searchVideoTag: (String) -> Unit = { tag ->
        launchSearchTagFromShell(tag, false, playerViewModel, shortsViewModel, searchViewModel, onSelectTab)
    }

    val searchShortTag: (String) -> Unit = { tag ->
        launchSearchTagFromShell(tag, true, playerViewModel, shortsViewModel, searchViewModel, onSelectTab)
    }
}

@Composable
internal fun rememberMainShellPlaybackActions(
    context: Context,
    playerViewModel: PlayerViewModel,
    shortsViewModel: ShortsViewModel,
    searchViewModel: SearchViewModel,
    selectedTab: MainTab,
    onSelectTab: (MainTab) -> Unit,
): MainShellPlaybackActions {
    val latestTab = androidx.compose.runtime.rememberUpdatedState(selectedTab)
    return remember(context, playerViewModel, shortsViewModel, searchViewModel, onSelectTab) {
        MainShellPlaybackActions(
            context = context,
            playerViewModel = playerViewModel,
            shortsViewModel = shortsViewModel,
            searchViewModel = searchViewModel,
            getSelectedTab = { latestTab.value },
            onSelectTab = onSelectTab,
        )
    }
}
