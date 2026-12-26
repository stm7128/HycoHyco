package com.github.stm7128.hycohyco.domain.model

import java.time.LocalDate

/**
 * 視聴統計の計測に使う時刻の組。
 * 経過時間は単調時計 (`monotonicMs`) で算出し、日付境界の判定のみ壁時計 (`wallEpochMs`) を使う。
 */
data class PlaybackStatsClockSample(
    val monotonicMs: Long,
    val wallEpochMs: Long,
)

/** 視聴統計で時間帯が不明なデータ（v9 移行行・旧版バックアップ）に使う `watch_hour` 値。 */
const val PLAYBACK_STATS_UNKNOWN_HOUR = -1

/**
 * 端末ローカル日付 × 時間帯 × 動画 ID 単位の未保存差分・日別レコード。
 * ログアウト中を含むアプリ内共通の集計であり、アカウント ID は保持しない。
 */
data class PlaybackStatsDelta(
    val date: LocalDate,
    val videoId: String,
    val watchDurationMs: Long,
    val playCount: Int,
    val hour: Int = PLAYBACK_STATS_UNKNOWN_HOUR,
)

/**
 * 指定期間内の動画別集計結果。
 */
data class PlaybackStatsTotal(
    val videoId: String,
    val watchDurationMs: Long,
    val playCount: Int,
)

/**
 * 日付 × 時間帯単位の視聴統計サマリー。
 */
data class PlaybackStatsDailyHourSummary(
    val date: LocalDate,
    val hour: Int,
    val watchDurationMs: Long,
    val playCount: Int,
    val uniqueVideoCount: Int,
)

/**
 * 記録済み視聴統計の日付範囲。
 */
data class PlaybackStatsDateRange(
    val minDate: LocalDate,
    val maxDate: LocalDate,
)

/**
 * 視聴統計分析・振り返り表示用の動画メタデータ。
 */
data class PlaybackStatsVideoMeta(
    val videoId: String,
    val title: String = "",
    val thumbnailUrl: String = "",
    val ownerId: Long = 0L,
    val ownerName: String = "",
    val genre: String = "",
    val tags: List<String> = emptyList(),
    val contentType: String = "long",
    val durationSec: Long = 0L,
    val updatedAt: Long = 0L,
)

/** [VideoDetail] を視聴統計用動画メタデータへ変換する。 */
fun VideoDetail.toPlaybackStatsVideoMeta(): PlaybackStatsVideoMeta = PlaybackStatsVideoMeta(
    videoId = id,
    title = title,
    thumbnailUrl = thumbnailUrl,
    ownerId = ownerId,
    ownerName = ownerName,
    genre = genre,
    tags = tags.map { it.name },
    contentType = if (isShort) "short" else "long",
    durationSec = durationSeconds.coerceAtLeast(0L),
)
