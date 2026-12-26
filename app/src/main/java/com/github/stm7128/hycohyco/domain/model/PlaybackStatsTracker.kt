package com.github.stm7128.hycohyco.domain.model

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

/**
 * 再生イベントと時刻から日別・時間帯別・動画別の未保存視聴統計差分を生成する純粋 Kotlin 集計器。
 * 呼び出し元が単一スレッドまたは排他制御下で操作する前提。
 */
class PlaybackStatsTracker(
    private val zoneIdProvider: () -> ZoneId = { ZoneId.systemDefault() },
) {
    private data class DailyHourKey(val date: LocalDate, val hour: Int, val videoId: String)

    private data class DateHourSegment(val date: LocalDate, val hour: Int, val durationMs: Long)

    private class MutableDelta(var watchDurationMs: Long = 0L, var playCount: Int = 0)

    private val pendingDeltas = LinkedHashMap<DailyHourKey, MutableDelta>()

    private var activeVideoId: String? = null
    private var activeDurationMs: Long = 0L
    private var isPlaying: Boolean = false
    private var lastPlayingSample: PlaybackStatsClockSample? = null
    private var cumulativePlayedMs: Long = 0L
    private var countedInSession: Boolean = false
    private var shortCompletionEligible: Boolean = false
    private var shortCompletionAnchorPositionMs: Long = 0L
    private var playedSinceShortStartReset: Boolean = false

    /**
     * 動画を開いたことを通知し、直前の計測区間を閉じて新しいセッションを開始する。
     * 動画 ID が空白・null の場合は計測対象なしとし、直前の ID を流用しない。
     */
    fun openVideo(
        videoId: String?,
        durationMs: Long,
        sample: PlaybackStatsClockSample,
        startPositionMs: Long = 0L,
    ) {
        flushElapsed(sample)
        val normalizedId = videoId?.trim()?.takeIf { it.isNotEmpty() }
        activeVideoId = normalizedId
        activeDurationMs = durationMs.coerceAtLeast(0L)
        isPlaying = false
        lastPlayingSample = null
        cumulativePlayedMs = 0L
        countedInSession = false
        shortCompletionAnchorPositionMs = startPositionMs
        shortCompletionEligible =
            normalizedId != null && isStartPosition(startPositionMs, activeDurationMs)
        playedSinceShortStartReset = false
    }

    /** 再生中に動画の総尺が確定・更新された際に反映する。 */
    fun updateDuration(durationMs: Long) {
        if (activeVideoId == null) return
        activeDurationMs = durationMs.coerceAtLeast(0L)
        if (shortCompletionEligible && !isStartPosition(shortCompletionAnchorPositionMs, activeDurationMs)) {
            shortCompletionEligible = false
        }
    }

    /** ExoPlayer の `isPlaying` 変化を通知する。待機・バッファ・一時停止は false として扱う。 */
    fun onPlayingChanged(isPlaying: Boolean, sample: PlaybackStatsClockSample) {
        if (activeVideoId == null) {
            this.isPlaying = false
            lastPlayingSample = null
            return
        }
        if (this.isPlaying) {
            flushElapsed(sample)
        }
        this.isPlaying = isPlaying
        lastPlayingSample = if (isPlaying) sample else null
    }

    /** 再生中の経過時間を現在時刻まで未保存差分へ反映する。 */
    fun onTick(sample: PlaybackStatsClockSample) {
        flushElapsed(sample)
    }

    /**
     * シーク操作を通知する。シーク距離は加算せず、直前までの実再生時間のみ確定する。
     * 5 秒未満動画の末尾シーク単独では再生回数に加算しない。
     */
    fun onSeek(targetPositionMs: Long, sample: PlaybackStatsClockSample) {
        flushElapsed(sample)
        if (activeVideoId == null) return
        shortCompletionAnchorPositionMs = targetPositionMs
        if (isStartPosition(targetPositionMs, activeDurationMs)) {
            shortCompletionEligible = true
            playedSinceShortStartReset = false
        } else {
            shortCompletionEligible = false
        }
    }

    /** 自然終了到達を通知する。5 秒未満かつ先頭から実再生済みであれば 1 回加算する。 */
    fun onEnded(sample: PlaybackStatsClockSample) {
        flushElapsed(sample)
        tryRecordShortCompletion(sample)
        isPlaying = false
        lastPlayingSample = null
    }

    /** ループ到達を通知する。5 秒未満かつ先頭から実再生済みであれば初回のみ 1 回加算する。 */
    fun onLoopCompleted(sample: PlaybackStatsClockSample) {
        flushElapsed(sample)
        tryRecordShortCompletion(sample)
    }

    /**
     * 視聴統計の削除時に呼ぶ。未保存差分から対象動画（null は全件）を除去し、
     * 現在計測中の動画が対象なら削除時点から再生時間・回数カウントをやり直す。
     */
    fun onStatsDeleted(videoIds: Set<String>?, sample: PlaybackStatsClockSample) {
        flushElapsed(sample)
        val normalizedIds = videoIds?.map { it.trim() }?.filter { it.isNotEmpty() }?.toSet()
        if (normalizedIds == null) {
            pendingDeltas.clear()
        } else {
            pendingDeltas.keys.removeAll { it.videoId in normalizedIds }
        }
        val activeId = activeVideoId ?: return
        if (normalizedIds == null || activeId in normalizedIds) {
            cumulativePlayedMs = 0L
            countedInSession = false
            shortCompletionEligible = false
            shortCompletionAnchorPositionMs = 0L
            playedSinceShortStartReset = false
        }
    }

    /** 停止・解放・切替開始時に現在のセッションを閉じる。 */
    fun closeSession(sample: PlaybackStatsClockSample) {
        flushElapsed(sample)
        activeVideoId = null
        activeDurationMs = 0L
        isPlaying = false
        lastPlayingSample = null
        cumulativePlayedMs = 0L
        countedInSession = false
        shortCompletionEligible = false
        shortCompletionAnchorPositionMs = 0L
        playedSinceShortStartReset = false
    }

    /** 未保存差分を取り出して内部バッファを空にする。保存失敗時は [restorePendingDeltas] で戻す。 */
    fun drainPendingDeltas(sample: PlaybackStatsClockSample? = null): List<PlaybackStatsDelta> {
        if (sample != null) {
            flushElapsed(sample)
        }
        if (pendingDeltas.isEmpty()) return emptyList()
        val drained = pendingDeltas.entries.mapNotNull { (key, value) ->
            if (value.watchDurationMs <= 0L && value.playCount <= 0) {
                null
            } else {
                PlaybackStatsDelta(
                    date = key.date,
                    videoId = key.videoId,
                    watchDurationMs = value.watchDurationMs,
                    playCount = value.playCount,
                    hour = key.hour,
                )
            }
        }
        pendingDeltas.clear()
        return drained
    }

    /** DB 保存に失敗した差分を未保存バッファへ戻して再試行に備える。 */
    fun restorePendingDeltas(deltas: List<PlaybackStatsDelta>) {
        deltas.forEach { delta ->
            val videoId = delta.videoId.trim()
            if (videoId.isEmpty()) return@forEach
            val duration = delta.watchDurationMs.coerceAtLeast(0L)
            val count = delta.playCount.coerceAtLeast(0)
            if (duration == 0L && count == 0) return@forEach
            val normalizedHour = if (delta.hour in 0..23) delta.hour else PLAYBACK_STATS_UNKNOWN_HOUR
            val entry = pendingDeltas.getOrPut(DailyHourKey(delta.date, normalizedHour, videoId)) { MutableDelta() }
            entry.watchDurationMs += duration
            entry.playCount += count
        }
    }

    private fun flushElapsed(sample: PlaybackStatsClockSample) {
        val videoId = activeVideoId ?: return
        val start = lastPlayingSample ?: return
        if (!isPlaying) return

        val elapsedMs = sample.monotonicMs - start.monotonicMs
        // 単調時計の逆行時は増減させず基準点のみ更新する
        if (elapsedMs <= 0L) {
            lastPlayingSample = sample
            return
        }

        lastPlayingSample = sample
        val zoneId = zoneIdProvider()
        val segments = splitByLocalDateHour(elapsedMs, sample.wallEpochMs, zoneId)
        var cursorEpochMs = sample.wallEpochMs - elapsedMs
        for (segment in segments) {
            if (segment.durationMs <= 0L) continue
            val entry = pendingDeltas.getOrPut(DailyHourKey(segment.date, segment.hour, videoId)) { MutableDelta() }
            entry.watchDurationMs += segment.durationMs
            val previousPlayedMs = cumulativePlayedMs
            cumulativePlayedMs += segment.durationMs
            playedSinceShortStartReset = true
            if (!countedInSession && cumulativePlayedMs >= PLAY_COUNT_THRESHOLD_MS) {
                val msToThreshold = (PLAY_COUNT_THRESHOLD_MS - previousPlayedMs).coerceAtLeast(0L)
                val thresholdZoned = toZonedDateTime(cursorEpochMs + msToThreshold, zoneId)
                val countKey = DailyHourKey(thresholdZoned.toLocalDate(), thresholdZoned.hour, videoId)
                val countEntry = pendingDeltas.getOrPut(countKey) { MutableDelta() }
                countEntry.playCount += 1
                countedInSession = true
            }
            cursorEpochMs += segment.durationMs
        }
    }

    private fun tryRecordShortCompletion(sample: PlaybackStatsClockSample) {
        val videoId = activeVideoId ?: return
        if (countedInSession) return
        val isShortVideo = activeDurationMs in 1L until PLAY_COUNT_THRESHOLD_MS
        if (!isShortVideo || !shortCompletionEligible || !playedSinceShortStartReset) return

        val completionZoned = toZonedDateTime(sample.wallEpochMs, zoneIdProvider())
        val key = DailyHourKey(completionZoned.toLocalDate(), completionZoned.hour, videoId)
        val entry = pendingDeltas.getOrPut(key) { MutableDelta() }
        entry.playCount += 1
        countedInSession = true
    }

    private fun splitByLocalDateHour(
        elapsedMs: Long,
        wallEndEpochMs: Long,
        zoneId: ZoneId,
    ): List<DateHourSegment> {
        // 壁時計の急変やサマータイムでも経過時間を増減・重複させないため、実経過時間を終端から逆算して 1 時間境界で分割する
        var cursorEpochMs = wallEndEpochMs - elapsedMs
        var remainingMs = elapsedMs
        val segments = ArrayList<DateHourSegment>(2)
        while (remainingMs > 0L) {
            val zoned = toZonedDateTime(cursorEpochMs, zoneId)
            val date = zoned.toLocalDate()
            val hour = zoned.hour
            val nextHourEpochMs = zoned.truncatedTo(ChronoUnit.HOURS).plusHours(1).toInstant().toEpochMilli()
            val untilNextHourMs = nextHourEpochMs - cursorEpochMs
            if (untilNextHourMs <= 0L || remainingMs <= untilNextHourMs) {
                segments.add(DateHourSegment(date, hour, remainingMs))
                break
            }
            segments.add(DateHourSegment(date, hour, untilNextHourMs))
            cursorEpochMs = nextHourEpochMs
            remainingMs -= untilNextHourMs
        }
        return segments
    }

    private fun isStartPosition(positionMs: Long, durationMs: Long): Boolean {
        val toleranceMs = if (durationMs in 1L..START_POSITION_TOLERANCE_MS) {
            0L
        } else {
            START_POSITION_TOLERANCE_MS
        }
        return positionMs <= toleranceMs
    }

    private fun toZonedDateTime(epochMs: Long, zoneId: ZoneId): ZonedDateTime =
        Instant.ofEpochMilli(epochMs).atZone(zoneId)

    companion object {
        const val PLAY_COUNT_THRESHOLD_MS = 5_000L
        const val START_POSITION_TOLERANCE_MS = 250L
    }
}
