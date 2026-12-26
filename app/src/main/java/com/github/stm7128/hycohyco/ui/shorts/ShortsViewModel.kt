package com.github.stm7128.hycohyco.ui.shorts

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.stm7128.hycohyco.data.download.OfflineDownloadManager
import com.github.stm7128.hycohyco.data.local.NgPreferencesDataSource
import com.github.stm7128.hycohyco.data.local.PlayerPreferencesDataSource
import com.github.stm7128.hycohyco.data.repository.PlaybackStatsRecorder
import com.github.stm7128.hycohyco.domain.model.CommentNgConfig
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.repository.AuthRepository
import com.github.stm7128.hycohyco.domain.repository.CloudLibraryRepository
import com.github.stm7128.hycohyco.domain.repository.InteractionRepository
import com.github.stm7128.hycohyco.domain.repository.LibraryRepository
import com.github.stm7128.hycohyco.domain.repository.VideoRepository
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import com.github.stm7128.hycohyco.player.PlaybackEngine
import com.github.stm7128.hycohyco.player.PlaybackQueueBridge
import com.github.stm7128.hycohyco.player.danmaku.DanmakuDisplaySettings
import com.github.stm7128.hycohyco.player.model.PlaybackState
import com.github.stm7128.hycohyco.ui.common.video.VideoTagEditState
import com.github.stm7128.hycohyco.ui.player.CommentDraftStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * ニコニコショート (縦スワイプ連続視聴) ViewModel
 */
