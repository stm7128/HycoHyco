package com.github.stm7128.hycohyco.ui.library

import com.github.stm7128.hycohyco.domain.model.CloudLikeHistoryItem
import com.github.stm7128.hycohyco.domain.model.CloudMylist
import com.github.stm7128.hycohyco.domain.model.CloudWatchHistoryItem
import com.github.stm7128.hycohyco.domain.model.CollectionVideoEntry
import com.github.stm7128.hycohyco.domain.model.DownloadedVideoItem
import com.github.stm7128.hycohyco.domain.model.LocalPlaylist
import com.github.stm7128.hycohyco.domain.model.NicoruHistoryItem
import com.github.stm7128.hycohyco.domain.model.PlaylistVideoItem
import com.github.stm7128.hycohyco.domain.model.VideoSortOrder
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.model.WatchHistoryItem
import com.github.stm7128.hycohyco.domain.model.WatchHistoryQuery
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncProgress
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncSummary

/**
 * ライブラリ画面内の大分類タブ種別
 */
enum class LibrarySubTab(val title: String) {
    HISTORY("履歴"),
    MYLIST("マイリスト"),
    DOWNLOADS("ダウンロード")
}

/**
 * 「履歴」サブタブ内の種別 (端末ローカル ＋ アカウント公式履歴4種)
 */
enum class HistorySubTab(val title: String) {
    LOCAL("端末履歴"),
    CLOUD_WATCH("視聴"),
    CLOUD_LIKE("いいね！"),
    CLOUD_NICORU_PASSIVE("ニコられた"),
    CLOUD_NICORU_ACTIVE("ニコった")
}

/**
 * 「マイリスト」タブ内のサブタブ種別 (ローカル / あとで見る / 公式マイリスト)
 */
enum class MylistSubTab(val title: String) {
    LOCAL("ローカル"),
    WATCH_LATER("あとで見る"),
    CLOUD_MYLIST("マイリスト")
}

/**
 * 失敗したコレクション取得要求の記録（「更新」と「再試行」を分離するために保持する）。
 */
data class FailedCloudCollectionRequest(
    val detailId: Long? = null,
    val sessionGeneration: Long,
    val sortOrder: VideoSortOrder?,
)

/**
 * ライブラリ画面の UI 状態
 */
