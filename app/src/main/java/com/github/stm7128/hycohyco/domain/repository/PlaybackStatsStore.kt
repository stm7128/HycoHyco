package com.github.stm7128.hycohyco.domain.repository

import com.github.stm7128.hycohyco.domain.model.PlaybackStatsDelta
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsTotal
import java.time.LocalDate

/**
 * 端末ローカル日付 × 動画 ID の視聴時間・再生回数を永続化する保存契約。
 * 実装側でメインスレッド外への直列化とキャンセル伝播を担う。
 */
interface PlaybackStatsStore {
    /** 日別差分をトランザクションで加算保存する。 */
    suspend fun addDeltas(deltas: List<PlaybackStatsDelta>)

    /** 開始日・終了日（両端含む）の期間について動画別の合計を返す。 */
    suspend fun getTotalsByPeriod(startDate: LocalDate, endDate: LocalDate): List<PlaybackStatsTotal>

    /** 指定動画 ID 群の統計行を削除し、削除行数を返す。 */
    suspend fun deleteByVideoIds(videoIds: Collection<String>): Int

    /** 統計テーブルの全行を削除し、削除行数を返す。 */
    suspend fun clearAll(): Int
}
