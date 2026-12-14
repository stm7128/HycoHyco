package com.github.stm7128.hycohyco.domain.model

/**
 * マイリスト取得時の所有者アクセス区分。
 */
enum class CloudMylistAccessScope {
    /** 自分用一覧などから開く所有マイリスト (`v1/users/me/mylists/{id}` 固定) */
    OWNED,

    /** 投稿者詳細などから開く公開マイリスト (`v2/mylists/{id}` 固定) */
    PUBLIC,

    /** URL・共有などから開く所有者不明のマイリスト */
    UNKNOWN_OWNER,
}

/**
 * サーバーから全件取得する動画コレクションの対象種別。
 */
sealed interface VideoCollectionTarget {
    data object WatchLater : VideoCollectionTarget

    data class Mylist(
        val mylistId: Long,
        val scope: CloudMylistAccessScope,
    ) : VideoCollectionTarget

    data class Series(
        val seriesId: Long,
    ) : VideoCollectionTarget
}

/**
 * コレクション取得結果に付随するメタ情報。
 */
sealed interface CollectionMetadata {
    data object WatchLater : CollectionMetadata

    data class Mylist(
        val mylist: CloudMylist,
        val isOwned: Boolean,
        val isPublicKnown: Boolean,
        val defaultSortOrder: VideoSortOrder? = null,
    ) : CollectionMetadata

    data class Series(
        val series: UserSeries,
    ) : CollectionMetadata
}

/**
 * コレクション内の動画行の利用可否状態。
 */
enum class CollectionVideoAvailability {
    AVAILABLE,
    DELETED,
}

/**
 * コレクション（あとで見る・マイリスト・シリーズ）における管理・表示用の 1 行。
 * 一覧固有の登録 ID と利用可否を保持し、共用キャッシュや永続モデルへは混ぜない。
 */
data class CollectionVideoEntry(
    val video: VideoSummary,
    val cloudItemId: Long? = video.cloudItemId,
    val availability: CollectionVideoAvailability = CollectionVideoAvailability.AVAILABLE,
) {
    val isDeleted: Boolean
        get() = availability == CollectionVideoAvailability.DELETED

    val isPlayable: Boolean
        get() = availability == CollectionVideoAvailability.AVAILABLE && video.contentId.isNotBlank()
}

/**
 * 複数ページを最後まで取得したコレクション結果。
 *
 * @property videos 再生可能な動画一覧（表示順）
 * @property entries 管理・表示用の行一覧（自分の一覧では削除済み行を含む）
 * @property totalCount API が返した総数（欠損時は null）
 * @property excludedCount 空 ID・動画欠損・公開側削除済みなどにより表示対象から除外した行数
 * @property availableSortOrders この入口で選択できる並び順一覧
 */
data class LoadedVideoCollection(
    val target: VideoCollectionTarget,
    val metadata: CollectionMetadata,
    val videos: List<VideoSummary>,
    val requestedSortOrder: VideoSortOrder,
    val appliedSortOrder: VideoSortOrder,
    val availableSortOrders: List<VideoSortOrder>,
    val totalCount: Int? = null,
    val excludedCount: Int = 0,
    val entries: List<CollectionVideoEntry> = videos.map { CollectionVideoEntry(it, it.cloudItemId) },
    val isSortOrderUnspecified: Boolean = false,
) {
    val hasTotalCount: Boolean get() = totalCount != null
}
