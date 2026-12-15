package com.github.stm7128.hycohyco.domain.model

/**
 * 端末共通の視聴履歴と、現在アカウントの取り込み済みクラウド履歴を統合する純粋ルール。
 * 一覧表示と再生再開位置取得の双方で同一の規則を適用する。
 */
object WatchHistoryMerger {

    /**
     * 同一動画に対する端末行と取り込み行を 1 件の [WatchHistoryItem] へ統合する。
     * 同時刻の場合は端末側を優先する。
     */
    fun merge(
        local: WatchHistoryItem?,
        imported: ImportedWatchHistoryRecord?,
    ): WatchHistoryItem? {
        if (local == null && imported == null) return null
        if (local != null && imported == null) {
            return local.copy(
                origin = WatchHistoryOrigin.LOCAL,
                hasLocalRecord = true,
                hasCloudRecord = false,
                lastPositionMs = clampPosition(local.lastPositionMs, local.durationMs),
            )
        }
        if (local == null && imported != null) {
            val dur = imported.durationMs.coerceAtLeast(0L)
            val pos = if (imported.hasPlaybackPosition) {
                clampPosition(imported.lastPositionMs, dur)
            } else {
                0L
            }
            return WatchHistoryItem(
                videoId = imported.videoId,
                title = imported.title,
                thumbnailUrl = imported.thumbnailUrl,
                durationMs = dur,
                lastPositionMs = pos,
                lastWatchedAt = imported.lastWatchedAt,
                ownerName = imported.ownerName,
                viewCounter = imported.viewCounter,
                commentCounter = imported.commentCounter,
                likeCounter = imported.likeCounter,
                mylistCounter = imported.mylistCounter,
                contentType = imported.contentType,
                origin = WatchHistoryOrigin.CLOUD_IMPORTED,
                hasLocalRecord = false,
                hasCloudRecord = true,
                ownerId = imported.ownerId,
            )
        }

        val l = local!!
        val c = imported!!
        val localWins = l.lastWatchedAt >= c.lastWatchedAt
        val resolvedDuration = if (localWins) {
            l.durationMs.takeIf { it > 0L } ?: c.durationMs.coerceAtLeast(0L)
        } else {
            c.durationMs.takeIf { it > 0L } ?: l.durationMs.coerceAtLeast(0L)
        }

        val resolvedPosition = resolvePositionWhenBothExist(l, c, localWins, resolvedDuration)
        val resolvedWatchedAt = if (localWins) l.lastWatchedAt else c.lastWatchedAt
        val resolvedContentType = if (localWins) {
            if (l.contentType != WatchHistoryContentType.UNKNOWN) l.contentType else c.contentType
        } else {
            if (c.contentType != WatchHistoryContentType.UNKNOWN) c.contentType else l.contentType
        }

        return WatchHistoryItem(
            videoId = l.videoId,
            title = if (localWins) l.title.ifBlank { c.title } else c.title.ifBlank { l.title },
            thumbnailUrl = if (localWins) l.thumbnailUrl.ifBlank { c.thumbnailUrl } else c.thumbnailUrl.ifBlank { l.thumbnailUrl },
            durationMs = resolvedDuration,
            lastPositionMs = resolvedPosition,
            lastWatchedAt = resolvedWatchedAt,
            ownerName = if (localWins) l.ownerName.ifBlank { c.ownerName } else c.ownerName.ifBlank { l.ownerName },
            viewCounter = pickCounter(localWins, l.viewCounter, c.viewCounter),
            commentCounter = pickCounter(localWins, l.commentCounter, c.commentCounter),
            likeCounter = pickCounter(localWins, l.likeCounter, c.likeCounter),
            mylistCounter = pickCounter(localWins, l.mylistCounter, c.mylistCounter),
            contentType = resolvedContentType,
            origin = if (localWins) WatchHistoryOrigin.LOCAL else WatchHistoryOrigin.CLOUD_IMPORTED,
            hasLocalRecord = true,
            hasCloudRecord = true,
            ownerId = if (localWins) l.ownerId.ifBlank { c.ownerId } else c.ownerId.ifBlank { l.ownerId },
        )
    }

    /**
     * 端末履歴一覧とアカウント別取り込み履歴一覧を動画 ID 単位で統合し、
     * 視聴日時降順・同値は videoId 昇順で安定整列して返す。
     */
    fun mergeAll(
        locals: List<WatchHistoryItem>,
        imported: List<ImportedWatchHistoryRecord>,
    ): List<WatchHistoryItem> {
        if (imported.isEmpty()) {
            return locals.mapNotNull { merge(it, null) }
                .sortedWith(DEFAULT_ORDER)
        }
        val localMap = LinkedHashMap<String, WatchHistoryItem>(locals.size)
        for (item in locals) {
            localMap[item.videoId] = item
        }
        val importedMap = LinkedHashMap<String, ImportedWatchHistoryRecord>(imported.size)
        for (record in imported) {
            importedMap[record.videoId] = record
        }
        val allIds = LinkedHashSet<String>(localMap.size + importedMap.size).apply {
            addAll(localMap.keys)
            addAll(importedMap.keys)
        }
        val merged = ArrayList<WatchHistoryItem>(allIds.size)
        for (id in allIds) {
            val item = merge(localMap[id], importedMap[id])
            if (item != null) merged.add(item)
        }
        merged.sortWith(DEFAULT_ORDER)
        return merged
    }

    /**
     * 再開位置取得向けに統合後の再生位置を返す。
     */
    fun resolveMergedPositionMs(
        local: WatchHistoryItem?,
        imported: ImportedWatchHistoryRecord?,
    ): Long = merge(local, imported)?.lastPositionMs ?: 0L

    private fun resolvePositionWhenBothExist(
        local: WatchHistoryItem,
        imported: ImportedWatchHistoryRecord,
        localWins: Boolean,
        resolvedDuration: Long,
    ): Long {
        val localPos = local.lastPositionMs.coerceAtLeast(0L)
        val importedValidPos = if (imported.hasPlaybackPosition && imported.lastPositionMs > 0L) {
            imported.lastPositionMs
        } else {
            null
        }
        val raw = if (localWins) {
            if (localPos > 0L) localPos else importedValidPos ?: 0L
        } else {
            // クラウド側が新しい場合、有効な正の位置なら巻き戻しを含め採用し、欠損・曖昧な0秒は既存の端末位置を保持
            importedValidPos ?: localPos
        }
        return clampPosition(raw, resolvedDuration)
    }

    private fun clampPosition(positionMs: Long, durationMs: Long): Long {
        val nonNegative = positionMs.coerceAtLeast(0L)
        return if (durationMs > 0L) nonNegative.coerceAtMost(durationMs) else nonNegative
    }

    private fun pickCounter(localWins: Boolean, localValue: Int, cloudValue: Int): Int =
        if (localWins) {
            if (localValue > 0) localValue else cloudValue.coerceAtLeast(0)
        } else {
            if (cloudValue > 0) cloudValue else localValue.coerceAtLeast(0)
        }

    private val DEFAULT_ORDER = compareByDescending<WatchHistoryItem> { it.lastWatchedAt }
        .thenBy { it.videoId }
}
