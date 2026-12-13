package com.github.stm7128.hycohyco.ui.player

import com.github.stm7128.hycohyco.domain.model.VideoSummary
import kotlinx.coroutines.launch

/**
 * プレイヤー画面におけるプレイリスト・マイリスト・あとで見る操作
 */
fun PlayerViewModel.toggleAddToPlaylistSheet(visible: Boolean) {
    updatePlayerUiState { it.copy(isAddToPlaylistSheetVisible = visible) }
    if (visible) {
        loadUserMylists()
    }
}

fun PlayerViewModel.loadUserMylists() {
    val guard = currentSessionGuard()
    if (!guard.isLoggedIn) return
    playlistJob?.cancel()
    playlistJob = scope.launch {
        val repo = cloudLibraryRepository ?: return@launch
        repo.getMylists(expectedSession = guard).onSuccess { mylists ->
            if (!isSessionCurrent(guard)) return@launch
            updatePlayerUiState { it.copy(userMylists = mylists) }
        }
    }
}

fun PlayerViewModel.addCurrentVideoToWatchLater() {
    val detail = uiState.value.videoDetail ?: return
    val guard = currentSessionGuard()
    if (!guard.isLoggedIn) return
    playlistJob?.cancel()
    playlistJob = scope.launch {
        val repo = cloudLibraryRepository
        if (repo == null) {
            updatePlayerUiState { it.copy(playlistMessage = "機能が利用できません") }
            return@launch
        }
        repo.addWatchLater(detail.id, expectedSession = guard).fold(
            onSuccess = {
                if (!isSessionCurrent(guard)) return@launch
                updatePlayerUiState { it.copy(playlistMessage = "「あとで見る」に追加しました") }
            },
            onFailure = { error ->
                if (!isSessionCurrent(guard)) return@launch
                updatePlayerUiState { it.copy(playlistMessage = "あとで見る追加失敗: ${error.localizedMessage ?: "エラー"}") }
            }
        )
    }
}

fun PlayerViewModel.addCurrentVideoToMylist(mylistId: Long) {
    val detail = uiState.value.videoDetail ?: return
    val guard = currentSessionGuard()
    if (!guard.isLoggedIn) return
    playlistJob?.cancel()
    playlistJob = scope.launch {
        val repo = cloudLibraryRepository
        if (repo == null) {
            updatePlayerUiState { it.copy(playlistMessage = "機能が利用できません") }
            return@launch
        }
        repo.addMylistItem(mylistId, detail.id, expectedSession = guard).fold(
            onSuccess = {
                if (!isSessionCurrent(guard)) return@launch
                updatePlayerUiState { it.copy(playlistMessage = "マイリストに追加しました") }
            },
            onFailure = { error ->
                if (!isSessionCurrent(guard)) return@launch
                updatePlayerUiState { it.copy(playlistMessage = "マイリスト追加失敗: ${error.localizedMessage ?: "エラー"}") }
            }
        )
    }
}

fun PlayerViewModel.addCurrentVideoToPlaylist(playlistId: String) {
    val detail = uiState.value.videoDetail ?: return
    scope.launch {
        PlayerPlaylistHelper.addVideoToPlaylist(libraryRepository, playlistId, detail)
        updatePlayerUiState { it.copy(playlistMessage = "プレイリストに追加しました") }
    }
}

fun PlayerViewModel.createPlaylistAndAddCurrentVideo(title: String) {
    val detail = uiState.value.videoDetail ?: return
    scope.launch {
        PlayerPlaylistHelper.createAndAdd(libraryRepository, title, detail)
        updatePlayerUiState { it.copy(playlistMessage = "プレイリスト「$title」を作成して追加しました") }
    }
}

fun PlayerViewModel.clearPlaylistMessage() {
    updatePlayerUiState { it.copy(playlistMessage = null) }
}

fun PlayerViewModel.addVideoToWatchLater(
    videoId: String,
    onResult: ((String) -> Unit)? = null,
) {
    val guard = currentSessionGuard()
    if (!guard.isLoggedIn) return
    playlistJob?.cancel()
    playlistJob = scope.launch {
        val repo = cloudLibraryRepository
        if (repo == null) {
            val msg = "機能が利用できません"
            updatePlayerUiState { it.copy(playlistMessage = msg) }
            onResult?.invoke(msg)
            return@launch
        }
        repo.addWatchLater(videoId, expectedSession = guard).fold(
            onSuccess = {
                if (!isSessionCurrent(guard)) return@launch
                val msg = "「あとで見る」に追加しました"
                updatePlayerUiState { it.copy(playlistMessage = msg) }
                onResult?.invoke(msg)
            },
            onFailure = { error ->
                if (!isSessionCurrent(guard)) return@launch
                val msg = "あとで見る追加失敗: ${error.localizedMessage ?: "エラー"}"
                updatePlayerUiState { it.copy(playlistMessage = msg) }
                onResult?.invoke(msg)
            }
        )
    }
}

fun PlayerViewModel.addVideoToMylist(mylistId: Long, videoId: String) {
    val guard = currentSessionGuard()
    if (!guard.isLoggedIn) return
    playlistJob?.cancel()
    playlistJob = scope.launch {
        val repo = cloudLibraryRepository
        if (repo == null) {
            updatePlayerUiState { it.copy(playlistMessage = "機能が利用できません") }
            return@launch
        }
        repo.addMylistItem(mylistId, videoId, expectedSession = guard).fold(
            onSuccess = {
                if (!isSessionCurrent(guard)) return@launch
                updatePlayerUiState { it.copy(playlistMessage = "マイリストに追加しました") }
            },
            onFailure = { error ->
                if (!isSessionCurrent(guard)) return@launch
                updatePlayerUiState { it.copy(playlistMessage = "マイリスト追加失敗: ${error.localizedMessage ?: "エラー"}") }
            }
        )
    }
}

fun PlayerViewModel.addVideoSummaryToPlaylist(playlistId: String, video: VideoSummary) {
    scope.launch {
        PlayerPlaylistHelper.addVideoSummaryToPlaylist(libraryRepository, playlistId, video)
        updatePlayerUiState { it.copy(playlistMessage = "プレイリストに追加しました") }
    }
}

fun PlayerViewModel.createPlaylistAndAddVideoSummary(title: String, video: VideoSummary) {
    scope.launch {
        PlayerPlaylistHelper.createAndAddSummary(libraryRepository, title, video)
        updatePlayerUiState { it.copy(playlistMessage = "プレイリスト「$title」を作成して追加しました") }
    }
}
