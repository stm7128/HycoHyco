package com.github.stm7128.hycohyco.domain.model

import java.text.Normalizer
import java.util.Locale

private const val STATS_TOP_GENRES_LIMIT = 5
private const val STATS_TOP_TAGS_LIMIT = 10
private const val STATS_TOP_VIDEOS_LIMIT = 50
private const val STATS_TOP_OWNERS_LIMIT = 10
private const val STATS_UNCLASSIFIED_MAJORITY_RATIO = 0.5
private const val STATS_UNKNOWN_GENRE_LABEL = "未分類"
private const val STATS_OTHER_GENRE_LABEL = "その他"

private val PLACEHOLDER_OWNER_REGEX = Regex("""^ID:\s*\d*$""", RegexOption.IGNORE_CASE)

/** ジャンル別視聴時間を上位 5 件＋「その他」に集約し、未分類過半数フラグを返す。 */
internal fun buildPlaybackStatsGenres(
    totals: List<PlaybackStatsTotal>,
    videoMetas: Map<String, PlaybackStatsVideoMeta>,
): PlaybackStatsGenreBreakdown {
    val buckets = mutableMapOf<String, Pair<Long, Int>>()
    var totalMs = 0L

    totals.forEach { total ->
        val duration = total.watchDurationMs.coerceAtLeast(0L)
        totalMs += duration
        val rawGenre = videoMetas[total.videoId]?.genre?.trim().orEmpty()
        val label = rawGenre.ifEmpty { STATS_UNKNOWN_GENRE_LABEL }
        val current = buckets[label]
        buckets[label] = if (current == null) {
            duration to 1
        } else {
            (current.first + duration) to (current.second + 1)
        }
    }

    val unclassifiedMs = buckets[STATS_UNKNOWN_GENRE_LABEL]?.first ?: 0L
    val unclassifiedRatio = ratioOrZero(unclassifiedMs, totalMs)
    val sorted = buckets.entries.sortedWith(
        compareByDescending<Map.Entry<String, Pair<Long, Int>>> { it.value.first }
            .thenBy { it.key }
    )

    val slices = mutableListOf<PlaybackStatsGenreSlice>()
    sorted.take(STATS_TOP_GENRES_LIMIT).forEach { (name, pair) ->
        slices.add(
            PlaybackStatsGenreSlice(
                name = name,
                watchDurationMs = pair.first,
                videoCount = pair.second,
                ratio = ratioOrZero(pair.first, totalMs),
                isUnclassified = name == STATS_UNKNOWN_GENRE_LABEL,
            )
        )
    }
    val remainder = sorted.drop(STATS_TOP_GENRES_LIMIT)
    if (remainder.isNotEmpty()) {
        val otherMs = remainder.sumOf { it.value.first }
        val otherCount = remainder.sumOf { it.value.second }
        slices.add(
            PlaybackStatsGenreSlice(
                name = STATS_OTHER_GENRE_LABEL,
                watchDurationMs = otherMs,
                videoCount = otherCount,
                ratio = ratioOrZero(otherMs, totalMs),
                isOther = true,
            )
        )
    }
    return PlaybackStatsGenreBreakdown(
        slices = slices,
        unclassifiedRatio = unclassifiedRatio,
        isMostlyUnclassified = unclassifiedRatio > STATS_UNCLASSIFIED_MAJORITY_RATIO,
    )
}

/** NFKC 正規化＋小文字化でタグを統合し、動画自身のジャンル一致タグを除いて上位 10 件を返す。 */
internal fun buildPlaybackStatsTopTags(
    totals: List<PlaybackStatsTotal>,
    videoMetas: Map<String, PlaybackStatsVideoMeta>,
    totalWatchDurationMs: Long,
): List<PlaybackStatsTagStat> {
    class TagAccumulator(
        var durationMs: Long = 0L,
        var videoCount: Int = 0,
        val labelCounts: LinkedHashMap<String, Int> = LinkedHashMap(),
    )

    val accumulators = LinkedHashMap<String, TagAccumulator>()
    totals.forEach { total ->
        val meta = videoMetas[total.videoId] ?: return@forEach
        val normalizedGenre = normalizeTagKey(meta.genre)
        val duration = total.watchDurationMs.coerceAtLeast(0L)
        val seenKeysInVideo = HashSet<String>()

        meta.tags.forEach { rawTag ->
            val trimmed = rawTag.trim()
            val key = normalizeTagKey(trimmed)
            if (key.isEmpty() || (normalizedGenre.isNotEmpty() && key == normalizedGenre)) return@forEach
            if (!seenKeysInVideo.add(key)) return@forEach

            val acc = accumulators.getOrPut(key) { TagAccumulator() }
            acc.durationMs += duration
            acc.videoCount++
            acc.labelCounts[trimmed] = (acc.labelCounts[trimmed] ?: 0) + 1
        }
    }

    return accumulators.entries
        .sortedWith(
            compareByDescending<Map.Entry<String, TagAccumulator>> { it.value.durationMs }
                .thenByDescending { it.value.videoCount }
                .thenBy { it.key }
        )
        .take(STATS_TOP_TAGS_LIMIT)
        .map { (key, acc) ->
            val displayLabel = acc.labelCounts.entries.maxByOrNull { it.value }?.key ?: key
            PlaybackStatsTagStat(
                normalizedKey = key,
                label = displayLabel,
                watchDurationMs = acc.durationMs,
                videoCount = acc.videoCount,
                ratio = ratioOrZero(acc.durationMs, totalWatchDurationMs),
            )
        }
}