class ShortsViewModel(
    internal val videoRepository: VideoRepository,
    internal val playbackManager: PlaybackEngine,
    internal val ngPreferencesDataSource: NgPreferencesDataSource,
    internal val playerPreferencesDataSource: PlayerPreferencesDataSource,
    internal val libraryRepository: LibraryRepository,
    internal val interactionRepository: InteractionRepository,
    internal val cloudLibraryRepository: CloudLibraryRepository? = null,
    internal val offlineDownloadManager: OfflineDownloadManager? = null,
    internal val authRepository: AuthRepository? = null,
    accountSessionTracker: AccountSessionTracker? = null,
    internal val commentDraftStore: CommentDraftStore = CommentDraftStore(),
    requestScope: CoroutineScope? = null,
    internal val playbackQueueBridge: PlaybackQueueBridge? = null,
    internal val playbackStatsRecorder: PlaybackStatsRecorder? = null,
) : ViewModel() {

    internal val scope = requestScope ?: viewModelScope
    internal val sessionTracker: AccountSessionTracker =
        accountSessionTracker ?: AccountSessionTracker(authRepository = authRepository, scope = scope)
    internal var lastSessionGeneration: Long? = null
    internal var userMylistsSessionGeneration: Long = -1L
    internal var feedSessionGeneration: Long = -1L

    private val _uiState = MutableStateFlow(ShortsUiState())
    val uiState: StateFlow<ShortsUiState> = _uiState.asStateFlow()

    internal val pageCache = ConcurrentHashMap<String, ShortPageCache>()
    internal var latestNgConfig = CommentNgConfig()
    internal var latestDanmakuSettings = DanmakuDisplaySettings()
    internal var playLoadJob: Job? = null
    internal var danmakuRecomputeJob: Job? = null
    internal var danmakuLayoutGeneration: Long = 0L
    internal var tagMutationJob: Job? = null
    internal var extendJob: Job? = null
    internal var feedLoadJob: Job? = null
    private var pagesStopped = false

    internal fun cancelFeedLoad() {
        feedLoadJob?.cancel()
        feedLoadJob = null
        _uiState.update { it.copy(isLoadingFeed = false) }
    }
    internal var likeJob: Job? = null
    internal var followJob: Job? = null
    internal var followSyncJob: Job? = null
    internal var commentSubmitJob: Job? = null
    internal var nicoruJob: Job? = null
    internal var playlistLoadJob: Job? = null
    internal var activeShortGeneration: Long = 0L
    internal val prefetchingIds = ConcurrentHashMap.newKeySet<String>()
    internal val prefetchJobs = ConcurrentHashMap<String, Job>()
    internal var isShortsSessionActive = false
    internal var lastRequestedIndex = -1
    internal var lastRequestedVideoId: String? = null
    internal var prevRepeatOne: Boolean = false
    internal var prevSpeed: Float = 1.0f

    internal fun getPageCache(videoId: String): ShortPageCache? {
        val entry = pageCache[videoId] ?: return null
        if (entry.isExpired()) {
            pageCache.remove(videoId)
            return null
        }
        return entry
    }

    internal fun putPageCache(videoId: String, cache: ShortPageCache) {
        if (pageCache.size >= 20) {
            val oldest = pageCache.entries.minByOrNull { it.value.cachedAt }?.key
            if (oldest != null) pageCache.remove(oldest)
        }
        pageCache[videoId] = cache
    }

    init {
        observeAccountSession()
        observeShortsPreferencesAndLibrary()
        playbackManager.attachExternalStopHandler(this) { _ -> handleExternalStop() }
    }

    internal fun updateUiState(transform: (ShortsUiState) -> ShortsUiState) {
        _uiState.update(transform)
    }

    /** 指定したショート動画ID (および任意の初期キュー) からオーバーレイ再生を開始する */
    fun openShortById(videoId: String, context: Context?, initialQueue: List<VideoSummary>? = null) {
        pagesStopped = false
        cancelFeedLoad()
        openShortByIdInternal(videoId, context, initialQueue)
    }

    /** ボトムバー『ショート』タブ等からフィードをロードして開始する */
    fun ensureTabFeedLoaded(context: Context?, forceRefresh: Boolean = false) {
        pagesStopped = false
        ensureTabFeedLoadedInternal(context, forceRefresh)
    }

    /** VerticalPager のページ確定時に該当ページの映像・コメント・弾幕を再生する */
    fun onPageSettled(index: Int, context: Context?) {
        loadPage(index, context, forceReload = false)
    }

    /** 失敗した確定ページの再生セッションを取り直す */
    internal fun retryPage(index: Int, videoId: String, context: Context?) {
        val state = _uiState.value
        if (!isShortsSessionActive || state.currentIndex != index ||
            state.items.getOrNull(index)?.contentId != videoId || state.isLoadingCurrentVideo
        ) return
        val hasPlaybackError = state.activeDetail?.id == videoId &&
            playbackManager.playbackState.value is PlaybackState.Error
        if (state.errorMessage == null && !hasPlaybackError) return

        pageCache.remove(videoId)
        loadPage(index, context, forceReload = true, preservePlaybackStatsSession = true)
    }

    internal fun loadPage(index: Int, context: Context?, forceReload: Boolean, preservePlaybackStatsSession: Boolean = false) {
        if (pagesStopped) return
        loadPageInternal(index, context, forceReload, preservePlaybackStatsSession)
    }

    fun togglePlayPause() = playbackManager.togglePlayPause()
    fun seekTo(positionMs: Long) = playbackManager.seekTo(positionMs)

    fun toggleDanmaku() {
        val next = _uiState.value.danmakuSettings.copy(isEnabled = !_uiState.value.danmakuSettings.isEnabled)
        scope.launch { playerPreferencesDataSource.setDanmakuSettings(next) }
    }

    /** ショート再生を停止して ExoPlayer のリピート・速度設定を通常へ戻す */
    fun stopShortsPlayback() {
        pagesStopped = true
        cancelFeedLoad()
        if (!isShortsSessionActive && playLoadJob == null) return
        activeShortGeneration++
        isShortsSessionActive = false
        lastRequestedIndex = -1
        lastRequestedVideoId = null
        playLoadJob?.cancel()
        playLoadJob = null
        danmakuRecomputeJob?.cancel()
        danmakuRecomputeJob = null
        danmakuLayoutGeneration++
        cancelInteractionJobs()
        cancelTagEdit()
        _uiState.update {
            it.copy(
                isLikeSubmitting = false,
                likeThanksMessage = null,
                isFollowSubmitting = false,
                isCommentSubmitting = false,
                tagEditState = VideoTagEditState(),
            )
        }
        playbackManager.setRepeatOne(prevRepeatOne)
        if (prevSpeed > 0f) {
            playbackManager.setPlaybackSpeed(prevSpeed)
        }
        playbackManager.stop()
    }

    internal fun cancelInteractionJobs() {
        likeJob?.cancel(); likeJob = null
        followJob?.cancel(); followJob = null
        followSyncJob?.cancel(); followSyncJob = null
        commentSubmitJob?.cancel(); commentSubmitJob = null
        nicoruJob?.cancel(); nicoruJob = null
    }

    /** オーバーレイ型ショート画面を閉じる */
    fun closeOverlay() {
        if (!_uiState.value.isActiveOverlay) return
        stopShortsPlayback()
        _uiState.update {
            it.copy(
                isActiveOverlay = false,
                isCommentSheetVisible = false,
                isCommentInputVisible = false,
                isShareSheetVisible = false,
                isPlaylistSheetVisible = false,
                isDetailSheetVisible = false
            )
        }
    }

    private fun handleExternalStop() {
        cancelFeedLoad()
        if (!isShortsSessionActive && playLoadJob == null) return
        activeShortGeneration++
        playLoadJob?.cancel(); playLoadJob = null
        _uiState.update { it.copy(isLoadingCurrentVideo = false) }
    }

    override fun onCleared() {
        playbackManager.detachExternalStopHandler(this)
    }
}
