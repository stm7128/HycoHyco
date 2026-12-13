package com.github.stm7128.hycohyco.ui.player

import android.content.Context
import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.stm7128.hycohyco.data.download.OfflineDownloadManager
import com.github.stm7128.hycohyco.data.local.NgPreferencesDataSource
import com.github.stm7128.hycohyco.data.local.PlayerPreferencesDataSource
import com.github.stm7128.hycohyco.domain.model.CommentNgFilter
import com.github.stm7128.hycohyco.domain.model.DownloadType
import com.github.stm7128.hycohyco.domain.repository.AuthRepository
import com.github.stm7128.hycohyco.domain.repository.InteractionRepository
import com.github.stm7128.hycohyco.domain.repository.LibraryRepository
import com.github.stm7128.hycohyco.domain.repository.VideoRepository
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import com.github.stm7128.hycohyco.domain.usecase.OfflinePlaybackResolver
import com.github.stm7128.hycohyco.player.PlaybackEngine
import com.github.stm7128.hycohyco.player.danmaku.DanmakuLayoutEngine
import com.github.stm7128.hycohyco.player.model.currentPositionMs
import com.github.stm7128.hycohyco.ui.common.video.VideoTagEditState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 動画再生画面・ミニプレイヤーおよびコメント弾幕を管理する ViewModel
 */
