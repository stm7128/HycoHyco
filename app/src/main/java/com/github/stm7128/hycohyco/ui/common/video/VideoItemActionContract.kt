package com.github.stm7128.hycohyco.ui.common.video

import androidx.compose.runtime.staticCompositionLocalOf
import com.github.stm7128.hycohyco.domain.model.VideoSummary

/**
 * 全動画ブロックで共通提供する標準アクション一覧（表示優先順）。
 */
enum class VideoItemStandardAction {
    PLAY_NEXT,
    ADD_TO_QUEUE,
    ADD_TO_WATCH_LATER,
    ADD_TO_PLAYLIST,
    DOWNLOAD_OFFLINE,
    OPEN_OWNER,
    SHARE_VIDEO,
}

/**
 * 履歴・マイリスト・プレイリストなど画面固有のコンテキスト操作。
 */
data class VideoCardContextAction(
    val id: String,
    val label: String,
    val isDestructive: Boolean = false,
    val onClick: () -> Unit,
)

/**
 * 動画カードの長押し／ケバブメニュー起動時に共通ホストへ渡すリクエスト。
 */
data class VideoItemActionRequest(
    val video: VideoSummary,
    val hideWatchLater: Boolean = false,
    val contextActions: List<VideoCardContextAction> = emptyList(),
)

/**
 * 最上位シェルから各画面の動画カードへ配信するアクションメニュー起動ディスパッチャ。
 */
fun interface VideoItemActionDispatcher {
    fun open(request: VideoItemActionRequest)
}

/**
 * アプリ内の任意の画面・ネストシート配下から動画アクションシートを開くための CompositionLocal。
 */
val LocalVideoItemActionDispatcher = staticCompositionLocalOf<VideoItemActionDispatcher?> { null }

/**
 * 動画属性・ログイン状態・呼び出し元画面条件から、表示すべき標準アクション順を決定する純粋関数。
 */
internal fun resolveStandardVideoActions(
    video: VideoSummary,
    isLoggedIn: Boolean,
    hideWatchLater: Boolean = false,
): List<VideoItemStandardAction> = buildList {
    if (!video.isShort) {
        add(VideoItemStandardAction.PLAY_NEXT)
        add(VideoItemStandardAction.ADD_TO_QUEUE)
    }
    if (isLoggedIn && !hideWatchLater) {
        add(VideoItemStandardAction.ADD_TO_WATCH_LATER)
    }
    if (!video.isShort) {
        add(VideoItemStandardAction.ADD_TO_PLAYLIST)
        add(VideoItemStandardAction.DOWNLOAD_OFFLINE)
    }
    val hasValidOwner = video.ownerId.toLongOrNull()?.let { it > 0L } == true
    if (hasValidOwner) {
        add(VideoItemStandardAction.OPEN_OWNER)
    }
    add(VideoItemStandardAction.SHARE_VIDEO)
}
