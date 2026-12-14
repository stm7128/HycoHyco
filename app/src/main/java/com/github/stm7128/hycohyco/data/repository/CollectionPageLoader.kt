package com.github.stm7128.hycohyco.data.repository

import com.github.stm7128.hycohyco.data.api.CollectionRawItem
import com.github.stm7128.hycohyco.data.api.CollectionRawPage
import com.github.stm7128.hycohyco.domain.model.CollectionMetadata
import com.github.stm7128.hycohyco.domain.model.LoadedVideoCollection
import com.github.stm7128.hycohyco.domain.model.VideoCollectionTarget
import com.github.stm7128.hycohyco.domain.model.VideoSortOrder
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.util.suspendRunCatching
import kotlin.coroutines.cancellation.CancellationException

/**
 * 複数ページ取得で終端不整合・循環・安全上限超過を検出した場合の例外。
 */
class CollectionPagingException(message: String) : IllegalStateException(message)

/**
 * コレクション（あとで見る・マイリスト・シリーズ）を直列で全ページ取得し、
 * 重複排除・欠損除外・終端整合性検証・安全上限判定を行う共通ローダー。
 */
internal object CollectionPageLoader {
    const val DEFAULT_PAGE_SIZE = 100
    const val DEFAULT_MAX_PAGES = 100

    /**
     * ページ指定 API を 1 ページ目から終端まで直列取得して [LoadedVideoCollection] を構築する。
     */
    suspend fun loadPaged(
        target: VideoCollectionTarget,
        requestedSortOrder: VideoSortOrder,
        appliedSortOrder: VideoSortOrder,
        availableSortOrders: List<VideoSortOrder>,
        deduplicateByItemId: Boolean,
        pageSize: Int = DEFAULT_PAGE_SIZE,
        maxPages: Int = DEFAULT_MAX_PAGES,
        firstPageResult: Result<CollectionRawPage>? = null,
        fetchPage: suspend (page: Int, pageSize: Int) -> Result<CollectionRawPage>,
    ): Result<LoadedVideoCollection> = suspendRunCatching {
        val accumulator = RowAccumulator(deduplicateByItemId = deduplicateByItemId)
        val seenPageSignatures = HashSet<List<Pair<Long?, String>>>()
        var consumedRawCount = 0
        var latestMetadata: CollectionMetadata? = null
        var latestTotalCount: Int? = null
        var latestHasInvisible = false
        var page = 1

        while (true) {
            val rawPage = try {
                if (page == 1 && firstPageResult != null) {
                    firstPageResult.getOrThrow()
                } else {
                    fetchPage(page, pageSize).getOrThrow()
                }
            } catch (e: CancellationException) {
                throw e
            }

            if (latestMetadata == null) {
                latestMetadata = rawPage.metadata
            }
            latestTotalCount = rawPage.totalCount
            latestHasInvisible = latestHasInvisible || rawPage.hasInvisibleItems
            consumedRawCount += rawPage.rawItemCount

            if (rawPage.hasNext == true && rawPage.rawItemCount == 0) {
                throw CollectionPagingException("空のページが返されたため取得を中断しました（page=$page）")
            }

            if (rawPage.rawItemCount > 0) {
                val signature = rawPage.items.map { it.cloudItemId to it.video?.contentId.orEmpty() }
                if (!seenPageSignatures.add(signature)) {
                    throw CollectionPagingException("同じページが繰り返し返されたため取得を中断しました（page=$page）")
                }
            }

            accumulator.addAll(rawPage.items)

            val pageTotal = rawPage.totalCount
            if (pageTotal != null) {
                if (rawPage.hasNext == true && consumedRawCount >= pageTotal) {
                    throw CollectionPagingException("総数到達後も続きが示されたため取得を中断しました（page=$page）")
                }
                if (rawPage.hasNext == false && consumedRawCount < pageTotal && !rawPage.hasInvisibleItems) {
                    throw CollectionPagingException(
                        "総数（${pageTotal}件）に対して受信件数（${consumedRawCount}件）が不足しています"
                    )
                }
                if (rawPage.hasNext == null && rawPage.rawItemCount == 0 && consumedRawCount < pageTotal) {
                    throw CollectionPagingException(
                        "空のページが返され総数（${pageTotal}件）に到達できませんでした（page=$page）"
                    )
                }
            }

            val shouldContinue = when {
                rawPage.hasNext != null -> rawPage.hasNext
                pageTotal != null -> consumedRawCount < pageTotal
                else -> rawPage.rawItemCount >= pageSize
            }
            if (!shouldContinue) break
            if (page >= maxPages) {
                throw CollectionPagingException("取得上限（${maxPages}ページ）に達したため取得を中断しました")
            }
            page++
        }

        val videos = accumulator.buildVideos()
        val hasShortfall = latestTotalCount != null &&
            !latestHasInvisible &&
            (videos.size + accumulator.excludedCount) < latestTotalCount

        LoadedVideoCollection(
            target = target,
            metadata = requireNotNull(latestMetadata),
            videos = videos,
            requestedSortOrder = requestedSortOrder,
            appliedSortOrder = appliedSortOrder,
            availableSortOrders = availableSortOrders,
            totalCount = latestTotalCount,
            excludedCount = accumulator.excludedCount,
            hasDuplicateShortfall = hasShortfall,
        )
    }

