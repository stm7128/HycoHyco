package com.github.stm7128.hycohyco.ui.library

import com.github.stm7128.hycohyco.util.safeLogD
import com.github.stm7128.hycohyco.util.safeLogE
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.stm7128.hycohyco.data.download.OfflineDownloadManager
import com.github.stm7128.hycohyco.domain.model.CloudMylist
import com.github.stm7128.hycohyco.domain.model.DownloadDeleteTarget
import com.github.stm7128.hycohyco.domain.model.DownloadStatus
import com.github.stm7128.hycohyco.domain.model.LocalPlaylist
import com.github.stm7128.hycohyco.domain.model.PlaylistVideoItem
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.model.WatchHistoryItem
import com.github.stm7128.hycohyco.domain.repository.AuthRepository
import com.github.stm7128.hycohyco.domain.repository.CloudLibraryRepository
import com.github.stm7128.hycohyco.domain.repository.LibraryRepository
import com.github.stm7128.hycohyco.domain.repository.VideoRepository
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import com.github.stm7128.hycohyco.domain.usecase.SyncWatchHistoryUseCase
import com.github.stm7128.hycohyco.domain.util.suspendRunCatching
import com.github.stm7128.hycohyco.ui.common.BoundedSummaryCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 視聴履歴・ローカルプレイリスト・ダウンロードおよびクラウドライブラリを管理する ViewModel
 */
