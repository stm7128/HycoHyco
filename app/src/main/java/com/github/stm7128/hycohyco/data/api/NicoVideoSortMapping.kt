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
