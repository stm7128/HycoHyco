package com.github.stm7128.hycohyco.domain.repository

import com.github.stm7128.hycohyco.domain.model.PlaybackStatsDailyHourSummary
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsDateRange
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsDelta
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsTotal
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsVideoMeta
import java.time.LocalDate

/**
 * 端末ローカル日付 × 時間帯 × 動画 ID の視聴時間・再生回数および動画メタデータを永続化する保存契約。
 * 実装側でメインスレッド外への直列化とキャンセル伝播を担う。
 */
interface PlaybackStatsStore {
    /** 日別・時間帯別差分をトランザクションで加算保存する。 */
    suspend fun addDeltas(deltas: List<PlaybackStatsDelta>)

    /** 開始日・終了日（両端含む）の期間について動画別の合計を返す。 */
    suspend fun getTotalsByPeriod(startDate: LocalDate, endDate: LocalDate): List<PlaybackStatsTotal>

    /** 開始日・終了日（両端含む）の日付 × 時間帯別サマリーを返す。 */
    suspend fun getDailyHourSummariesByPeriod(
        startDate: LocalDate,
        endDate: LocalDate,
    ): List<PlaybackStatsDailyHourSummary> = emptyList()

    /** 視聴記録が存在する最小・最大日付範囲を返す。記録なしは null。 */
    suspend fun getDateRange(): PlaybackStatsDateRange? = null

    /** 指定動画 ID 群について最初に視聴記録が残っている日付を返す。 */
    suspend fun getFirstWatchedDates(videoIds: Collection<String>): Map<String, LocalDate> = emptyMap()

    /** 動画メタデータを非破壊 upsert する。 */
    suspend fun upsertVideoMeta(meta: PlaybackStatsVideoMeta) {}

    /** 複数の動画メタデータを非破壊 upsert する。 */
    suspend fun upsertVideoMetas(metas: List<PlaybackStatsVideoMeta>) {}

    /** 指定動画 ID 群の動画メタデータを取得する。 */
    suspend fun getVideoMetas(videoIds: Collection<String>): Map<String, PlaybackStatsVideoMeta> = emptyMap()

    /** 指定動画 ID 群の統計行・メタデータを削除し、統計削除行数を返す。 */
    suspend fun deleteByVideoIds(videoIds: Collection<String>): Int

    /** 統計テーブル・メタデータテーブルの全行を削除し、統計削除行数を返す。 */
    suspend fun clearAll(): Int
}
