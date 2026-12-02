package com.github.stm7128.hycohyco.ui.player

import android.app.Activity
import android.content.Context
import androidx.compose.ui.platform.UriHandler
import com.github.stm7128.hycohyco.domain.model.ContentTreePage
import com.github.stm7128.hycohyco.domain.model.ContentTreeRelatives
import com.github.stm7128.hycohyco.domain.model.VideoDetail
import com.github.stm7128.hycohyco.domain.repository.VideoRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * プレイヤーのレコメンド動画・コンテンツツリー（親作品/子作品）非同期取得ヘルパー
 */
internal object PlayerContentTreeOperations {

    fun launchAuxiliaryLoads(
        scope: CoroutineScope,
        videoRepository: VideoRepository,
        videoId: String,
        uiState: MutableStateFlow<PlayerUiState>
    ) {
        scope.launch {
            PlayerRecommendOperations.loadRecommendVideos(videoRepository, videoId) { recs, loading ->
                uiState.update { it.copy(recommendVideos = recs, isRecommendLoading = loading) }
            }
        }
        scope.launch {
            uiState.update { it.copy(isContentTreeLoading = true, contentTreeError = null) }
            videoRepository.getContentTreeRelatives(videoId = videoId, limit = 10)
                .onSuccess { tree: ContentTreeRelatives ->
                    uiState.update {
                        if (it.videoDetail?.id == null || it.videoDetail.id == videoId) {
                            it.copy(contentTree = tree, isContentTreeLoading = false)
                        } else {
                            it
                        }
                    }
                }
                .onFailure { err ->
                    uiState.update {
                        it.copy(
                            isContentTreeLoading = false,
                            contentTreeError = err.localizedMessage
                        )
                    }
                }
        }
    }

    suspend fun loadPage(
        videoRepository: VideoRepository,
        videoId: String,
        isParents: Boolean,
        offset: Int,
        limit: Int = 20
    ): Result<ContentTreePage> = videoRepository.getContentTreePage(
        videoId = videoId,
        isParents = isParents,
        offset = offset,
        limit = limit
    )

    fun openExternalUrlWithPip(
        context: Context,
        uriHandler: UriHandler,
        detail: VideoDetail?,
        url: String
    ) {
        (context as? Activity)?.let { act ->
            val w = if (detail?.isPortraitVideo == true) 9 else 16
            val h = if (detail?.isPortraitVideo == true) 16 else 9
            PipHelper.enterPip(act, w, h)
        }
        runCatching { uriHandler.openUri(url) }
    }
}
