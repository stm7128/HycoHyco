package com.github.stm7128.hycohyco.ui.player

import com.github.stm7128.hycohyco.domain.model.VideoSummary

/** 再生キューの生成元・所有種別。 */
enum class PlaybackQueueOrigin {
    NONE,
    MANUAL,
    PLAYLIST,
    COLLECTION_AUTO,
}

/** 一覧画面からキュー付き再生を開始するための構築済みプラン。 */
data class PlaybackQueueLaunchPlan(
    val queueIds: List<String>,
    val startVideoId: String,
    val startIndex: Int,
    val initialSummaries: Map<String, VideoSummary>,
    val origin: PlaybackQueueOrigin,
)

/**
 * 表示済み動画一覧と選択動画から、通常動画専用の連続再生キュープランを純粋生成する。
 *
 * ショート動画・空 ID を除外し、表示順を維持したまま重複動画 ID を排除する。
 * 選択動画がショートまたはキュー生成不能な場合は null を返す。
 */
fun buildPlaybackQueuePlan(
    videos: List<VideoSummary>,
    selectedVideo: VideoSummary,
    origin: PlaybackQueueOrigin = PlaybackQueueOrigin.COLLECTION_AUTO,
): PlaybackQueueLaunchPlan? {
    if (selectedVideo.contentId.isBlank() || selectedVideo.isShort) return null
    val queueIds = ArrayList<String>(videos.size)
    val initialSummaries = LinkedHashMap<String, VideoSummary>(videos.size)
    for (video in videos) {
        val id = video.contentId
        if (id.isBlank() || video.isShort) continue
        if (id !in initialSummaries) {
            queueIds.add(id)
            initialSummaries[id] = video
        }
    }
    val startIndex = queueIds.indexOf(selectedVideo.contentId)
    if (startIndex < 0) return null
    return PlaybackQueueLaunchPlan(
        queueIds = queueIds,
        startVideoId = selectedVideo.contentId,
        startIndex = startIndex,
        initialSummaries = initialSummaries,
        origin = origin,
    )
}

/**
 * ID 一覧（ローカルプレイリスト等）から重複排除済みキュープランを生成する。
 */
fun buildPlaybackQueuePlanFromIds(
    videoIds: List<String>,
    startIndex: Int,
    origin: PlaybackQueueOrigin = PlaybackQueueOrigin.PLAYLIST,
): PlaybackQueueLaunchPlan? {
    val rawStartId = videoIds.getOrNull(startIndex)?.takeIf { it.isNotBlank() } ?: return null
    val deduplicated = videoIds.asSequence().filter { it.isNotBlank() }.distinct().toList()
    val resolvedIndex = deduplicated.indexOf(rawStartId)
    if (resolvedIndex < 0) return null
    return PlaybackQueueLaunchPlan(
        queueIds = deduplicated,
        startVideoId = rawStartId,
        startIndex = resolvedIndex,
        initialSummaries = emptyMap(),
        origin = origin,
    )
}
