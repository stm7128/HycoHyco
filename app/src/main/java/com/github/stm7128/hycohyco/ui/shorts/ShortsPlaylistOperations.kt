package com.github.stm7128.hycohyco.ui.shorts

import kotlinx.coroutines.launch

/**
 * ショート動画におけるプレイリスト・マイリスト・あとで見る保存操作拡張
 */
fun ShortsViewModel.togglePlaylistSheet(visible: Boolean) {
    updateUiState { it.copy(isPlaylistSheetVisible = visible) }
    val guard = currentSessionGuard()
    if (visible && userMylistsSessionGeneration != guard.generation) {
        playlistLoadJob?.cancel()
        playlistLoadJob = scope.launch {
            cloudLibraryRepository?.getMylists(expectedSession = guard)?.onSuccess { mylists ->
                if (!isSessionCurrent(guard)) return@launch
                userMylistsSessionGeneration = guard.generation
                updateUiState { it.copy(userMylists = mylists) }
            }
        }
    }
}

fun ShortsViewModel.addToWatchLater() {
    val detail = uiState.value.activeDetail ?: return
    val guard = currentSessionGuard()
    scope.launch {
        val result = cloudLibraryRepository?.addWatchLater(detail.id, expectedSession = guard)
        if (!isSessionCurrent(guard)) return@launch
        updateUiState {
            it.copy(feedbackMessage = if (result?.isSuccess == true) "「あとで見る」に追加しました" else "追加に失敗しました")
        }
    }
}

fun ShortsViewModel.addToMylist(mylistId: Long) {
    val detail = uiState.value.activeDetail ?: return
    val guard = currentSessionGuard()
    scope.launch {
        val result = cloudLibraryRepository?.addMylistItem(mylistId, detail.id, expectedSession = guard)
        if (!isSessionCurrent(guard)) return@launch
        updateUiState {
            it.copy(feedbackMessage = if (result?.isSuccess == true) "マイリストに追加しました" else "追加に失敗しました")
        }
    }
}

fun ShortsViewModel.addToLocalPlaylist(playlistId: String) {
    val detail = uiState.value.activeDetail ?: return
    scope.launch {
        libraryRepository.addVideoToPlaylist(
            playlistId = playlistId, videoId = detail.id, title = detail.title,
            thumbnailUrl = detail.thumbnailUrl, durationMs = detail.durationSeconds * 1000L,
            ownerName = detail.ownerName, viewCounter = detail.viewCount.toInt(),
            commentCounter = detail.commentCount.toInt(), likeCounter = detail.likeCount.toInt(),
            mylistCounter = detail.mylistCount.toInt(),
        )
        updateUiState { it.copy(feedbackMessage = "プレイリストに追加しました") }
    }
}

fun ShortsViewModel.createPlaylistAndAdd(title: String) {
    val detail = uiState.value.activeDetail ?: return
    if (title.isBlank()) return
    scope.launch {
        val newId = libraryRepository.createPlaylist(title.trim())
        libraryRepository.addVideoToPlaylist(
            playlistId = newId, videoId = detail.id, title = detail.title,
            thumbnailUrl = detail.thumbnailUrl, durationMs = detail.durationSeconds * 1000L,
            ownerName = detail.ownerName, viewCounter = detail.viewCount.toInt(),
            commentCounter = detail.commentCount.toInt(), likeCounter = detail.likeCount.toInt(),
            mylistCounter = detail.mylistCount.toInt(),
        )
        updateUiState { it.copy(feedbackMessage = "「${title.trim()}」に保存しました") }
    }
}
