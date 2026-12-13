package com.github.stm7128.hycohyco.ui.player

import android.content.Context
import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.stm7128.hycohyco.data.download.OfflineDownloadManager
import com.github.stm7128.hycohyco.data.local.NgPreferencesDataSource
import com.github.stm7128.hycohyco.data.local.PlayerPreferencesDataSource
import com.github.stm7128.hycohyco.domain.model.DownloadType
import com.github.stm7128.hycohyco.domain.model.feedbackMessage
import com.github.stm7128.hycohyco.domain.repository.AuthRepository
import com.github.stm7128.hycohyco.domain.repository.InteractionRepository
import com.github.stm7128.hycohyco.domain.repository.LibraryRepository
import com.github.stm7128.hycohyco.domain.repository.VideoRepository
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import com.github.stm7128.hycohyco.domain.usecase.OfflinePlaybackResolver
import com.github.stm7128.hycohyco.player.PlaybackEngine
import com.github.stm7128.hycohyco.player.PlaybackQueueBridge
import com.github.stm7128.hycohyco.player.model.currentPositionMs
import com.github.stm7128.hycohyco.ui.common.video.VideoTagEditState
import com.github.stm7128.hycohyco.util.safeLogW
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 動画再生画面・ミニプレイヤーおよびコメント弾幕を管理する ViewModel
 */