    /**
     * シリーズを指定なし一括取得から開始し、全件未達または総数欠損時は
     * 最初の結果を破棄して `page=1 / pageSize=100` 方式へ切り替えて取得する。
     */
    suspend fun loadSeries(
        target: VideoCollectionTarget.Series,
        requestedSortOrder: VideoSortOrder,
        appliedSortOrder: VideoSortOrder,
        availableSortOrders: List<VideoSortOrder>,
        pageSize: Int = DEFAULT_PAGE_SIZE,
        maxPages: Int = DEFAULT_MAX_PAGES,
        fetchUnpaged: suspend () -> Result<CollectionRawPage>,
        fetchPaged: suspend (page: Int, pageSize: Int) -> Result<CollectionRawPage>,
    ): Result<LoadedVideoCollection> = suspendRunCatching {
        val unpaged = try {
            fetchUnpaged().getOrThrow()
        } catch (e: CancellationException) {
            throw e
        }

        val total = unpaged.totalCount
        if (total != null && unpaged.rawItemCount >= total) {
            val accumulator = RowAccumulator(deduplicateByItemId = false)
            accumulator.addAll(unpaged.items)
            val videos = accumulator.buildVideos()
            val hasShortfall = (videos.size + accumulator.excludedCount) < total
            return@suspendRunCatching LoadedVideoCollection(
                target = target,
                metadata = unpaged.metadata,
                videos = videos,
                requestedSortOrder = requestedSortOrder,
                appliedSortOrder = appliedSortOrder,
                availableSortOrders = availableSortOrders,
                totalCount = total,
                excludedCount = accumulator.excludedCount,
                hasDuplicateShortfall = hasShortfall,
            )
        }

        loadPaged(
            target = target,
            requestedSortOrder = requestedSortOrder,
            appliedSortOrder = appliedSortOrder,
            availableSortOrders = availableSortOrders,
            deduplicateByItemId = false,
            pageSize = pageSize,
            maxPages = maxPages,
            fetchPage = fetchPaged,
        ).getOrThrow()
    }

    private class RowAccumulator(
        private val deduplicateByItemId: Boolean,
    ) {
        private val entries = ArrayList<VideoSummary?>()
        private val seenItemIds = HashSet<Long>()
        private val contentIdsWithPositiveItemId = HashSet<String>()
        private val missingItemIdIndexByContentId = HashMap<String, Int>()
        private val seenContentIds = HashSet<String>()
        var excludedCount: Int = 0
            private set

        fun addAll(items: List<CollectionRawItem>) {
            for (item in items) {
                val video = item.video
                val contentId = video?.contentId.orEmpty()
                if (video == null || contentId.isBlank()) {
                    excludedCount++
                    continue
                }
                if (!deduplicateByItemId) {
                    if (seenContentIds.add(contentId)) {
                        entries.add(video.copy(cloudItemId = null))
                    }
                    continue
                }

                val itemId = item.cloudItemId?.takeIf { it > 0L }
                if (itemId != null) {
                    if (!seenItemIds.add(itemId)) continue
                    contentIdsWithPositiveItemId.add(contentId)
                    missingItemIdIndexByContentId.remove(contentId)?.let { oldIndex ->
                        entries[oldIndex] = null
                    }
                    entries.add(video.copy(cloudItemId = itemId))
                } else {
                    if (contentId in contentIdsWithPositiveItemId) continue
                    if (contentId in missingItemIdIndexByContentId) continue
                    missingItemIdIndexByContentId[contentId] = entries.size
                    entries.add(video.copy(cloudItemId = null))
                }
            }
        }

        fun buildVideos(): List<VideoSummary> = entries.filterNotNull()
    }
}
