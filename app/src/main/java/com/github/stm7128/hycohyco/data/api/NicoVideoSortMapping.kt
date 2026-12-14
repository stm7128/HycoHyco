package com.github.stm7128.hycohyco.data.api

import com.github.stm7128.hycohyco.domain.model.VideoSortOrder

/**
 * ニコニコ API へ送信する並び替えクエリ文字列の組。
 */
internal data class NicoApiSortParam(
    val sortKey: String,
    val sortOrder: String,
)

/**
 * 投稿者動画・ショート API (`v3/users/{userId}/videos`) で検証済みの並び順を
 * API パラメーターへ変換する。未対応の並び順には `null` を返す。
 */
internal fun VideoSortOrder.toUserVideoApiSortOrNull(): NicoApiSortParam? = when (this) {
    VideoSortOrder.REGISTERED_AT_DESC -> NicoApiSortParam("registeredAt", "desc")
    VideoSortOrder.REGISTERED_AT_ASC -> NicoApiSortParam("registeredAt", "asc")
    VideoSortOrder.VIEW_COUNT_DESC -> NicoApiSortParam("viewCount", "desc")
    VideoSortOrder.VIEW_COUNT_ASC -> NicoApiSortParam("viewCount", "asc")
    VideoSortOrder.COMMENT_TIME_DESC -> NicoApiSortParam("lastCommentTime", "desc")
    VideoSortOrder.COMMENT_TIME_ASC -> NicoApiSortParam("lastCommentTime", "asc")
    VideoSortOrder.COMMENT_COUNT_DESC -> NicoApiSortParam("commentCount", "desc")
    VideoSortOrder.COMMENT_COUNT_ASC -> NicoApiSortParam("commentCount", "asc")
    VideoSortOrder.LIKE_COUNT_DESC -> NicoApiSortParam("likeCount", "desc")
    VideoSortOrder.LIKE_COUNT_ASC -> NicoApiSortParam("likeCount", "asc")
    VideoSortOrder.MYLIST_COUNT_DESC -> NicoApiSortParam("mylistCount", "desc")
    VideoSortOrder.MYLIST_COUNT_ASC -> NicoApiSortParam("mylistCount", "asc")
    VideoSortOrder.DURATION_DESC -> NicoApiSortParam("duration", "desc")
    VideoSortOrder.DURATION_ASC -> NicoApiSortParam("duration", "asc")
    VideoSortOrder.ADDED_AT_DESC,
    VideoSortOrder.ADDED_AT_ASC,
    VideoSortOrder.TITLE_ASC,
    VideoSortOrder.TITLE_DESC,
    VideoSortOrder.MEMO_ASC,
    VideoSortOrder.MEMO_DESC -> null
}

/**
 * 公式マイリスト API（自分用 `v1`・公開 `v2` 共通）向けの並び替えクエリ文字列へ変換する。
 * メモ軸は公式仕様どおり `mylistComment` を使用する。
 */
internal fun VideoSortOrder.toMylistApiSort(): NicoApiSortParam = when (this) {
    VideoSortOrder.ADDED_AT_DESC -> NicoApiSortParam("addedAt", "desc")
    VideoSortOrder.ADDED_AT_ASC -> NicoApiSortParam("addedAt", "asc")
    VideoSortOrder.TITLE_ASC -> NicoApiSortParam("title", "asc")
    VideoSortOrder.TITLE_DESC -> NicoApiSortParam("title", "desc")
    VideoSortOrder.MEMO_ASC -> NicoApiSortParam("mylistComment", "asc")
    VideoSortOrder.MEMO_DESC -> NicoApiSortParam("mylistComment", "desc")
    else -> requireNotNull(toUserVideoApiSortOrNull())
}

/**
 * 公式「あとで見る」API (`v1/users/me/watch-later`) 向けの並び替えクエリ文字列へ変換する。
 * メモ軸は公式仕様どおり `memo` を使用する。
 */
internal fun VideoSortOrder.toWatchLaterApiSort(): NicoApiSortParam = when (this) {
    VideoSortOrder.MEMO_ASC -> NicoApiSortParam("memo", "asc")
    VideoSortOrder.MEMO_DESC -> NicoApiSortParam("memo", "desc")
    else -> toMylistApiSort()
}

/**
 * マイリスト設定の `defaultSortKey` / `defaultSortOrder` を [VideoSortOrder] へ変換する。
 */
internal fun parseMylistDefaultSortOrder(sortKey: String?, sortOrder: String?): VideoSortOrder? {
    val asc = sortOrder.equals("asc", ignoreCase = true)
    val desc = sortOrder.equals("desc", ignoreCase = true)
    if (!asc && !desc) return null
    return when (sortKey) {
        "addedAt" -> if (asc) VideoSortOrder.ADDED_AT_ASC else VideoSortOrder.ADDED_AT_DESC
        "title" -> if (asc) VideoSortOrder.TITLE_ASC else VideoSortOrder.TITLE_DESC
        "mylistComment", "memo" -> if (asc) VideoSortOrder.MEMO_ASC else VideoSortOrder.MEMO_DESC
        "registeredAt" -> if (asc) VideoSortOrder.REGISTERED_AT_ASC else VideoSortOrder.REGISTERED_AT_DESC
        "viewCount" -> if (asc) VideoSortOrder.VIEW_COUNT_ASC else VideoSortOrder.VIEW_COUNT_DESC
        "lastCommentTime" -> if (asc) VideoSortOrder.COMMENT_TIME_ASC else VideoSortOrder.COMMENT_TIME_DESC
        "commentCount" -> if (asc) VideoSortOrder.COMMENT_COUNT_ASC else VideoSortOrder.COMMENT_COUNT_DESC
        "likeCount" -> if (asc) VideoSortOrder.LIKE_COUNT_ASC else VideoSortOrder.LIKE_COUNT_DESC
        "mylistCount" -> if (asc) VideoSortOrder.MYLIST_COUNT_ASC else VideoSortOrder.MYLIST_COUNT_DESC
        "duration" -> if (asc) VideoSortOrder.DURATION_ASC else VideoSortOrder.DURATION_DESC
        else -> null
    }
}