class PlayerViewModel(
    internal val videoRepository: VideoRepository,
    val playbackManager: PlaybackEngine,
    internal val ngPreferencesDataSource: NgPreferencesDataSource,
    internal val libraryRepository: LibraryRepository,
    internal val playerPreferencesDataSource: PlayerPreferencesDataSource? = null,
    internal val offlinePlaybackResolver: OfflinePlaybackResolver? = null,
    internal val offlineDownloadManager: OfflineDownloadManager? = null,
    internal val interactionRepository: InteractionRepository? = null,
    internal val authRepository: AuthRepository? = null,
    internal val cloudLibraryRepository: com.github.stm7128.hycohyco.domain.repository.CloudLibraryRepository? = null,
    val sleepTimerManager: com.github.stm7128.hycohyco.player.SleepTimerManager? = null,
    accountSessionTracker: AccountSessionTracker? = null,
    internal val commentDraftStore: CommentDraftStore = CommentDraftStore(),
    requestScope: CoroutineScope? = null,
    private val onClearedSaveScope: CoroutineScope? = null,
    internal val isWifiConnected: (() -> Boolean)? = null,
    internal val playbackQueueBridge: PlaybackQueueBridge? = null,
) : ViewModel() {

    internal val scope = requestScope ?: viewModelScope
    internal val sessionTracker: AccountSessionTracker =
        accountSessionTracker ?: AccountSessionTracker(authRepository = authRepository, scope = scope)
    internal var lastSessionGeneration: Long? = null

    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()
    internal val mutableUiState: MutableStateFlow<PlayerUiState>
        get() = _uiState
    internal var seriesCountdownJob: Job? = null
    internal var playJob: Job? = null
    internal var qualityChangeJob: Job? = null
    internal var commentLoadJob: Job? = null
    internal var auxiliaryLoadJob: Job? = null
    internal var danmakuSaveJob: Job? = null
    internal var danmakuRecomputeJob: Job? = null
    internal var danmakuLayoutGeneration: Long = 0L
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
    internal val commentDeleteJobs = mutableSetOf<Job>()
    internal val requestCoordinator = PlaybackRequestCoordinator()
    internal val activeVideoId: String?
        get() = requestCoordinator.activeVideoId

    internal fun updatePlayerUiState(transform: (PlayerUiState) -> PlayerUiState) {
        _uiState.update(transform)
    }

    init {
        playbackManager.playbackState.onEach { handlePlaybackStateUpdate(it) }.launchIn(scope)
        ngPreferencesDataSource.ngConfig.onEach { config ->
            _uiState.update { it.copy(ngConfig = config) }
            launchDanmakuRecompute(targetNgConfig = config, targetSettings = _uiState.value.danmakuSettings)
        }.launchIn(scope)
        observeAccountSession()
        libraryRepository.getPlaylists().onEach { playlists -> _uiState.update { it.copy(availablePlaylists = playlists) } }.launchIn(scope)
        observePlayerPreferences()
        registerQueueBridge()
    }

    /** 指定された動画 ID の再生を開始する */
    fun playVideo(
        videoId: String,
        context: Context? = null,
        forceOffline: Boolean = false,
        initialPositionMs: Long? = null,
        queueMode: PlaybackStartQueueMode = PlaybackStartQueueMode.CLEAR_AUTO_AND_PLAYLIST,
    ) {
        cancelPlaybackScopedJobs()
        sleepTimerManager?.clearPendingVideoEndStop()
        saveCurrentProgress()
        val ticket = requestCoordinator.beginPlayback(
            PlaybackStartRequest(
                videoId = videoId,
                forceOffline = forceOffline,
                initialPositionMs = initialPositionMs,
                queueMode = queueMode,
            )
        )
        playbackManager.beginTransition(
            transitionToken = ticket.playbackGeneration,
            targetVideoId = videoId,
            targetTitle = _uiState.value.queueVideoSummaries[videoId]?.title.orEmpty(),
            targetArtist = _uiState.value.queueVideoSummaries[videoId]?.ownerName.orEmpty(),
            desiredPlayWhenReady = true,
        )
        playJob = scope.launch {
            seriesCountdownJob?.cancel()
            seriesCountdownJob = null

            var clearedQueue = false
            _uiState.update { current ->
                val (nextState, didClear) = buildPlaybackStartUiState(current, queueMode)
                clearedQueue = didClear
                nextState.copy(activeVideoId = videoId, activeCommentDraft = currentCommentDraft(videoId))
            }
            if (clearedQueue) { queueMetadataJob?.cancel(); queueMetadataGeneration++ }
            if (context != null) playbackManager.ensurePlaybackServiceStarted()

            if (forceOffline) {
                val offline = offlinePlaybackResolver?.resolve(videoId)
                if (!requestCoordinator.isPlaybackCurrent(ticket)) return@launch
                if (offline != null) {
                    PlayerOfflinePlaybackHelper.playOffline(
                        this@PlayerViewModel,
                        offline,
                        initialPositionMs,
                        transitionToken = ticket.playbackGeneration,
                        isStillCurrent = { requestCoordinator.isPlaybackCurrent(ticket) },
                        onPrepared = { requestCoordinator.markInitialVideoPrepared(ticket) },
                    )
                    return@launch
                }
            }
            playOnlineVideo(ticket, context, initialPositionMs)
        }
    }

    /** オフライン保存を予約・開始する */
    fun downloadCurrentVideo(downloadType: DownloadType = DownloadType.VIDEO_AND_DANMAKU) {
        val d = _uiState.value.videoDetail?.takeUnless { it.isShort } ?: return
        val manager = offlineDownloadManager ?: run {
            updatePlayerUiState { it.copy(userFeedbackMessage = "ダウンロード機能が利用できません") }
            return
        }
        scope.launch {
            val result = manager.enqueueDownload(
                videoId = d.id,
                title = d.title,
                durationMs = d.durationSeconds * 1000L,
                ownerName = d.ownerName,
                thumbnailUrl = d.thumbnailUrl,
                downloadType = downloadType,
            )
            val successText = if (downloadType == DownloadType.AUDIO_ONLY_AND_DANMAKU) {
                "音声のオフライン保存を開始しました"
            } else {
                "オフライン保存を開始しました"
            }
            updatePlayerUiState { it.copy(userFeedbackMessage = result.feedbackMessage(successText)) }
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

    fun closePlayer() {
        saveCurrentProgress()
        requestCoordinator.closePlayback()
        seriesCountdownJob?.cancel(); seriesCountdownJob = null
        cancelPlaybackScopedJobs()
        queueMetadataJob?.cancel(); queueMetadataGeneration++
        sleepTimerManager?.clearPendingVideoEndStop()
        playbackManager.stop()
        _uiState.update {
            it.copy(
                displayMode = PlayerDisplayMode.HIDDEN, activeVideoId = null, videoDetail = null, selectedQualityId = null,
                comments = emptyList(), danmakuRenderItems = emptyList(),
                recommendVideos = emptyList(), isRecommendLoading = false,
                errorMessage = null, isLoading = false, isOfflineMode = false,
                isLiked = false, likeCount = 0L, isLikeSubmitting = false, likeThanksMessage = null,
                isOwnerFollowed = false, isSelfOwner = false, isFollowSubmitting = false,
                isCommentSubmitting = false, isCommentInputSheetVisible = false,
                activeCommentDraft = CommentDraft(), playlistMessage = null,
                tagEditState = VideoTagEditState(),
                playbackQueue = emptyList(), queueOrigin = PlaybackQueueOrigin.NONE,
                queueVideoSummaries = emptyMap(), nextVideoCountdownSeconds = null,
                isQueueSheetVisible = false, isQueueMetadataLoading = false,
            )
        }
    }

    internal fun cancelPlaybackScopedJobs() {
        playJob?.cancel(); playJob = null
        qualityChangeJob?.cancel(); qualityChangeJob = null
        commentLoadJob?.cancel(); commentLoadJob = null
        auxiliaryLoadJob?.cancel(); auxiliaryLoadJob = null
        tagMutationJob?.cancel(); tagMutationJob = null
        likeJob?.cancel(); likeJob = null
        followJob?.cancel(); followJob = null
        followSyncJob?.cancel(); followSyncJob = null
        commentSubmitJob?.cancel(); commentSubmitJob = null
        nicoruJob?.cancel(); nicoruJob = null
        playlistJob?.cancel(); playlistJob = null
        sessionDetailRefreshJob?.cancel(); sessionDetailRefreshJob = null
        commentDeleteJobs.toList().forEach { it.cancel() }
        commentDeleteJobs.clear()
        danmakuRecomputeJob?.cancel(); danmakuRecomputeJob = null
        danmakuLayoutGeneration++
    }

    fun expandPlayer() = _uiState.update { it.copy(displayMode = PlayerDisplayMode.EXPANDED) }
    fun minimizePlayer() = _uiState.update { it.copy(displayMode = PlayerDisplayMode.MINI) }
    fun toggleControlsVisibility() = _uiState.update { it.copy(isControlsVisible = !it.isControlsVisible) }

    internal fun saveCurrentProgress() {
        val detail = _uiState.value.videoDetail ?: return
        if (requestCoordinator.preparedVideoId != detail.id || playbackManager.isTransitioning) return
        val state = _uiState.value.playbackState
        scope.launch {
            try {
                PlayerResumeHelper.saveCurrentProgress(libraryRepository, detail, state)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                safeLogW("PlayerViewModel", "再生位置の保存に失敗: videoId=${detail.id}", e)
            }
        }
    }

    fun setBottomTab(tab: PlayerBottomTab) = _uiState.update { it.copy(selectedBottomTab = tab) }
    fun clearUserFeedbackMessage() = _uiState.update { it.copy(userFeedbackMessage = null) }

    /** ViewModel 破棄後のベストエフォート保存（viewModelScope 終了後のためアプリ寿命 IO スコープへ委譲し失敗時は警告ログのみ） */
    internal fun persistOnClearedProgress() {
        val detail = _uiState.value.videoDetail ?: return
        if (requestCoordinator.preparedVideoId != detail.id || playbackManager.isTransitioning) return
        val state = _uiState.value.playbackState
        val saveScope = onClearedSaveScope ?: CoroutineScope(SupervisorJob() + Dispatchers.IO)
        saveScope.launch {
            try {
                PlayerResumeHelper.saveCurrentProgress(libraryRepository, detail, state)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                safeLogW("PlayerViewModel", "終了時の再生位置保存に失敗: videoId=${detail.id}", e)
            }
        }
    }

    override fun onCleared() {
        playbackQueueBridge?.detachNavigator(this)
        persistOnClearedProgress()
    }
}
