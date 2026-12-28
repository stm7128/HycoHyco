package com.github.stm7128.hycohyco.ui.player

import android.content.Context
import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.stm7128.hycohyco.data.download.OfflineDownloadManager
import com.github.stm7128.hycohyco.data.local.NgPreferencesDataSource
import com.github.stm7128.hycohyco.data.local.PlayerPreferencesDataSource
import com.github.stm7128.hycohyco.data.repository.PlaybackStatsRecorder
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
import com.github.stm7128.hycohyco.ui.common.video.VideoTagEditState
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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
    internal val playbackStatsRecorder: PlaybackStatsRecorder? = null,
    internal val danmakuDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {

    internal val scope = requestScope ?: viewModelScope
    internal val sessionTracker: AccountSessionTracker =
        accountSessionTracker ?: AccountSessionTracker(authRepository = authRepository, scope = scope)
    internal var lastSessionGeneration: Long? = null

    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()
    /** 200ms 更新のライブ再生状態。最上位 `uiState` の再コンポジションを避け、末端 UI で直接購読する。 */
    val playbackState: StateFlow<com.github.stm7128.hycohyco.player.model.PlaybackState>
        get() = playbackManager.playbackState
    internal val mutableUiState: MutableStateFlow<PlayerUiState>
        get() = _uiState
    internal var seriesCountdownJob: Job? = null
    internal var playJob: Job? = null
    internal var qualityChangeJob: Job? = null
    internal var commentLoadJob: Job? = null
    internal val commentLoadGeneration = AtomicLong(0L)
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
    internal var storyboardLoadJob: Job? = null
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
        registerExternalStopHandler()
    }

    /** 指定された動画 ID の再生を開始する */
    fun playVideo(
        videoId: String,
        context: Context? = null,
        forceOffline: Boolean = false,
        initialPositionMs: Long? = null,
        queueMode: PlaybackStartQueueMode = PlaybackStartQueueMode.CLEAR_AUTO_AND_PLAYLIST,
        isRetry: Boolean = false,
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
        val bridgeEpoch = playbackQueueBridge?.beginOwnerPlayback(this)
        playbackManager.beginTransition(
            transitionToken = ticket.playbackGeneration,
            targetVideoId = videoId,
            targetTitle = _uiState.value.queueVideoSummaries[videoId]?.title.orEmpty(),
            targetArtist = _uiState.value.queueVideoSummaries[videoId]?.ownerName.orEmpty(),
            desiredPlayWhenReady = true,
            isRetry = isRetry,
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
            if (requestCoordinator.isPlaybackCurrent(ticket)) {
                syncQueueBridgeAvailability(bridgeEpoch)
            }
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

    /** ストーリーボードのスプライトシート画像バイト列を取得する（401/403 は再取得判定用に通知）。 */
    suspend fun loadStoryboardSheetBytes(sheetUrl: String, domandBidCookie: String): ByteArray? =
        videoRepository.fetchStoryboardSheetBytes(sheetUrl, domandBidCookie)
            .onFailure { e ->
                val host = runCatching { java.net.URI(sheetUrl).host }.getOrNull().orEmpty()
                com.github.stm7128.hycohyco.util.safeLogW("Storyboard", "シート取得失敗 host=$host (${e.javaClass.simpleName}: ${e.message})")
                if (e is com.github.stm7128.hycohyco.data.api.NicoApiException && (e.statusCode == 401 || e.statusCode == 403)) {
                    throw StoryboardAuthException(e.statusCode, e.message)
                }
            }
            .getOrNull()

    /** 認証失効時に現在動画のストーリーボードマニフェストを 1 回だけ再取得する。 */
    suspend fun refreshStoryboardIfCurrent(videoId: String): com.github.stm7128.hycohyco.domain.model.VideoStoryboard? {
        val guard = currentSessionGuard()
        val refreshed = try {
            videoRepository.getVideoStoryboard(videoId, expectedSession = guard).getOrNull()
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { null } ?: return null
        if (!isSessionCurrent(guard) || activeVideoId != videoId || uiState.value.isOfflineMode) return null
        updatePlayerUiState { it.copy(storyboard = refreshed) }
        return refreshed
    }
    fun setPlaybackSpeed(speed: Float) { playbackManager.setPlaybackSpeed(speed); _uiState.update { it.copy(playbackSpeed = speed) } }
    fun setSpeed(speed: Float) = setPlaybackSpeed(speed)
    fun setRepeatOne(enabled: Boolean) { playbackManager.setRepeatOne(enabled); _uiState.update { it.copy(isRepeatOne = enabled) } }
    fun toggleSettingsSheet(visible: Boolean) = _uiState.update { it.copy(isSettingsSheetVisible = visible) }

    fun closePlayer() {
        saveCurrentProgress()
        resetPlaybackRequestsAndTimers()
        playbackManager.stop()
        _uiState.update(::buildClosedPlayerUiState)
    }

    internal fun cancelPlaybackScopedJobs() {
        playJob?.cancel(); playJob = null
        qualityChangeJob?.cancel(); qualityChangeJob = null
        commentLoadJob?.cancel(); commentLoadJob = null
        commentLoadGeneration.incrementAndGet()
        auxiliaryLoadJob?.cancel(); auxiliaryLoadJob = null
        tagMutationJob?.cancel(); tagMutationJob = null
        likeJob?.cancel(); likeJob = null
        followJob?.cancel(); followJob = null
        followSyncJob?.cancel(); followSyncJob = null
        commentSubmitJob?.cancel(); commentSubmitJob = null
        nicoruJob?.cancel(); nicoruJob = null
        playlistJob?.cancel(); playlistJob = null
        sessionDetailRefreshJob?.cancel(); sessionDetailRefreshJob = null
        storyboardLoadJob?.cancel(); storyboardLoadJob = null
        commentDeleteJobs.toList().forEach { it.cancel() }
        commentDeleteJobs.clear()
        danmakuRecomputeJob?.cancel(); danmakuRecomputeJob = null
        danmakuLayoutGeneration++
    }

    fun expandPlayer() = _uiState.update { it.copy(displayMode = PlayerDisplayMode.EXPANDED) }
    fun minimizePlayer() = _uiState.update { it.copy(displayMode = PlayerDisplayMode.MINI) }
    fun toggleControlsVisibility() = _uiState.update { it.copy(isControlsVisible = !it.isControlsVisible) }

    internal fun saveCurrentProgress() =
        saveProgressWithSnapshot(scope, "再生位置の保存に失敗")

    fun setBottomTab(tab: PlayerBottomTab) = _uiState.update { it.copy(selectedBottomTab = tab) }
    fun clearUserFeedbackMessage() = _uiState.update { it.copy(userFeedbackMessage = null) }

    /** ViewModel 破棄後のベストエフォート保存（viewModelScope 終了後のためアプリ寿命 IO スコープへ委譲し失敗時は警告ログのみ） */
    internal fun persistOnClearedProgress() =
        persistProgressWithFallbackScope(onClearedSaveScope)

    override fun onCleared() {
        playbackQueueBridge?.detachNavigator(this)
        playbackManager.detachExternalStopHandler(this)
        persistOnClearedProgress()
        if (playbackManager.isTransitioning) {
            playbackManager.abortTransition(requestCoordinator.currentPlaybackGeneration)
        }
    }
}
