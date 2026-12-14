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
 * 複数ページを最後まで取得したコレクション結果。
 *
 * @property videos 除外・重複整理後の表示順動画一覧
 * @property totalCount API が返した総数（欠損時は null）
 * @property excludedCount 空 ID・動画欠損などにより表示対象から除外した行数
 * @property availableSortOrders この入口で選択できる並び順一覧
 * @property hasDuplicateShortfall ページ跨ぎ重複により表示件数と除外件数の和が総数未満になったか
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
    val hasDuplicateShortfall: Boolean = false,
) {
    val hasTotalCount: Boolean get() = totalCount != null
}