class PlayerViewModel(
    internal val videoRepository: VideoRepository,
    val playbackManager: PlaybackEngine,
    internal val ngPreferencesDataSource: NgPreferencesDataSource,
    internal val libraryRepository: LibraryRepository,
    internal val playerPreferencesDataSource: PlayerPreferencesDataSource? = null,
    private val offlinePlaybackResolver: OfflinePlaybackResolver? = null,
    internal val offlineDownloadManager: OfflineDownloadManager? = null,
    internal val interactionRepository: InteractionRepository? = null,
    internal val authRepository: AuthRepository? = null,
    internal val cloudLibraryRepository: com.github.stm7128.hycohyco.domain.repository.CloudLibraryRepository? = null,
    val sleepTimerManager: com.github.stm7128.hycohyco.player.SleepTimerManager? = null,
    accountSessionTracker: AccountSessionTracker? = null,
    requestScope: CoroutineScope? = null,
) : ViewModel() {

    internal val scope = requestScope ?: viewModelScope
    internal val sessionTracker: AccountSessionTracker =
        accountSessionTracker ?: AccountSessionTracker(authRepository = authRepository, scope = scope)
    internal var lastSessionGeneration: Long? = null

    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()
    internal var seriesCountdownJob: Job? = null
    internal var playJob: Job? = null
    internal var commentLoadJob: Job? = null
    internal var auxiliaryLoadJob: Job? = null
    internal var danmakuSaveJob: Job? = null
    internal var queueMetadataJob: Job? = null
    internal var queueMetadataGeneration: Long = 0L
    internal var tagMutationJob: Job? = null
    internal var playlistJob: Job? = null
    internal var likeJob: Job? = null
    internal var followJob: Job? = null
    internal var followSyncJob: Job? = null
    internal var commentSubmitJob: Job? = null
    internal var nicoruJob: Job? = null
    internal var sessionDetailRefreshJob: Job? = null
    @Volatile internal var activeVideoId: String? = null

    internal fun updatePlayerUiState(transform: (PlayerUiState) -> PlayerUiState) {
        _uiState.update(transform)
    }

    init {
        playbackManager.playbackState
            .onEach { handlePlaybackStateUpdate(it) }
            .launchIn(scope)

        ngPreferencesDataSource.ngConfig
            .onEach { config ->
                val raw = _uiState.value.comments
                val renderItems = withContext(Dispatchers.Default) {
                    DanmakuLayoutEngine.buildRenderItems(CommentNgFilter.filter(raw, config), isPortraitMode = activeVideoId?.startsWith("ss", true) == true)
                }
                _uiState.update { it.copy(ngConfig = config, danmakuRenderItems = renderItems) }
            }.launchIn(scope)

        observeAccountSession()
        libraryRepository.getPlaylists()
            .onEach { playlists -> _uiState.update { it.copy(availablePlaylists = playlists) } }
            .launchIn(scope)
        observePlayerPreferences()
    }

    /** 指定された動画 ID の再生を開始する */
    fun playVideo(
        videoId: String,
        context: Context? = null,
        forceOffline: Boolean = false,
        initialPositionMs: Long? = null,
        queueMode: PlaybackStartQueueMode = PlaybackStartQueueMode.CLEAR_AUTO_AND_PLAYLIST,
    ) {
        playJob?.cancel()
        commentLoadJob?.cancel()
        auxiliaryLoadJob?.cancel()
        tagMutationJob?.cancel()
        sleepTimerManager?.clearPendingVideoEndStop()
        activeVideoId = videoId
        playJob = scope.launch {
            seriesCountdownJob?.cancel()
            seriesCountdownJob = null
            saveCurrentProgress()
            playbackManager.stop()

            var clearedQueue = false
            _uiState.update { current ->
                val (nextState, didClear) = buildPlaybackStartUiState(current, queueMode)
                clearedQueue = didClear
                nextState
            }
            if (clearedQueue) {
                queueMetadataJob?.cancel()
                queueMetadataGeneration++
            }

            if (context != null) {
                playbackManager.ensurePlaybackServiceStarted()
            }

            if (forceOffline) {
                val offline = offlinePlaybackResolver?.resolve(videoId)
                if (offline != null) {
                    PlayerOfflinePlaybackHelper.playOffline(this@PlayerViewModel, offline, initialPositionMs)
                    return@launch
                }
            }
            playOnlineVideo(videoId, context, initialPositionMs)
        }
    }

    private suspend fun playOnlineVideo(videoId: String, context: Context?, initialPositionMs: Long? = null) {
        val guard = currentSessionGuard()
        commentLoadJob = scope.launch { loadCommentsWithTimestamp(videoId, expectedSession = guard) }
        auxiliaryLoadJob = PlayerContentTreeOperations.launchAuxiliaryLoads(
            scope = scope, videoRepository = videoRepository, videoId = videoId, uiState = _uiState,
            isStillCurrent = { activeVideoId == videoId }
        )

        val detailResult = videoRepository.getVideoDetail(videoId, expectedSession = guard)
        if (detailResult.isFailure) {
            val offline = offlinePlaybackResolver?.resolve(videoId)
            if (offline != null) {
                PlayerOfflinePlaybackHelper.playOffline(this@PlayerViewModel, offline, initialPositionMs)
                return
            }
            val error = detailResult.exceptionOrNull()
            _uiState.update { it.copy(isLoading = false, errorMessage = error?.localizedMessage ?: "動画取得失敗") }
            return
        }
        val detail = detailResult.getOrThrow()
        val sessionStillValid = isSessionCurrent(guard)
        _uiState.update {
            it.copy(
                videoDetail = detail,
                isLiked = if (sessionStillValid) detail.isLiked else false,
                likeCount = detail.likeCount,
                isOwnerFollowed = if (sessionStillValid) detail.isOwnerFollowed else false,
            )
        }
        syncOwnerFollowStatus(detail.ownerId)
        enrichTagsWithNicodic(detail.id, detail.tags)

        val qualityPref = PlayerQualityResolver.resolveQualityPreference(context, playerPreferencesDataSource)
        val sessionResult = videoRepository.getStreamSession(videoId = videoId, qualityPreference = qualityPref, expectedSession = currentSessionGuard())
        if (sessionResult.isFailure) {
            val offline = offlinePlaybackResolver?.resolve(videoId)
            if (offline != null) {
                PlayerOfflinePlaybackHelper.playOffline(this@PlayerViewModel, offline, initialPositionMs)
                return
            }
            val error = sessionResult.exceptionOrNull()
            _uiState.update { it.copy(isLoading = false, errorMessage = "HLS取得失敗: ${error?.localizedMessage}") }
            return
        }
        val session = sessionResult.getOrThrow()

        playbackManager.prepareAndPlay(session = session, title = detail.title, artist = detail.ownerName, thumbnailUrl = detail.thumbnailUrl, initialPositionMs = initialPositionMs ?: 0L)
        val isResumeEnabled = playerPreferencesDataSource?.isResumePlaybackEnabled?.first() ?: _uiState.value.isResumePlaybackEnabled
        PlayerResumeHelper.restoreResumePosition(libraryRepository, playbackManager, detail.id, detail.durationSeconds * 1000L, detail.title, detail.ownerName, detail.thumbnailUrl, initialPositionMs, isResumeEnabled)
        _uiState.update { it.copy(isLoading = false) }
    }
    /** オフライン保存を予約・開始する */
    fun downloadCurrentVideo(downloadType: DownloadType = DownloadType.VIDEO_AND_DANMAKU) {
        val d = _uiState.value.videoDetail?.takeUnless { it.isShort } ?: return
        scope.launch {
            offlineDownloadManager?.enqueueDownload(
                videoId = d.id,
                title = d.title,
                durationMs = d.durationSeconds * 1000L,
                ownerName = d.ownerName,
                thumbnailUrl = d.thumbnailUrl,
                downloadType = downloadType
            )
        }
    }
    /** 再生制御 */
    fun togglePlayPause() {
        if (_uiState.value.nextVideoCountdownSeconds != null) {
            cancelNextVideoCountdown()
        }
        playbackManager.togglePlayPause()
    }

    fun seekTo(positionMs: Long) {
        if (_uiState.value.nextVideoCountdownSeconds != null) {
            cancelNextVideoCountdown()
        }
        playbackManager.seekTo(positionMs)
    }
    fun seekBy(deltaMs: Long) = playbackManager.seekBy(deltaMs)
    fun setPlaybackSpeed(speed: Float) { playbackManager.setPlaybackSpeed(speed); _uiState.update { it.copy(playbackSpeed = speed) } }
    fun setSpeed(speed: Float) = setPlaybackSpeed(speed)
    fun setRepeatOne(enabled: Boolean) { playbackManager.setRepeatOne(enabled); _uiState.update { it.copy(isRepeatOne = enabled) } }
    fun toggleSettingsSheet(visible: Boolean) = _uiState.update { it.copy(isSettingsSheetVisible = visible) }

    fun changeQuality(qualityId: String) {
        val detail = _uiState.value.videoDetail ?: return
        val currentPos = _uiState.value.playbackState.currentPositionMs
        scope.launch {
            _uiState.update { it.copy(isLoading = true, selectedQualityId = qualityId) }
            videoRepository.getStreamSession(videoId = detail.id, preferredQualityId = qualityId, expectedSession = currentSessionGuard()).onSuccess { session ->
                playbackManager.prepareAndPlay(session = session, title = detail.title, artist = detail.ownerName, thumbnailUrl = detail.thumbnailUrl)
                playbackManager.seekTo(currentPos)
                _uiState.update { it.copy(isLoading = false) }
            }.onFailure { error ->
                _uiState.update { it.copy(isLoading = false, errorMessage = "画質切替失敗: ${error.localizedMessage}") }
            }
        }
    }

    fun expandPlayer() = _uiState.update { it.copy(displayMode = PlayerDisplayMode.EXPANDED) }
    fun minimizePlayer() = _uiState.update { it.copy(displayMode = PlayerDisplayMode.MINI) }
    fun toggleControlsVisibility() = _uiState.update { it.copy(isControlsVisible = !it.isControlsVisible) }

    fun closePlayer() {
        activeVideoId = null
        seriesCountdownJob?.cancel(); seriesCountdownJob = null
        playJob?.cancel(); commentLoadJob?.cancel(); auxiliaryLoadJob?.cancel()
        queueMetadataJob?.cancel(); queueMetadataGeneration++; tagMutationJob?.cancel()
        sleepTimerManager?.clearPendingVideoEndStop()
        saveCurrentProgress()
        playbackManager.stop()
        _uiState.update {
            it.copy(
                displayMode = PlayerDisplayMode.HIDDEN, videoDetail = null,
                comments = emptyList(), danmakuRenderItems = emptyList(),
                errorMessage = null, isOfflineMode = false, tagEditState = VideoTagEditState(),
                playbackQueue = emptyList(), queueOrigin = PlaybackQueueOrigin.NONE,
                queueVideoSummaries = emptyMap(), nextVideoCountdownSeconds = null,
                isQueueSheetVisible = false, isQueueMetadataLoading = false,
            )
        }
    }

    /** エラー発生時や読み込み失敗時に現在の動画を再試行する */
    fun retryCurrentVideo(context: Context? = null) {
        val videoId = _uiState.value.videoDetail?.id ?: return
        val currentPos = _uiState.value.playbackState.currentPositionMs
        playVideo(videoId, context, initialPositionMs = currentPos, queueMode = PlaybackStartQueueMode.KEEP_EXISTING)
    }

    internal fun saveCurrentProgress() {
        scope.launch {
            PlayerResumeHelper.saveCurrentProgress(libraryRepository, _uiState.value.videoDetail, _uiState.value.playbackState)
        }
    }

    fun setBottomTab(tab: PlayerBottomTab) = _uiState.update { it.copy(selectedBottomTab = tab) }
    fun clearUserFeedbackMessage() = _uiState.update { it.copy(userFeedbackMessage = null) }

    override fun onCleared() {
        val detail = _uiState.value.videoDetail
        val state = _uiState.value.playbackState
        if (detail != null) {
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                PlayerResumeHelper.saveCurrentProgress(libraryRepository, detail, state)
            }
        }
    }
}