data class LibraryUiState(
    val selectedSubTab: LibrarySubTab = LibrarySubTab.HISTORY,
    val selectedHistorySubTab: HistorySubTab = HistorySubTab.LOCAL,
    val historyItems: List<WatchHistoryItem> = emptyList(),
    val playlists: List<LocalPlaylist> = emptyList(),
    val downloads: List<DownloadedVideoItem> = emptyList(),
    val totalDownloadSizeBytes: Long = 0L,
    val activePlaylist: LocalPlaylist? = null,
    val activePlaylistVideos: List<PlaylistVideoItem> = emptyList(),
    val isLoading: Boolean = false,
    val isUserLoggedIn: Boolean = false,
    val sessionGeneration: Long = 0L,
    val selectedMylistSubTab: MylistSubTab = MylistSubTab.LOCAL,
    val watchLaterVideos: List<VideoSummary> = emptyList(),
    val watchLaterEntries: List<CollectionVideoEntry> = emptyList(),
    val watchLaterSort: VideoSortOrder = VideoSortOrder.ADDED_AT_DESC,
    val cloudWatchLaterExcludedCount: Int = 0,
    val watchLaterHasLoaded: Boolean = false,
    val cloudMylists: List<CloudMylist> = emptyList(),
    val cloudMylistsHasLoaded: Boolean = false,
    val activeCloudMylist: CloudMylist? = null,
    val activeCloudMylistVideos: List<VideoSummary> = emptyList(),
    val activeCloudMylistEntries: List<CollectionVideoEntry> = emptyList(),
    val cloudMylistDetailSort: VideoSortOrder = VideoSortOrder.ADDED_AT_DESC,
    val cloudMylistExcludedCount: Int = 0,
    val isCloudLoading: Boolean = false,
    val watchLaterError: String? = null,
    val cloudMylistsError: String? = null,
    val cloudMylistDetailError: String? = null,
    val failedWatchLaterRequest: FailedCloudCollectionRequest? = null,
    val failedCloudMylistRequest: FailedCloudCollectionRequest? = null,

    // クラウド視聴履歴 (/v2/users/me/watch/history)
    val cloudWatchItems: List<CloudWatchHistoryItem> = emptyList(),
    val cloudWatchNextCursor: String? = null,
    val cloudWatchHasLoaded: Boolean = false,
    val isCloudWatchLoading: Boolean = false,
    val isCloudWatchLoadingMore: Boolean = false,
    val cloudWatchError: String? = null,
    val cloudWatchLoadMoreError: String? = null,

    // いいね！履歴 (/v1/users/me/likes)
    val cloudLikeItems: List<CloudLikeHistoryItem> = emptyList(),
    val cloudLikePage: Int = 1,
    val cloudLikeHasMore: Boolean = false,
    val cloudLikeHasLoaded: Boolean = false,
    val isCloudLikeLoading: Boolean = false,
    val isCloudLikeLoadingMore: Boolean = false,
    val cloudLikeError: String? = null,
    val cloudLikeLoadMoreError: String? = null,

    // ニコられた履歴 (/v1/users/me/nicoru/receive)
    val nicoruPassiveItems: List<NicoruHistoryItem> = emptyList(),
    val nicoruPassiveNextCursor: String? = null,
    val nicoruPassiveTotalCount: Int? = null,
    val nicoruByVideoOwner: Boolean = false,
    val nicoruPassiveHasLoaded: Boolean = false,
    val isNicoruPassiveLoading: Boolean = false,
    val isNicoruPassiveLoadingMore: Boolean = false,
    val nicoruPassiveError: String? = null,
    val nicoruPassiveLoadMoreError: String? = null,

    // ニコった履歴 (/v1/users/me/nicoru/send)
    val nicoruActiveItems: List<NicoruHistoryItem> = emptyList(),
    val nicoruActiveNextCursor: String? = null,
    val nicoruActiveHasLoaded: Boolean = false,
    val isNicoruActiveLoading: Boolean = false,
    val isNicoruActiveLoadingMore: Boolean = false,
    val nicoruActiveError: String? = null,
    val nicoruActiveLoadMoreError: String? = null,
    val cloudRateLimitUntilMs: Map<LibrarySelectionScope, Long> = emptyMap(),
    val suppressedAutoReloadScopes: Set<LibrarySelectionScope> = emptySet(),
    val dirtyCloudScopes: Set<LibrarySelectionScope> = emptySet(),
    val cloudScopeDirtyVersion: Map<LibrarySelectionScope, Long> = emptyMap(),
    val dirtyCloudMylists: Boolean = false,
    val dirtyCloudMylistsVersion: Long = 0L,
    val selectionState: LibrarySelectionState = LibrarySelectionState(),
    val actionMessage: String? = null,
    val watchHistorySyncProgress: WatchHistorySyncProgress = WatchHistorySyncProgress(),
    val watchHistorySyncSummary: WatchHistorySyncSummary? = null,
    val currentAccountId: Long? = null,
    val currentAccountName: String = "",
    val watchHistoryQuery: WatchHistoryQuery = WatchHistoryQuery(),
    val filteredHistoryItems: List<WatchHistoryItem> = emptyList(),
    val watchHistoryQueryVersion: Long = 0L,
) {
    val displayWatchLaterEntries: List<CollectionVideoEntry>
        get() = watchLaterEntries.ifEmpty { watchLaterVideos.map { CollectionVideoEntry(it, it.cloudItemId) } }

    val displayCloudMylistEntries: List<CollectionVideoEntry>
        get() = activeCloudMylistEntries.ifEmpty { activeCloudMylistVideos.map { CollectionVideoEntry(it, it.cloudItemId) } }

    internal fun markCloudScopeDirty(scope: LibrarySelectionScope): LibraryUiState = copy(
        dirtyCloudScopes = dirtyCloudScopes + scope,
        cloudScopeDirtyVersion = cloudScopeDirtyVersion + (scope to ((cloudScopeDirtyVersion[scope] ?: 0L) + 1L)),
    )

    internal fun clearCloudScopeDirtyIfVersion(scope: LibrarySelectionScope, expectedVersion: Long): LibraryUiState =
        if ((cloudScopeDirtyVersion[scope] ?: 0L) == expectedVersion) {
            copy(dirtyCloudScopes = dirtyCloudScopes - scope)
        } else {
            this
        }

    internal fun markMylistsDirty(): LibraryUiState = copy(
        dirtyCloudMylists = true,
        dirtyCloudMylistsVersion = dirtyCloudMylistsVersion + 1L,
    )

    internal fun clearMylistsDirtyIfVersion(expectedVersion: Long): LibraryUiState =
        if (dirtyCloudMylistsVersion == expectedVersion) {
            copy(dirtyCloudMylists = false)
        } else {
            this
        }
}