/** 視聴時間順または再生回数順の動画ランキング上位 50 件を返す。 */
internal fun buildPlaybackStatsVideoRanking(
    totals: List<PlaybackStatsTotal>,
    videoMetas: Map<String, PlaybackStatsVideoMeta>,
    sort: PlaybackStatsRankingSort,
): List<PlaybackStatsVideoRankItem> {
    val comparator = when (sort) {
        PlaybackStatsRankingSort.DURATION -> compareByDescending<PlaybackStatsTotal> { it.watchDurationMs }
            .thenByDescending { it.playCount }
            .thenBy { it.videoId }
        PlaybackStatsRankingSort.PLAY_COUNT -> compareByDescending<PlaybackStatsTotal> { it.playCount }
            .thenByDescending { it.watchDurationMs }
            .thenBy { it.videoId }
    }
    return totals.sortedWith(comparator)
        .take(STATS_TOP_VIDEOS_LIMIT)
        .mapIndexed { index, total ->
            val meta = videoMetas[total.videoId]
            PlaybackStatsVideoRankItem(
                rank = index + 1,
                videoId = total.videoId,
                title = meta?.title?.trim().orEmpty().ifBlank { total.videoId },
                thumbnailUrl = meta?.thumbnailUrl.orEmpty(),
                ownerId = meta?.ownerId?.coerceAtLeast(0L) ?: 0L,
                ownerName = meta?.ownerName?.trim().orEmpty(),
                watchDurationMs = total.watchDurationMs.coerceAtLeast(0L),
                playCount = total.playCount.coerceAtLeast(0),
                isShort = isShortStatsVideo(total.videoId, meta),
            )
        }
}

/** 仮表記を除外し、同一 ownerId > 0 を統合した推し投稿者上位 10 人を返す。 */
internal fun buildPlaybackStatsTopOwners(
    totals: List<PlaybackStatsTotal>,
    videoMetas: Map<String, PlaybackStatsVideoMeta>,
): List<PlaybackStatsOwnerRankItem> {
    class OwnerAccumulator(
        var ownerId: Long,
        var durationMs: Long = 0L,
        var playCount: Int = 0,
        var videoCount: Int = 0,
        val nameCounts: LinkedHashMap<String, Int> = LinkedHashMap(),
    )

    val accumulators = LinkedHashMap<String, OwnerAccumulator>()
    totals.forEach { total ->
        val meta = videoMetas[total.videoId] ?: return@forEach
        val ownerName = meta.ownerName.trim()
        if (ownerName.isEmpty() || PLACEHOLDER_OWNER_REGEX.matches(ownerName)) return@forEach

        val ownerId = meta.ownerId.coerceAtLeast(0L)
        val key = if (ownerId > 0L) "id:$ownerId" else "name:${ownerName.lowercase(Locale.ROOT)}"
        val acc = accumulators.getOrPut(key) { OwnerAccumulator(ownerId = ownerId) }
        acc.durationMs += total.watchDurationMs.coerceAtLeast(0L)
        acc.playCount += total.playCount.coerceAtLeast(0)
        acc.videoCount++
        acc.nameCounts[ownerName] = (acc.nameCounts[ownerName] ?: 0) + 1
    }

    return accumulators.values
        .sortedWith(
            compareByDescending<OwnerAccumulator> { it.durationMs }
                .thenByDescending { it.videoCount }
                .thenBy { it.nameCounts.keys.first() }
        )
        .take(STATS_TOP_OWNERS_LIMIT)
        .mapIndexed { index, acc ->
            PlaybackStatsOwnerRankItem(
                rank = index + 1,
                ownerId = acc.ownerId,
                ownerName = acc.nameCounts.entries.maxByOrNull { it.value }?.key.orEmpty(),
                watchDurationMs = acc.durationMs,
                playCount = acc.playCount,
                videoCount = acc.videoCount,
            )
        }
}

internal fun normalizeTagKey(raw: String): String =
    Normalizer.normalize(raw, Normalizer.Form.NFKC).trim().lowercase(Locale.ROOT)