class LibraryViewModel(
    internal val libraryRepository: LibraryRepository,
    internal val offlineDownloadManager: OfflineDownloadManager? = null,
    private val authRepository: AuthRepository? = null,
    internal val cloudLibraryRepository: CloudLibraryRepository? = null,
    private val videoRepository: VideoRepository? = null,
    accountSessionTracker: AccountSessionTracker? = null,
    requestScope: CoroutineScope? = null,
    internal val syncWatchHistoryUseCase: SyncWatchHistoryUseCase? = null,
) : ViewModel() {

    internal val scope = requestScope ?: viewModelScope
    internal val sessionTracker: AccountSessionTracker =
        accountSessionTracker ?: AccountSessionTracker(authRepository = authRepository, scope = scope)
    internal var lastSessionGeneration: Long? = null
    private val _uiState = MutableStateFlow(LibraryUiState())
    val uiState: StateFlow<LibraryUiState> = _uiState.asStateFlow()
    internal fun updateUiState(transform: (LibraryUiState) -> LibraryUiState) { _uiState.update(transform) }
    internal val videoSummaryCache = BoundedSummaryCache<VideoSummary>()
    private var playlistDetailJob: Job? = null
    internal val playlistEdits = Mutex()
    internal val pendingPlaylistOrders = mutableMapOf<String, List<String>>()
    internal var enrichHistoryJob: Job? = null
    internal var enrichHistoryGeneration: Long = 0L
    internal var enrichPlaylistJob: Job? = null
    internal var enrichPlaylistGeneration: Long = 0L
    internal var cloudHistoryJob: Job? = null
    internal var cloudHistoryRequestId: Long = 0L
    internal var cloudMylistJob: Job? = null
    internal var cloudMylistRequestId: Long = 0L
    internal var cloudMutationJob: Job? = null
    internal var watchHistorySyncJob: Job? = null
    internal var historyTransformJob: Job? = null
    internal var historyTransformGeneration: Long = 0L
    internal val cloudBatchCoordinator = CloudBatchCoordinator()
    init {
        // 視聴履歴の購読 & 最新情報の非同期自動補完
        libraryRepository.getWatchHistory()
            .onEach { history ->
                _uiState.update { it.copy(historyItems = history) }
                recomputeFilteredHistory(history, _uiState.value.watchHistoryQuery)
                enrichHistoryItems(history)
            }
            .launchIn(scope)

        // プレイリスト一覧の購読
        libraryRepository.getPlaylists()
            .onEach { playlists -> _uiState.update { it.copy(playlists = playlists) } }
            .launchIn(scope)

        // オフラインダウンロード一覧の購読
        offlineDownloadManager?.allDownloads
            ?.onEach { downloads ->
                val totalBytes = downloads.sumOf { if (it.status == DownloadStatus.COMPLETED) it.totalSizeBytes else 0L }
                _uiState.update {
                    it.copy(downloads = downloads, totalDownloadSizeBytes = totalBytes)
                }
                if (_uiState.value.watchHistoryQuery.downloadFilter == com.github.stm7128.hycohyco.domain.model.WatchHistoryDownloadFilter.DOWNLOADED_ONLY) {
                    recomputeFilteredHistory(_uiState.value.historyItems, _uiState.value.watchHistoryQuery, downloads)
                }
            }
            ?.launchIn(scope)

        // ログイン・アカウント切替状態の購読
        observeAccountSession()
        // 他画面等によるクラウド一覧変更通知の購読
        observeCloudMutations()
        // 視聴履歴同期の進捗購読
        observeWatchHistorySyncProgress()
    }

    /** サブタブ (履歴 / マイリスト / ダウンロード) を切り替える */
    fun selectSubTab(tab: LibrarySubTab) = switchLibrarySubTab(tab)

    fun deleteDownload(target: DownloadDeleteTarget) { deleteSingleDownload(target) }

    fun deleteHistoryItem(videoId: String, deleteScope: com.github.stm7128.hycohyco.domain.model.WatchHistoryDeleteScope = currentWatchHistoryDeleteScope()) =
        scope.launch { deleteHistoryItemForScope(videoId, deleteScope) }
    fun clearAllHistory(deleteScope: com.github.stm7128.hycohyco.domain.model.WatchHistoryDeleteScope = currentWatchHistoryDeleteScope()) =
        scope.launch { clearAllHistoryForScope(deleteScope) }

    fun openPlaylistDetail(playlist: LocalPlaylist) {
        playlistDetailJob?.cancel()
        if (_uiState.value.activePlaylist?.id != playlist.id) resetSelectionIfIdle()
        _uiState.update { state ->
            state.copy(
                activePlaylist = playlist,
                activePlaylistVideos = if (state.activePlaylist?.id == playlist.id) state.activePlaylistVideos else emptyList()
            )
        }
        playlistDetailJob = libraryRepository.getPlaylistVideos(playlist.id)
            .onEach { videos ->
                if (_uiState.value.activePlaylist?.id == playlist.id && playlist.id !in pendingPlaylistOrders) {
                    _uiState.update { it.copy(activePlaylistVideos = videos) }
                    enrichPlaylistVideos(videos)
                }
            }
            .launchIn(scope)
    }

    private fun enrichHistoryItems(items: List<WatchHistoryItem>) {
        if (videoRepository == null) return
        // キャッシュ済みデータがあれば即時 UI 反映 (0ms)
        if (items.any { videoSummaryCache.containsKey(it.videoId) }) {
            _uiState.update { state ->
                state.copy(historyItems = state.historyItems.map { h ->
                    val s = videoSummaryCache[h.videoId] ?: return@map h
                    h.copy(
                        ownerName = if (s.ownerName.isNotBlank() && !s.ownerName.startsWith("ID:")) s.ownerName else h.ownerName,
                        viewCounter = s.viewCounter, commentCounter = s.commentCounter,
                        likeCounter = s.likeCounter, mylistCounter = s.mylistCounter
                    )
                })
            }
        }

        val targets = items.filter { it.viewCounter <= 0 && !videoSummaryCache.containsKey(it.videoId) }
        safeLogD("LibraryViewModel", "enrichHistoryItems: 全体=${items.size}件, 未取得=${targets.size}件")
        if (targets.isEmpty()) return

        enrichHistoryJob?.cancel()
        val generation = ++enrichHistoryGeneration
        enrichHistoryJob = scope.launch {
            videoRepository.getVideoSummaries(targets.map { it.videoId })
                .onSuccess { summaries ->
                    if (generation != enrichHistoryGeneration) return@onSuccess
                    safeLogD("LibraryViewModel", "履歴スナップショット一括補完成功: ${summaries.size}件取得")
                    summaries.forEach { s -> videoSummaryCache[s.contentId] = s }
                    _uiState.update { state ->
                        state.copy(historyItems = state.historyItems.map { h ->
                            val s = videoSummaryCache[h.videoId] ?: return@map h
                            h.copy(
                                ownerName = if (s.ownerName.isNotBlank() && !s.ownerName.startsWith("ID:")) s.ownerName else h.ownerName,
                                viewCounter = s.viewCounter, commentCounter = s.commentCounter,
                                likeCounter = s.likeCounter, mylistCounter = s.mylistCounter
                            )
                        })
                    }
                }
                .onFailure { error -> safeLogE("LibraryViewModel", "履歴スナップショット一括補完失敗", error) }
        }
    }

    private fun enrichPlaylistVideos(videos: List<PlaylistVideoItem>) {
        if (videoRepository == null) return
        // キャッシュ済みデータがあれば即時 UI 反映 (0ms)
        if (videos.any { videoSummaryCache.containsKey(it.videoId) }) {
            _uiState.update { state ->
                state.copy(activePlaylistVideos = state.activePlaylistVideos.map { p ->
                    val s = videoSummaryCache[p.videoId] ?: return@map p
                    p.copy(
                        ownerName = if (s.ownerName.isNotBlank() && !s.ownerName.startsWith("ID:")) s.ownerName else p.ownerName,
                        viewCounter = s.viewCounter, commentCounter = s.commentCounter,
                        likeCounter = s.likeCounter, mylistCounter = s.mylistCounter
                    )
                })
            }
        }

        val targets = videos.filter { it.viewCounter <= 0 && !videoSummaryCache.containsKey(it.videoId) }
        safeLogD("LibraryViewModel", "enrichPlaylistVideos: 全体=${videos.size}件, 未取得=${targets.size}件")
        if (targets.isEmpty()) return

        enrichPlaylistJob?.cancel()
        val generation = ++enrichPlaylistGeneration
        enrichPlaylistJob = scope.launch {
            videoRepository.getVideoSummaries(targets.map { it.videoId })
                .onSuccess { summaries ->
                    if (generation != enrichPlaylistGeneration) return@onSuccess
                    safeLogD("LibraryViewModel", "プレイリストスナップショット一括補完成功: ${summaries.size}件取得")
                    summaries.forEach { s -> videoSummaryCache[s.contentId] = s }
                    _uiState.update { state ->
                        state.copy(activePlaylistVideos = state.activePlaylistVideos.map { p ->
                            val s = videoSummaryCache[p.videoId] ?: return@map p
                            p.copy(
                                ownerName = if (s.ownerName.isNotBlank() && !s.ownerName.startsWith("ID:")) s.ownerName else p.ownerName,
                                viewCounter = s.viewCounter, commentCounter = s.commentCounter,
                                likeCounter = s.likeCounter, mylistCounter = s.mylistCounter
                            )
                        })
                    }
                }
                .onFailure { error -> safeLogE("LibraryViewModel", "プレイリストスナップショット一括補完失敗", error) }
        }
    }

    fun closePlaylistDetail() {
        playlistDetailJob?.cancel()
        playlistDetailJob = null
        enrichPlaylistJob?.cancel()
        enrichPlaylistJob = null
        resetSelectionIfIdle()
        _uiState.update { it.copy(activePlaylist = null, activePlaylistVideos = emptyList()) }
    }
    fun createPlaylist(title: String) = scope.launch { libraryRepository.createPlaylist(title) }

    fun renamePlaylist(playlistId: String, newTitle: String) {
        val title = newTitle.trim()
        if (title.isEmpty()) return
        scope.launch {
            playlistEdits.withLock {
                suspendRunCatching { libraryRepository.renamePlaylist(playlistId, title) }
                    .onSuccess {
                        _uiState.update { state ->
                            state.copy(
                                playlists = state.playlists.map { if (it.id == playlistId) it.copy(title = title) else it },
                                activePlaylist = state.activePlaylist?.let { if (it.id == playlistId) it.copy(title = title) else it },
                                actionMessage = "プレイリスト名を変更しました"
                            )
                        }
                    }
                    .onFailure { _uiState.update { it.copy(actionMessage = "プレイリスト名を変更できませんでした") } }
            }
        }
    }

    fun movePlaylistVideo(playlistId: String, fromIndex: Int, toIndex: Int) {
        val state = _uiState.value
        if (state.activePlaylist?.id != playlistId) return
        val current = state.activePlaylistVideos
        val reordered = movePlaylistItem(current, fromIndex, toIndex)
        if (reordered === current) return
        val order = reordered.map { it.videoId }
        pendingPlaylistOrders[playlistId] = order
        _uiState.update { it.copy(activePlaylistVideos = reordered) }
        scope.launch {
            playlistEdits.withLock {
                if (pendingPlaylistOrders[playlistId] !== order) return@withLock
                val result = suspendRunCatching { libraryRepository.updatePlaylistOrder(playlistId, order) }
                val saved = suspendRunCatching { libraryRepository.getPlaylistVideos(playlistId).first() }.getOrNull()
                if (pendingPlaylistOrders[playlistId] !== order) return@withLock
                pendingPlaylistOrders.remove(playlistId)
                _uiState.update {
                    it.copy(
                        activePlaylistVideos = if (it.activePlaylist?.id == playlistId) {
                            saved ?: if (result.isSuccess) reordered else current
                        } else {
                            it.activePlaylistVideos
                        },
                        actionMessage = if (result.isFailure) "プレイリストの並び替えを保存できませんでした" else it.actionMessage
                    )
                }
                if (saved != null && _uiState.value.activePlaylist?.id == playlistId) enrichPlaylistVideos(saved)
            }
        }
    }

    fun deletePlaylist(playlistId: String) = scope.launch {
        libraryRepository.deletePlaylist(playlistId)
        if (_uiState.value.activePlaylist?.id == playlistId) closePlaylistDetail()
    }
    fun removeVideoFromPlaylist(playlistId: String, videoId: String) = scope.launch {
        videoSummaryCache.invalidate(videoId)
        libraryRepository.removeVideoFromPlaylist(playlistId, videoId)
    }
}
