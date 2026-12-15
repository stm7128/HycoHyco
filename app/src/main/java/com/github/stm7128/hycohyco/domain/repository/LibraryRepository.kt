package com.github.stm7128.hycohyco.domain.repository

import com.github.stm7128.hycohyco.domain.model.LocalPlaylist
import com.github.stm7128.hycohyco.domain.model.PlaylistVideoItem
import com.github.stm7128.hycohyco.domain.model.SearchHistoryItem
import com.github.stm7128.hycohyco.domain.model.WatchHistoryContentType
import com.github.stm7128.hycohyco.domain.model.WatchHistoryDeleteScope
import com.github.stm7128.hycohyco.domain.model.WatchHistoryItem
import kotlinx.coroutines.flow.Flow

/**
 * 視聴履歴・ローカルプレイリスト・検索履歴を管理するリポジトリインターフェース
 */
interface LibraryRepository {

    // --- 視聴履歴 ---
    fun getWatchHistory(): Flow<List<WatchHistoryItem>>

    suspend fun getLastPosition(videoId: String): Long

    suspend fun saveWatchProgress(
        videoId: String,
        title: String,
        thumbnailUrl: String,
        durationMs: Long,
        positionMs: Long,
        ownerName: String = "",
    )

    suspend fun deleteWatchHistory(videoId: String)

    /** 指定動画 ID 群の視聴履歴を一括削除し、削除件数を返す。 */
    suspend fun deleteWatchHistories(videoIds: Collection<String>): Int {
        videoIds.distinct().forEach { deleteWatchHistory(it) }
        return videoIds.distinct().size
    }

    suspend fun clearAllWatchHistory()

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

/**
 * 端末共通履歴のみの再開位置参照・動画種別記録・アカウント別取り込み履歴削除を提供する拡張契約。
 * `Proxy` ベースの既存テストダブルと互換性を保つため `LibraryRepository` から分離する。
 */
interface WatchHistoryLocalProgressStore {
    suspend fun getLocalLastPosition(videoId: String): Long
    suspend fun saveWatchProgressWithType(
        videoId: String,
        title: String,
        thumbnailUrl: String,
        durationMs: Long,
        positionMs: Long,
        ownerName: String = "",
        contentType: WatchHistoryContentType = WatchHistoryContentType.UNKNOWN,
    )
    suspend fun deleteWatchHistoryForScope(videoId: String, scope: WatchHistoryDeleteScope): Boolean
    suspend fun deleteWatchHistoriesForScope(videoIds: Collection<String>, scope: WatchHistoryDeleteScope): Int
    suspend fun clearAllWatchHistoryForScope(scope: WatchHistoryDeleteScope): Boolean
    suspend fun clearImportedWatchHistory(accountId: Long, expectedSessionGeneration: Long? = null): Boolean
}
