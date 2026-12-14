package com.github.stm7128.hycohyco.ui.player

/** 再生開始時の要求引数を保持するイミュータブルな値オブジェクト。 */
internal data class PlaybackStartRequest(
    val videoId: String,
    val forceOffline: Boolean = false,
    val initialPositionMs: Long? = null,
    val queueMode: PlaybackStartQueueMode = PlaybackStartQueueMode.CLEAR_AUTO_AND_PLAYLIST,
)

/** 動画再生開始ごとの世代トークン。 */
internal data class PlaybackRequestTicket(
    val videoId: String,
    val playbackGeneration: Long,
    val qualityGeneration: Long,
)

/** 手動画質変更ごとの世代トークン。 */
internal data class QualityChangeTicket(
    val videoId: String,
    val requestedQualityId: String,
    val playbackGeneration: Long,
    val qualityGeneration: Long,
)

/**
 * 再生開始・失敗時再試行・画質変更の世代と最新要求を調停する純粋 Kotlin コーディネーター。
 */
internal class PlaybackRequestCoordinator {
    var playbackGeneration: Long = 0L
        private set
    var qualityGeneration: Long = 0L
        private set
    private var initialQualityGeneration: Long = 0L
    var activeVideoId: String? = null
        private set
    var lastPlayRequest: PlaybackStartRequest? = null
        private set
    var hasPreparedCurrentVideo: Boolean = false
        private set
    var hasReachedReadyForCurrentVideo: Boolean = false
        private set
    var preparedVideoId: String? = null
        private set
    val currentPlaybackGeneration: Long
        get() = playbackGeneration

    fun beginPlayback(request: PlaybackStartRequest): PlaybackRequestTicket {
        playbackGeneration++
        qualityGeneration++
        initialQualityGeneration = qualityGeneration
        activeVideoId = request.videoId
        lastPlayRequest = request
        hasPreparedCurrentVideo = false
        hasReachedReadyForCurrentVideo = false
        preparedVideoId = null
        return PlaybackRequestTicket(
            videoId = request.videoId,
            playbackGeneration = playbackGeneration,
            qualityGeneration = qualityGeneration,
        )
    }

    fun markInitialVideoPrepared(ticket: PlaybackRequestTicket) {
        if (isPlaybackCurrent(ticket)) {
            hasPreparedCurrentVideo = true
            preparedVideoId = ticket.videoId
        }
    }

    fun markPreparedByQualityChange(ticket: QualityChangeTicket) {
        if (isQualityCurrent(ticket)) {
            hasPreparedCurrentVideo = true
            preparedVideoId = ticket.videoId
        }
    }

    fun markReachedReadyForCurrentVideo() {
        if (preparedVideoId != null) {
            hasReachedReadyForCurrentVideo = true
        }
    }

    fun clearPreparedVideo() {
        hasPreparedCurrentVideo = false
        hasReachedReadyForCurrentVideo = false
        preparedVideoId = null
    }

    fun beginQualityChange(videoId: String, qualityId: String): QualityChangeTicket? {
        if (activeVideoId != videoId) return null
        qualityGeneration++
        return QualityChangeTicket(
            videoId = videoId,
            requestedQualityId = qualityId,
            playbackGeneration = playbackGeneration,
            qualityGeneration = qualityGeneration,
        )
    }

    fun retryRequest(): PlaybackStartRequest? {
        val currentId = activeVideoId ?: return null
        val saved = lastPlayRequest ?: return null
        if (saved.videoId != currentId) return null
        return saved
    }

    fun closePlayback() {
        playbackGeneration++
        qualityGeneration++
        initialQualityGeneration = qualityGeneration
        activeVideoId = null
        lastPlayRequest = null
        hasPreparedCurrentVideo = false
        hasReachedReadyForCurrentVideo = false
        preparedVideoId = null
    }

    /** 初回 `playJob` が現在も有効な画質世代の遷移所有権を保持しているかを返す。 */
    fun hasActiveInitialPlayTicket(): Boolean =
        !hasPreparedCurrentVideo &&
            activeVideoId != null &&
            initialQualityGeneration == qualityGeneration

    fun isPlaybackCurrent(ticket: PlaybackRequestTicket): Boolean =
        activeVideoId == ticket.videoId && playbackGeneration == ticket.playbackGeneration

    fun isVideoGenerationCurrent(videoId: String, generation: Long): Boolean =
        activeVideoId == videoId && playbackGeneration == generation

    fun isQualityCurrent(ticket: PlaybackRequestTicket): Boolean =
        isPlaybackCurrent(ticket) && qualityGeneration == ticket.qualityGeneration

    fun isQualityCurrent(ticket: QualityChangeTicket): Boolean =
        activeVideoId == ticket.videoId &&
            playbackGeneration == ticket.playbackGeneration &&
            qualityGeneration == ticket.qualityGeneration
}
