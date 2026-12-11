package com.github.stm7128.hycohyco.ui.library

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.stm7128.hycohyco.data.download.OfflineDownloadManager
import com.github.stm7128.hycohyco.domain.model.CloudMylist
import com.github.stm7128.hycohyco.domain.model.DownloadStatus
import com.github.stm7128.hycohyco.domain.model.DownloadType
import com.github.stm7128.hycohyco.domain.model.LocalPlaylist
import com.github.stm7128.hycohyco.domain.model.PlaylistVideoItem
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.model.WatchHistoryItem
import com.github.stm7128.hycohyco.domain.repository.AuthRepository
import com.github.stm7128.hycohyco.domain.repository.CloudLibraryRepository
import com.github.stm7128.hycohyco.domain.repository.LibraryRepository
import com.github.stm7128.hycohyco.domain.repository.VideoRepository
import com.github.stm7128.hycohyco.domain.util.suspendRunCatching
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
import java.util.concurrent.ConcurrentHashMap

/**
 * 視聴履歴・ローカルプレイリスト・ダウンロードおよびクラウドライブラリを管理する ViewModel
 */
class LibraryViewModel(
    private val libraryRepository: LibraryRepository,
    private val offlineDownloadManager: OfflineDownloadManager? = null,
    private val authRepository: AuthRepository? = null,
    internal val cloudLibraryRepository: CloudLibraryRepository? = null,
    private val videoRepository: VideoRepository? = null,
    requestScope: CoroutineScope? = null
) : ViewModel() {

    private val scope = requestScope ?: viewModelScope
    private val _uiState = MutableStateFlow(LibraryUiState())
    val uiState: StateFlow<LibraryUiState> = _uiState.asStateFlow()

    internal fun updateUiState(transform: (LibraryUiState) -> LibraryUiState) {
        _uiState.update(transform)
    }

    // 重複通信を防止する動画詳細メモリキャッシュ
    private val videoSummaryCache = ConcurrentHashMap<String, VideoSummary>()

    // 重複購読・通信を防止する Job 管理
    private var playlistDetailJob: Job? = null
    private val playlistEdits = Mutex()
    private val pendingPlaylistOrders = mutableMapOf<String, List<String>>()
    private var enrichHistoryJob: Job? = null
    private var enrichPlaylistJob: Job? = null
    internal var cloudHistoryJob: Job? = null
    internal var cloudMylistJob: Job? = null

    init {
        // 視聴履歴の購読 & 最新情報の非同期自動補完
        libraryRepository.getWatchHistory()
            .onEach { history ->
                _uiState.update { it.copy(historyItems = history) }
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
            }
            ?.launchIn(viewModelScope)

        // ログイン状態の購読
        authRepository?.userSession
            ?.onEach { session ->
                val wasLoggedIn = _uiState.value.isUserLoggedIn
                _uiState.update { it.copy(isUserLoggedIn = session.isLoggedIn) }
                if (session.isLoggedIn && (!wasLoggedIn || _uiState.value.selectedSubTab == LibrarySubTab.MYLIST)) {
                    refreshCloudData()
                }
                if (session.isLoggedIn && !wasLoggedIn) {
                    refreshSelectedHistoryIfCloud()
                }
            }
            ?.launchIn(viewModelScope)
    }

    /** サブタブ (履歴 / マイリスト / ダウンロード) を切り替える */
    fun selectSubTab(tab: LibrarySubTab) {
        if (_uiState.value.selectedSubTab != tab) {
            cloudHistoryJob?.cancel()
            cloudMylistJob?.cancel()
        }
        _uiState.update { it.copy(selectedSubTab = tab, activePlaylist = null, activeCloudMylist = null) }
        if (tab == LibrarySubTab.MYLIST && _uiState.value.isUserLoggedIn) {
            refreshCloudData()
        } else if (tab == LibrarySubTab.HISTORY && _uiState.value.isUserLoggedIn) {
            loadHistoryTabIfNeeded(_uiState.value.selectedHistorySubTab)
        }
    }

    fun deleteDownload(videoId: String) = offlineDownloadManager?.deleteDownload(videoId)

    fun enqueueBatchDownloads(videos: List<VideoSummary>, downloadType: DownloadType) {
        val manager = offlineDownloadManager ?: return
        scope.launch {
            val result = manager.enqueueBatch(videos, uiState.value.downloads, downloadType)
            updateUiState { it.copy(actionMessage = result.actionMessage()) }
        }
    }

    fun deleteHistoryItem(videoId: String) = viewModelScope.launch { libraryRepository.deleteWatchHistory(videoId) }
    fun clearAllHistory() = viewModelScope.launch { libraryRepository.clearAllWatchHistory() }

    fun openPlaylistDetail(playlist: LocalPlaylist) {
        playlistDetailJob?.cancel()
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
        Log.d("LibraryViewModel", "enrichHistoryItems: 全体=${items.size}件, 未取得=${targets.size}件")
        if (targets.isEmpty()) return

        enrichHistoryJob?.cancel()
        enrichHistoryJob = viewModelScope.launch {
            videoRepository.getVideoSummaries(targets.map { it.videoId })
                .onSuccess { summaries ->
                    Log.d("LibraryViewModel", "履歴スナップショット一括補完成功: ${summaries.size}件取得")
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
                .onFailure { error -> Log.e("LibraryViewModel", "履歴スナップショット一括補完失敗", error) }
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
        Log.d("LibraryViewModel", "enrichPlaylistVideos: 全体=${videos.size}件, 未取得=${targets.size}件")
        if (targets.isEmpty()) return

        enrichPlaylistJob?.cancel()
        enrichPlaylistJob = viewModelScope.launch {
            videoRepository.getVideoSummaries(targets.map { it.videoId })
                .onSuccess { summaries ->
                    Log.d("LibraryViewModel", "プレイリストスナップショット一括補完成功: ${summaries.size}件取得")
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
                .onFailure { error -> Log.e("LibraryViewModel", "プレイリストスナップショット一括補完失敗", error) }
        }
    }

    fun closePlaylistDetail() {
        playlistDetailJob?.cancel()
        playlistDetailJob = null
        enrichPlaylistJob?.cancel()
        enrichPlaylistJob = null
        _uiState.update { it.copy(activePlaylist = null, activePlaylistVideos = emptyList()) }
    }
    fun createPlaylist(title: String) = viewModelScope.launch { libraryRepository.createPlaylist(title) }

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

    fun deletePlaylist(playlistId: String) = viewModelScope.launch {
        libraryRepository.deletePlaylist(playlistId)
        if (_uiState.value.activePlaylist?.id == playlistId) closePlaylistDetail()
    }
    fun removeVideoFromPlaylist(playlistId: String, videoId: String) = viewModelScope.launch {
        libraryRepository.removeVideoFromPlaylist(playlistId, videoId)
    }
}
