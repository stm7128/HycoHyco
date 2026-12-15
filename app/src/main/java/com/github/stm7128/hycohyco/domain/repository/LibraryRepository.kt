package com.github.stm7128.hycohyco.domain.repository

import com.github.stm7128.hycohyco.domain.model.LocalPlaylist
import com.github.stm7128.hycohyco.domain.model.PlaylistVideoItem
import com.github.stm7128.hycohyco.domain.model.SearchHistoryItem
import com.github.stm7128.hycohyco.domain.model.WatchHistoryContentType
import com.github.stm7128.hycohyco.domain.model.WatchHistoryItem
import kotlinx.coroutines.flow.Flow

/**
 * 視聴履歴・ローカルプレイリスト・検索履歴を管理するリポジトリインターフェース
 */
interface LibraryRepository {

    // --- 視聴履歴 ---
    fun getWatchHistory(): Flow<List<WatchHistoryItem>>

    suspend fun getLastPosition(videoId: String): Long

    /** 端末共通テーブルのみの再生位置を返す（0秒保存時の保護用）。 */
    suspend fun getLocalLastPosition(videoId: String): Long = getLastPosition(videoId)

    suspend fun saveWatchProgress(
        videoId: String,
        title: String,
        thumbnailUrl: String,
        durationMs: Long,
        positionMs: Long,
        ownerName: String = "",
    )

    suspend fun saveWatchProgress(
        videoId: String,
        title: String,
        thumbnailUrl: String,
        durationMs: Long,
        positionMs: Long,
        ownerName: String = "",
        contentType: WatchHistoryContentType,
    ) = saveWatchProgress(videoId, title, thumbnailUrl, durationMs, positionMs, ownerName)

    suspend fun deleteWatchHistory(videoId: String)

    /** 指定動画 ID 群の視聴履歴を一括削除し、削除件数を返す。 */
    suspend fun deleteWatchHistories(videoIds: Collection<String>): Int {
        videoIds.distinct().forEach { deleteWatchHistory(it) }
        return videoIds.distinct().size
    }

    suspend fun clearAllWatchHistory()

    /** 指定アカウントの取り込み済みクラウド履歴だけを削除する（端末共通行は残す）。 */
    suspend fun clearImportedWatchHistory(accountId: Long) {}

    // --- ローカルプレイリスト ---
    fun getPlaylists(): Flow<List<LocalPlaylist>>

    suspend fun createPlaylist(title: String): String

    suspend fun deletePlaylist(playlistId: String)

    /** 指定プレイリスト ID 群を一括削除し、削除件数を返す。 */
    suspend fun deletePlaylists(playlistIds: Collection<String>): Int {
        playlistIds.distinct().forEach { deletePlaylist(it) }
        return playlistIds.distinct().size
    }

    /** ローカルプレイリストの名前を変更する。 */
    suspend fun renamePlaylist(playlistId: String, newTitle: String)

    /** ローカルプレイリスト内の動画を指定順に保存する。 */
    suspend fun updatePlaylistOrder(playlistId: String, orderedVideoIds: List<String>)

    fun getPlaylistVideos(playlistId: String): Flow<List<PlaylistVideoItem>>

    suspend fun addVideoToPlaylist(
        playlistId: String,
        videoId: String,
        title: String,
        thumbnailUrl: String,
        durationMs: Long,
        ownerName: String = "",
        viewCounter: Int = 0,
        commentCounter: Int = 0,
        likeCounter: Int = 0,
        mylistCounter: Int = 0
    )

    suspend fun removeVideoFromPlaylist(playlistId: String, videoId: String)

    /** 指定プレイリストから複数動画を一括削除して順序正規化し、削除件数を返す。 */
    suspend fun removeVideosFromPlaylist(playlistId: String, videoIds: Collection<String>): Int {
        videoIds.distinct().forEach { removeVideoFromPlaylist(playlistId, it) }
        return videoIds.distinct().size
    }

    // --- 検索履歴 & ピン留めタグ ---
    fun getSearchHistory(): Flow<List<SearchHistoryItem>>

    suspend fun recordSearch(keyword: String)

    suspend fun togglePinSearch(keyword: String)

    suspend fun deleteSearch(keyword: String)

    suspend fun clearSearchHistory()

    /**
     * バックアップ復元時などに全購読 Flow へデータ更新シグナルを一括送信する
     */
    suspend fun notifyDataChanged()
}
