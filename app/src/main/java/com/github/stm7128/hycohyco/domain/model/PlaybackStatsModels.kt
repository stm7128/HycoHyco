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

/**
 * 端末ローカル日付 × 動画 ID 単位の未保存差分・日別レコード。
 * ログアウト中を含むアプリ内共通の集計であり、アカウント ID は保持しない。
 */
data class PlaybackStatsDelta(
    val date: LocalDate,
    val videoId: String,
    val watchDurationMs: Long,
    val playCount: Int,
)

/**
 * 指定期間内の動画別集計結果。
 */
data class PlaybackStatsTotal(
    val videoId: String,
    val watchDurationMs: Long,
    val playCount: Int,
)
