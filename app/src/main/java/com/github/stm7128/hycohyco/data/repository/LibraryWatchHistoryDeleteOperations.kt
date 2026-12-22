package com.github.stm7128.hycohyco.data.repository

import com.github.stm7128.hycohyco.domain.model.WatchHistoryDeleteScope

/**
 * 端末履歴削除と視聴統計削除を、記録担当の保存処理に対して一体で直列化して実行する。
 * 記録担当がないテスト経路では従来どおり履歴のみ削除する。
 */
internal suspend fun deleteWatchHistoriesWithStats(
    videoIds: Collection<String>,
    scope: WatchHistoryDeleteScope,
    dbHelper: LibraryLocalDataSource,
    recorder: PlaybackStatsRecorder?,
): Int {
    if (recorder == null) return dbHelper.deleteMergedWatchHistories(videoIds, scope.accountId)
    return recorder.deleteStatsForVideoIds(videoIds) { normalizedIds ->
        dbHelper.deleteMergedWatchHistoriesAndStats(normalizedIds, scope.accountId)
    }
}

/** 端末履歴全件削除と視聴統計全件削除を一体で直列化して実行する。 */
internal suspend fun clearAllWatchHistoryWithStats(
    scope: WatchHistoryDeleteScope,
    dbHelper: LibraryLocalDataSource,
    recorder: PlaybackStatsRecorder?,
) {
    if (recorder == null) {
        dbHelper.clearMergedWatchHistory(scope.accountId)
    } else {
        recorder.clearAllStats { dbHelper.clearMergedWatchHistoryAndStats(scope.accountId) }
    }
}
