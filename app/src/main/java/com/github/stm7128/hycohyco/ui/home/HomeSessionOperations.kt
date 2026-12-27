package com.github.stm7128.hycohyco.ui.home

import com.github.stm7128.hycohyco.util.safeLogE
import com.github.stm7128.hycohyco.domain.model.HomeMode
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch

/**
 * [HomeViewModel] のアカウントセッション切り替え・個人化フィード初期化・補完操作。
 */
internal fun HomeViewModel.observeAccountSession() {
    sessionTracker.state
        .onEach { sessionState ->
            val prevGen = lastSessionGeneration
            lastSessionGeneration = sessionState.generation
            val sessionChanged = prevGen != null && prevGen != sessionState.generation
            val isLoggedIn = sessionState.session.isLoggedIn

            setLoggedInState(isLoggedIn)
            if (sessionChanged) {
                resetSessionPersonalizedFeeds()
                if (hasAppliedInitialMode) {
                    when (homeMode.value) {
                        HomeMode.RECOMMEND,
                        HomeMode.SHORTS,
                        HomeMode.FOLLOW,
                        -> ensureFeedLoadedForMode(homeMode.value)
                        HomeMode.RANKING,
                        HomeMode.TAG_WATCH,
                        -> Unit
                    }
                }
            } else if (isLoggedIn && hasAppliedInitialMode && homeMode.value == HomeMode.FOLLOW) {
                ensureFeedLoadedForMode(HomeMode.FOLLOW)
            }
        }
        .launchIn(scope)
}

internal fun HomeViewModel.enrichFollowFeedInternal(videos: List<VideoSummary>) {
    if (videos.any { videoSummaryCache.containsKey(it.contentId) }) {
        replaceFollowFeedSummaries { item ->
            videoSummaryCache[item.contentId]?.let { mergeFollowSummary(item, it) } ?: item
        }
    }

    val targets = videos.filter { it.viewCounter <= 0 && !videoSummaryCache.containsKey(it.contentId) }
    if (targets.isEmpty()) return

    val guard = sessionTracker.currentGuard()
    enrichJob?.cancel()
    enrichJob = scope.launch {
        videoRepository.getVideoSummaries(targets.map { it.contentId })
            .onSuccess { summaries ->
                if (!sessionTracker.matches(guard)) return@launch
                summaries.forEach { s -> videoSummaryCache[s.contentId] = s }
                val summaryMap = summaries.associateBy { it.contentId }
                if (summaryMap.isNotEmpty()) {
                    replaceFollowFeedSummaries { item ->
                        val s = summaryMap[item.contentId] ?: videoSummaryCache[item.contentId]
                        if (s != null) mergeFollowSummary(item, s) else item
                    }
                }
            }
            .onFailure { error ->
                safeLogE("HomeViewModel", "スナップショット一括補完失敗", error)
            }
    }
}

private fun mergeFollowSummary(item: VideoSummary, summary: VideoSummary): VideoSummary =
    item.copy(
        viewCounter = summary.viewCounter,
        commentCounter = summary.commentCounter,
        likeCounter = summary.likeCounter,
        mylistCounter = summary.mylistCounter,
        ownerName = summary.ownerName.takeIf { it.isNotBlank() && !it.startsWith("ID:") } ?: item.ownerName,
        ownerId = summary.ownerId.ifBlank { item.ownerId }
    )
